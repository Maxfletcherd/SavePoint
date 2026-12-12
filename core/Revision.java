package uk.savepoint.local;

import java.io.*;
import java.util.*;
import static uk.savepoint.local.Snapshot.*;

/** Fresh revision IDs distinguish restoring an old hash from never having advanced. */
final class Revision {
    String id, hash, author;
    long time;
    int bytes;
    final LinkedHashSet<String> ancestors=new LinkedHashSet<>();

    static Revision create(Snapshot s,String author,Revision... parents) throws IOException {
        Revision v=new Revision();
        v.id=UUID.randomUUID().toString();
        v.hash=s.hash();v.bytes=s.size;v.author=author;v.time=System.currentTimeMillis();
        for(Revision p:parents)if(p!=null)v.ancestors.add(p.id);
        for(Revision p:parents)if(p!=null)v.ancestors.addAll(p.ancestors);
        // Forgotten ancestry yields a conservative conflict, never a time-based overwrite.
        if(v.ancestors.size()>512){
            List<String> a=new ArrayList<>(v.ancestors);
            v.ancestors.clear();v.ancestors.addAll(a.subList(0,512));
        }
        return v;
    }
    boolean follows(Revision other){return other==null || ancestors.contains(other.id);}
    byte[] encode() throws IOException {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        DataOutputStream out=new DataOutputStream(bytes);
        out.writeUTF(id);out.writeUTF(hash);out.writeUTF(author);
        out.writeLong(time);out.writeInt(this.bytes);out.writeInt(ancestors.size());
        for(String a:ancestors)out.writeUTF(a);
        return bytes.toByteArray();
    }
    static String key(String id) throws IOException {
        require(id.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"),"Bad revision");
        return id;
    }
    static Revision decode(byte[] data) throws IOException {
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(data));
        Revision v=new Revision();
        v.id=key(in.readUTF());v.hash=in.readUTF();v.author=in.readUTF();
        v.time=in.readLong();v.bytes=in.readInt();int n=in.readInt();
        require(v.hash.matches("[a-f0-9]{64}") && v.author.length()<=64 &&
                n>=0 && n<=512 && v.bytes>0 && v.bytes<=LIMIT,"Bad version");
        for(int i=0;i<n;i++)v.ancestors.add(key(in.readUTF()));
        require(!v.ancestors.contains(v.id) && in.available()==0,"Bad history");
        return v;
    }
}
