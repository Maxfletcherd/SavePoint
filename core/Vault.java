package uk.savepoint.local;

import java.io.*;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import static uk.savepoint.local.Snapshot.*;

/** One game, one private version store. Caller serialises all operations within the process. */
final class Vault {
    static final String DEMO="0000000000000001";
    final File base, home, state;
    final String author;
    final Properties p=new Properties();
    interface Folder { Snapshot read() throws IOException; }
    Folder folder;
    int retain=10;
    long quiet=3000;
    boolean interruptForTest;
    boolean readOnly, inbox, once, live, busy;
    boolean complete(){
        return once && p.containsKey("initial") && !p.getProperty("initial").equals(p.getProperty("head")) && !pending();
    }
    void checkStable()throws IOException {
        require(!marker().exists(),"Peanuts recovery pending");
        for(File part:new File[]{base,sibling(base,"_device")})
            for(String suffix:new String[]{".pend1",".pend2",".new",".re",".old",".restore"})
                require(!sibling(part,suffix).exists(),"Peanuts commit pending");
        File[] entries=base.getParentFile().listFiles();
        require(entries!=null,"Save directory unavailable");
        for(File f:entries)require(!f.getName().startsWith(base.getName()+"_user_"),"Additional profile present");
    }

    Vault(File root,File privateRoot,String game,String author) throws IOException {
        require(game.matches("[A-Fa-f0-9]{16}"),"Bad title");
        this.author=author;
        base=new File(root.getCanonicalFile(),game);
        home=new File(privateRoot,game);
        state=new File(home,"state");
        if(state.exists())try(InputStream in=new FileInputStream(state)){p.load(in);}
    }
    File file(String id,String ext) throws IOException {return new File(home,Revision.key(id)+ext);}
    Revision read(String id) throws IOException {
        return id==null?null:Revision.decode(Files.readAllBytes(file(id,".meta").toPath()));
    }
    Revision head() throws IOException {return read(p.getProperty("head"));}
    Revision conflict() throws IOException {return read(p.getProperty("other"));}
    boolean pending(){return !Objects.equals(p.getProperty("head"),p.getProperty("synced"));}
    void save() throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        p.store(out,null);write(state,out.toByteArray());
    }
    byte[] archive(Revision v) throws IOException {
        byte[] data=Files.readAllBytes(file(v.id,".zip").toPath());
        unpack(data,v.hash);
        return data;
    }
    void keep(Revision v,byte[] data) throws IOException {
        require(unpack(data,v.hash).size==v.bytes,"Size mismatch");
        if(file(v.id,".meta").exists()){
            require(Arrays.equals(read(v.id).encode(),v.encode()),"Version mismatch");
        } else {
            write(file(v.id,".zip"),data);
            write(file(v.id,".meta"),v.encode());
        }
        archive(v);
    }
    List<String> history(){
        String list=p.getProperty("history","");
        return list.isEmpty()?new ArrayList<>():new ArrayList<>(Arrays.asList(list.split(",")));
    }
    void advance(Revision next,boolean clearConflict) throws IOException {
        List<String> past=history();
        for(String key:new String[]{"head","other"}){
            String id=p.getProperty(key);
            if(id!=null && !id.equals(next.id) && (clearConflict || key.equals("head"))){
                past.remove(id);past.add(0,id);
            }
        }
        past.remove(next.id);
        p.setProperty("head",next.id);
        if(clearConflict)p.remove("other");
        p.remove("applying");
        int n=Math.min(past.size(),Math.max(2,retain));
        p.setProperty("history",String.join(",",past.subList(0,n)));save();
        for(String id:past.subList(n,past.size())){
            if(!id.equals(p.getProperty("other"))){
                Files.deleteIfExists(file(id,".zip").toPath());
                Files.deleteIfExists(file(id,".meta").toPath());
            }
        }
    }
    interface Locked<T>{T run() throws IOException;}
    <T> T lock(Locked<T> op) throws IOException {
        require(!readOnly,"Read-only source");
        if(folder!=null)return op.run();
        File f=sibling(base,".lock");
        require(f.isFile() && !Files.isSymbolicLink(f.toPath()),"No established game lock");
        try(FileChannel c=FileChannel.open(f.toPath(),StandardOpenOption.WRITE);
            FileLock l=c.tryLock()){
            require(l!=null,"Game is running");
            for(File part:new File[]{base,sibling(base,"_device")})
                for(String suffix:new String[]{".pend1",".pend2",".new",".re",".old"})
                    require(!sibling(part,suffix).exists(),"Peanuts recovery pending");
            File[] children=base.getParentFile().listFiles();
            require(children!=null,"Storage unavailable");
            for(File child:children)require(!child.getName().startsWith(base.getName()+"_user_"),"Map additional profiles first");
            recover();
            return op.run();
        }catch(OverlappingFileLockException busy){throw new IOException("Game is running");}
    }
    Revision scanLocal() throws IOException {
        if(complete())return head();
        busy=false;
        if(!readOnly){
            try{return lock(this::capture);}
            catch(IOException e){
                if(!live || !"Game is running".equals(e.getMessage()) || p.containsKey("applying"))throw e;
                // Only the committed tree, and only with two matching scans between journal checks.
                busy=true;
                readOnly=true;
                try{checkStable();return capture();}finally{readOnly=false;}
            }
        }
        checkStable();
        return capture();
    }
    Revision capture() throws IOException {
        Revision old=head();
        if(folder!=null){
            Snapshot s=folder.read();
            String hash=s.hash(),observed=p.getProperty("observed");
            if(old!=null && hash.equals(old.hash)){
                if(!hash.equals(observed)){p.setProperty("observed",hash);save();}
                return old;
            }
            if(old!=null && hash.equals(observed))return old;
            require(old==null || old.hash.equals(observed),"Review incoming backup before continuing");
            require(System.currentTimeMillis()-s.modified>=quiet && hash.equals(folder.read().hash()),"Waiting for stable files");
            Revision next=Revision.create(s,author,old);
            keep(next,s.zip());p.setProperty("observed",hash);advance(next,false);
            return next;
        }
        if(once && old!=null && !old.id.equals(p.getProperty("initial")))return old;
        if(!base.exists() && old==null && (base.getName().equals(DEMO)||inbox))return null;
        if(old!=null && old.hash.equals(fingerprint(base))){
            if(readOnly)checkStable();
            return old;
        }
        Snapshot s=scan(base);
        String h=s.hash();
        if(readOnly)checkStable();
        if(old!=null && old.hash.equals(h))return old;
        require(System.currentTimeMillis()-s.modified>=quiet,"Waiting for writes");
        if(old!=null){
            Snapshot before=unpack(archive(old),old.hash);
            preserve(before,s);
            if(once){
                require(readOnly,"Receiver changed · handoff blocked");
                boolean slots=false,changed=false;
                for(String path:before.files.keySet())if(path.endsWith("/progress.sav")){
                    slots=true;
                    if(!Arrays.equals(before.files.get(path),s.files.get(path)))changed=true;
                }
                if(slots && !changed)return old;
            }
        }
        require(fingerprint(base).equals(h),"Save changed during scan");
        if(readOnly)checkStable();
        Revision v=Revision.create(s,author,old);
        if(s.modified>0)v.time=s.modified;
        if(once && old==null){
            v.id=UUID.nameUUIDFromBytes(("baseline:"+base.getName()+":"+v.hash).getBytes(StandardCharsets.UTF_8)).toString();
            v.author="Starting copy";v.time=0;
            p.setProperty("initial",v.id);
        }
        keep(v,s.zip());advance(v,false);
        return v;
    }
    static void preserve(Snapshot old,Snapshot next) throws IOException {
        for(Map.Entry<String,byte[]> e:old.files.entrySet()){
            byte[] now=next.files.get(e.getKey());
            require(now!=null && (now.length>0 || e.getValue().length==0),"Missing or emptied files protected");
        }
    }
    void ack(String id) throws IOException {
        if(id.equals(p.getProperty("head")) && !id.equals(p.getProperty("synced"))){
            p.setProperty("synced",id);save();
        }
    }
    String receive(Revision remote,byte[] zip) throws IOException {
        return lock(()->{
            Revision local=capture();
            if(local!=null && local.id.equals(remote.id)){
                require(local.hash.equals(remote.hash),"Changed version");ack(local.id);return "Current";
            }
            if(once){
                require(local!=null && local.id.equals(p.getProperty("initial")) &&
                        remote.follows(local) && remote.ancestors.size()==1 && !remote.hash.equals(local.hash),
                        "Baseline differs or handoff complete");
            }
            require(local==null || !local.follows(remote),"Peer is behind");
            Revision other=conflict();
            if(other!=null && !remote.follows(other) && !other.id.equals(remote.id))
                throw new IOException("Resolve existing conflict first");
            keep(remote,zip);
            if(local!=null && other==null && remote.hash.equals(local.hash) && !remote.follows(local)){
                Revision merge=Revision.create(unpack(zip,remote.hash),author,local,remote);
                keep(merge,zip);advance(merge,true);
                return "Matched";
            }
            if(!remote.follows(local) || (other!=null && !remote.follows(other))){
                if(other!=null && !other.id.equals(remote.id))throw new IOException("Conflict waiting");
                p.setProperty("other",remote.id);save();return "Conflict";
            }
            apply(local,remote);ack(remote.id);return "Received";
        });
    }
    void choose(String id,String expectedHead,String expectedOther) throws IOException {
        require(!once,"Handoff is read-only after receipt");
        lock(()->{
            Revision local=capture(), other=conflict();
            require(local!=null && local.id.equals(expectedHead) &&
                Objects.equals(expectedOther,other==null?null:other.id),"Progress changed. Review again.");
            Revision src=read(id);
            Snapshot s=unpack(archive(src),src.hash);
            Revision v=Revision.create(s,author,local,other);
            keep(v,s.zip());apply(local,v);
            return null;
        });
    }
    // Peanuts 0.2.0 understands this restore-set even if SavePoint dies before the last file.
    // Keep the entire staged copy intact until every destination is verified.
    File marker(){return sibling(base,".restore-set");}
    File target(String key,boolean staging) throws IOException {
        name(key);
        File part=key.startsWith("main/")?base:sibling(base,"_device");
        if(staging)part=sibling(part,".restore");
        File f=new File(part,key.substring(key.indexOf('/')+1));
        require(f.getCanonicalFile().equals(f.getAbsoluteFile()),"Unsafe destination");
        return f;
    }
    byte[] journal(Snapshot next){
        StringBuilder lines=new StringBuilder();
        for(File part:new File[]{base,sibling(base,"_device")}){
            if(part!=base && next.files.keySet().stream().noneMatch(k->k.startsWith("device/")))continue;
            lines.append(part.getAbsolutePath()).append('\t').append(part.getAbsolutePath()).append(".restore\n");
        }
        return lines.toString().getBytes(StandardCharsets.UTF_8);
    }
    void apply(Revision old,Revision next) throws IOException {
        Snapshot incoming=unpack(archive(next),next.hash);
        if(folder!=null){advance(next,true);return;}
        if(old!=null){
            Snapshot before=unpack(archive(old),old.hash);
            preserve(before,incoming);
            require(fingerprint(base).equals(old.hash),"New local progress");
            if(old.hash.equals(next.hash)){advance(next,true);return;}
        }
        require(!readOnly,"Read-only source");
        require(!marker().exists(),"Recovery pending");
        for(String suffix:new String[]{".restore","_device.restore"})
            require(!sibling(base,suffix).exists(),"Staging folder in use");
        p.setProperty("applying",next.id);save();
        finish(next,incoming,false);
    }
    void recover() throws IOException {
        String id=p.getProperty("applying");
        if(id==null){require(!marker().exists(),"Peanuts recovery pending");return;}
        Revision next=read(id);
        Snapshot s=unpack(archive(next),next.hash);
        if(!marker().exists() && base.isDirectory()){
            String actual=fingerprint(base);
            if(actual.equals(next.hash)){cleanup(s);advance(next,true);return;}
            require(head()!=null && actual.equals(head().hash),"Review interrupted restore");
        }
        finish(next,s,marker().exists());
    }
    void finish(Revision next,Snapshot s,boolean committed) throws IOException {
        byte[] set=journal(s);
        if(committed)require(Arrays.equals(set,Files.readAllBytes(marker().toPath())),"Unknown journal");
        for(Map.Entry<String,byte[]> e:s.files.entrySet()){
            File staged=target(e.getKey(),true);
            if(!committed)write(staged,e.getValue());
            require(Arrays.equals(Files.readAllBytes(staged.toPath()),e.getValue()),"Staging failed");
        }
        if(!committed){
            Revision old=head();
            if(old!=null)require(fingerprint(base).equals(old.hash),"Progress changed before commit");
            write(marker(),set);
        }
        for(Map.Entry<String,byte[]> e:s.files.entrySet()){
            File dest=target(e.getKey(),false);
            Files.createDirectories(dest.getParentFile().toPath());
            // A crash must never leave an uncommitted temp file inside the live save.
            File temp=File.createTempFile("sp-",".part",base.getParentFile());
            try(FileOutputStream out=new FileOutputStream(temp)){
                out.write(e.getValue());out.getFD().sync();
            }
            Files.move(temp.toPath(),dest.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            if(interruptForTest)throw new IOException("Simulated interruption");
        }
        require(fingerprint(base).equals(next.hash),"Install verification failed");
        Files.delete(marker().toPath());cleanup(s);advance(next,true);
    }
    void cleanup(Snapshot s) throws IOException {
        for(String key:s.files.keySet()){
            File f=target(key,true);
            Files.deleteIfExists(f.toPath());
            for(File d=f.getParentFile();!d.equals(base.getParentFile());d=d.getParentFile()){
                if(!d.delete())break; // empty, owned staging directories only
            }
        }
    }
}
