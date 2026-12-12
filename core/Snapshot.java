package uk.savepoint.local;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;

/** A canonical manifest independent of ZIP compression, timestamps and directory order. */
final class Snapshot {
    static final int LIMIT = Wire.LIMIT;
    final SortedMap<String,byte[]> files = new TreeMap<>();
    private final Set<String> folded = new HashSet<>();
    // Unchanged trees need only a per-file digest. Reuse a single buffer during the walk.
    private boolean summary;
    private final Map<String,Integer> lengths=new HashMap<>();
    private final byte[] buffer=new byte[32768];
    int size;
    long modified;
    static void require(boolean ok,String reason) throws IOException {
        if(!ok) throw new IOException(reason);
    }
    static MessageDigest sha(){
        try { return MessageDigest.getInstance("SHA-256"); }
        catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
    static String hex(byte[] bytes) {
        StringBuilder s=new StringBuilder();
        for(byte b:bytes) s.append(Integer.toHexString(256+(b&255)).substring(1));
        return s.toString();
    }
    String hash() throws IOException {
        require(size>0 && files.keySet().stream().anyMatch(k->k.startsWith("main/") && (summary?lengths.get(k):files.get(k).length)>0),"Empty save protected");
        MessageDigest d=sha();
        DataOutputStream out=new DataOutputStream(new DigestOutputStream(new ByteArrayOutputStream(),d));
        for(Map.Entry<String,byte[]> e:files.entrySet()){
            out.writeUTF(e.getKey());out.writeInt(summary?lengths.get(e.getKey()):e.getValue().length);out.write(summary?e.getValue():sha().digest(e.getValue()));
        }
        return hex(d.digest());
    }
    static void name(String path) throws IOException {
        require(path.length()<1024 && (path.startsWith("main/")||path.startsWith("device/")),"Invalid save part");
        String[] parts=path.split("/",-1);
        require(parts.length<=25,"Too deeply nested");
        for(String p:parts){
            String lower=p.toLowerCase(Locale.ROOT);
            require(!p.isEmpty() && !p.equals(".") && !p.equals("..") && !p.matches(".*[\\\\:\\p{Cntrl}].*")
                    && !p.contains("\n") && !p.contains("\r") && !lower.matches(".*\\.(part|tmp|temp|pend1|pend2)")
                    && !lower.matches("cache|shaders?|\\.dm-keep|\\.partial-.*"),"Unsupported or unfinished file");
        }
    }
    void add(String key,InputStream in) throws IOException {
        name(key);
        require(files.size()<2048 && folded.add(key.toLowerCase(Locale.ROOT)),"Duplicate or too many files");
        if(summary){
            int bytes=0;MessageDigest d=sha();
            for(int n;(n=in.read(buffer))!=-1;){
                require((size+=n)<=LIMIT,"Save exceeds 32 MiB");
                bytes+=n;d.update(buffer,0,n);
            }
            files.put(key,d.digest());lengths.put(key,bytes);return;
        }
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        byte[] buf=buffer;
        for(int n;(n=in.read(buf))!=-1;){
            require((size+=n)<=LIMIT,"Save exceeds 32 MiB");
            data.write(buf,0,n);
        }
        files.put(key,data.toByteArray());
    }
    static File sibling(File base,String tail){return new File(base.getPath()+tail);}
    static Snapshot scan(File base) throws IOException {
        return walkTree(base,false);
    }
    static String fingerprint(File base)throws IOException{return walkTree(base,true).hash();}
    private static Snapshot walkTree(File base,boolean summary)throws IOException{
        Snapshot s=new Snapshot();s.summary=summary;
        s.walk(base,"main/",0);
        File device=sibling(base,"_device");
        if(device.exists())s.walk(device,"device/",0);
        s.hash();
        return s;
    }
    void walk(File dir,String prefix,int depth) throws IOException {
        require(depth<24 && !Files.isSymbolicLink(dir.toPath()),"Unsafe folder");
        File[] list=dir.listFiles();
        require(list!=null,"Folder unavailable");
        for(File f:list){
            require(!Files.isSymbolicLink(f.toPath()),"Link refused");
            String path=prefix+f.getName();
            name(path);
            if(f.isDirectory()){walk(f,path+"/",depth+1);continue;}
            long stamp=f.lastModified(),length=f.length();
            require(f.isFile() && length<=LIMIT,"Invalid file");
            try(InputStream in=new FileInputStream(f)){add(path,in);}
            require(f.lastModified()==stamp && (summary?lengths.get(path):files.get(path).length)==length,"Still saving");
            modified=Math.max(modified,stamp);
        }
    }
    byte[] zip() throws IOException {
        ByteArrayOutputStream buf=new ByteArrayOutputStream();
        try(ZipOutputStream out=new ZipOutputStream(buf)){
            for(Map.Entry<String,byte[]> e:files.entrySet()){
                out.putNextEntry(new ZipEntry(e.getKey()));out.write(e.getValue());out.closeEntry();
            }
        }
        require(buf.size()<=LIMIT,"Archive too large");
        return buf.toByteArray();
    }
    static Snapshot unpack(byte[] zip,String expected) throws IOException {
        Snapshot s=new Snapshot();
        require(zip.length<=LIMIT,"Archive too large");
        try(ZipInputStream in=new ZipInputStream(new ByteArrayInputStream(zip))){
            for(ZipEntry e;(e=in.getNextEntry())!=null;){
                require(!e.isDirectory(),"Unexpected directory entry");
                s.add(e.getName(),in);
            }
        }
        require(expected.equals(s.hash()),"Checksum mismatch");
        return s;
    }
    static void write(File dest,byte[] data) throws IOException {
        Files.createDirectories(dest.getParentFile().toPath());
        File tmp=File.createTempFile("sp-",".part",dest.getParentFile());
        try(FileOutputStream out=new FileOutputStream(tmp)){out.write(data);out.getFD().sync();}
        Files.move(tmp.toPath(),dest.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
    }
}
