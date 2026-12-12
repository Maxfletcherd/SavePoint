package uk.savepoint.local;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.nio.channels.*;
import java.util.*;
import java.util.concurrent.*;
import static uk.savepoint.local.Snapshot.*;

class SyncTest {
    static final class Side implements Exchange.Library{
        final File root;
        final String name;
        boolean trial,sink,once;
        Side(String name) throws Exception {
            root=Files.createTempDirectory("savepoint-test-").toFile().getCanonicalFile();this.name=name;
            new File(root,Vault.DEMO+".lock").createNewFile();
        }
        public List<String> enabled(){return Collections.singletonList(Vault.DEMO);}
        public Vault open(String game)throws Exception{return open();}
        Vault open()throws Exception{
            Vault v=new Vault(root,new File(root,"vault"),Vault.DEMO,name);v.quiet=0;v.readOnly=trial && !sink;v.inbox=sink;v.once=once;return v;
        }
        void play(String value)throws Exception{
            write(new File(open().base,"slot/data"),value.getBytes("UTF-8"));
            write(sibling(open().base,"_device/index"),("index "+value).getBytes("UTF-8"));
        }
        void expect(String value)throws Exception{
            require(new String(scan(open().base).files.get("main/slot/data"),"UTF-8").equals(value),"Incorrect save");
        }
        public void event(String id,String note){}
    }
    static void sync(Side a,Side b)throws Exception{

        try(ServerSocket server=new ServerSocket(0,1,InetAddress.getLoopbackAddress())){
            FutureTask<String> receiver=new FutureTask<>(()->{
                try(Socket s=server.accept()){
                    Channel c=new Channel(s,true,Pairing.handshake(s,false));Exchange.run(c,false,null,b);return c.secret;
                } catch(Exception e){e.printStackTrace();throw e;
                }
            });
            new Thread(receiver).start();
            try(Socket s=new Socket(server.getInetAddress(),server.getLocalPort())){
                Channel c=new Channel(s,false,Pairing.handshake(s,true));
                Exchange.run(c,true,"both",a);require(c.secret.equals(receiver.get(5,TimeUnit.SECONDS)),"Handshake");
            }
        }
    }
    interface Failure{void run()throws Exception;}
    static void refused(Failure f)throws Exception{
        try{f.run();throw new AssertionError("Unexpected success");}catch(IOException good){}
    }
    static void resumeTest()throws Exception{
        byte[] data=new byte[2*Transfer.BLOCK+71];Wire.RNG.nextBytes(data);
        File home=Files.createTempDirectory("resume").toFile();
        String key=Wire.code();
        for(boolean interrupt:new boolean[]{true,false}){
            try(ServerSocket server=new ServerSocket(0,1,InetAddress.getLoopbackAddress())){
                FutureTask<Boolean> rx=new FutureTask<>(()->{
                    try(Socket s=server.accept()){
                        byte[] got=Transfer.fetch(new Channel(s,true,key),home);
                        return !interrupt && Arrays.equals(got,data);
                    }catch(EOFException e){return interrupt;}
                });
                new Thread(rx).start();
                try(Socket client=new Socket(server.getInetAddress(),server.getLocalPort())){
                    Channel tx=new Channel(client,false,key);
                    if(interrupt){
                        tx.say(Integer.toString(data.length));tx.say(hex(sha().digest(data)));
                        require(tx.hear().equals("0"),"Unexpected offset");
                        tx.send(Arrays.copyOf(data,Transfer.BLOCK));
                    }else Transfer.send(tx,data);
                }
                require(rx.get(10,TimeUnit.SECONDS),"Interrupted transfer");
                require(new File(home,"incoming.part").length()==(interrupt?Transfer.BLOCK:0),"Resume state");
            }
        }
    }
    public static void main(String[]args)throws Exception{
        resumeTest();
        Side custom=new Side("Folder");
        custom.play("first");
        Vault backup=custom.open();
        backup.folder=()->scan(backup.base);
        Revision initial=backup.scanLocal();
        Side newer=new Side("Other");
        newer.play("second");
        Snapshot next=scan(newer.open().base);
        Revision incoming=Revision.create(next,"Other",initial);
        backup.receive(incoming,next.zip());
        custom.expect("first");
        require(backup.scanLocal().id.equals(incoming.id),"Private receipt echoed");
        custom.play("independent");refused(()->backup.scanLocal());
        custom.play("second");backup.scanLocal();
        custom.play("third");require(backup.scanLocal().follows(incoming),"Import lost lineage");
        Side source=new Side("Source"),inbox=new Side("Inbox");
        source.trial=true;inbox.sink=true;source.play("unchanged");
        try(FileChannel fc=FileChannel.open(sibling(source.open().base,".lock").toPath(),StandardOpenOption.WRITE);FileLock l=fc.lock()){
            sync(source,inbox);inbox.expect("unchanged");
            source.play("new");sync(inbox,source);inbox.expect("new");
            refused(()->source.open().receive(inbox.open().head(),inbox.open().archive(inbox.open().head())));
            source.expect("new");
        }
        Side from=new Side("From"),to=new Side("To");
        from.once=to.once=from.trial=true;
        from.play("base");to.play("base");sync(from,to);
        require(!to.open().pending() && !to.open().complete(),"Baseline receipt");
        from.play("one");sync(from,to);to.expect("one");
        require(to.open().complete() && from.open().complete(),"One shot not sealed");
        from.play("two");sync(to,from);to.expect("one");
        Side other=new Side("Changed");
        other.once=true;other.play("base");other.open().scanLocal();
        other.play("independent");
        refused(()->other.open().receive(from.open().head(),from.open().archive(from.open().head())));
        other.expect("independent");
        Side playing=new Side("Playing");playing.play("old");
        Vault play=playing.open();play.live=true;play.scanLocal();
        try(FileChannel fc=FileChannel.open(sibling(play.base,".lock").toPath(),StandardOpenOption.WRITE);FileLock l=fc.lock()){
            playing.play("new");
            Revision latest=play.scanLocal();
            require(play.busy && latest.hash.equals(fingerprint(play.base)),"Read committed save during play");
            refused(()->play.receive(latest,play.archive(latest)));
            playing.expect("new");
        }
        Side twin=new Side("Twin"),copy=new Side("Copy");
        twin.play("same");copy.play("same");sync(twin,copy);
        require(twin.open().head().id.equals(copy.open().head().id) && twin.open().conflict()==null,"Identical initial versions");
        Side a=new Side("Left"),b=new Side("Right");
        a.play("start");a.open().scanLocal();require(a.open().pending(),"Offline queue");
        sync(a,b);b.expect("start");require(!a.open().pending(),"Missed receipt");
        b.play("return");sync(a,b);a.expect("return");
        String current=a.open().head().id;
        sync(b,a);require(current.equals(a.open().head().id),"Loop");
        a.play("fork A");b.play("fork B");sync(a,b);
        a.expect("fork A");b.expect("fork B");
        Vault v=a.open();require(v.conflict()!=null && b.open().conflict()!=null,"Conflict lost");
        v.choose(v.conflict().id,v.head().id,v.conflict().id);
        sync(a,b);a.expect("fork B");b.expect("fork B");
        require(b.open().conflict()==null,"Merge not propagated");
        a.play("interrupt");Revision remote=a.open().scanLocal();
        Vault dest=b.open();dest.interruptForTest=true;
        refused(()->dest.receive(remote,a.open().archive(remote)));
        require(dest.marker().isFile(),"No recovery journal");
        b.open().scanLocal();b.expect("interrupt");sync(b,a);
        Vault restored=b.open();restored.choose(restored.history().get(0),restored.head().id,null);
        b.expect("fork B");sync(b,a);a.expect("fork B");
        byte[] bad=b.open().archive(b.open().head());bad[38]^=12;
        refused(()->unpack(bad,b.open().head().hash));
        refused(()->Snapshot.name("main/../escape"));
        refused(()->Snapshot.name("main/cache/shader"));
        try(FileChannel fc=FileChannel.open(sibling(v.base,".lock").toPath(),StandardOpenOption.WRITE);FileLock l=fc.lock()){
            refused(()->a.open().scanLocal());
        }
        for(int i=0;i<15;i++){a.play("save "+i);a.open().scanLocal();}
        require(a.open().history().size()==10,"Retention");
        Files.delete(new File(v.base,"slot/data").toPath());refused(()->a.open().scanLocal());
        System.out.println("PASS: paired TCP, partial transfer resume, offline restart, both directions, no loop, conflict, resolution, crash recovery, restore, corruption, paths, lock, retention and empty protection");
    }
}
