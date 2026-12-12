package uk.savepoint.local;

import java.io.*;
import java.nio.file.*;
import java.util.Arrays;
import static uk.savepoint.local.Snapshot.*;

/** One bounded, resumable partial ZIP per game, in private storage outside live saves. */
final class Transfer {
    static final int BLOCK=256*1024;
    static int integer(String value,int high)throws IOException{
        try{
            int n=Integer.parseInt(value);
            require(n>=0 && n<=high,"Invalid transfer position");
            return n;
        }catch(NumberFormatException e){throw new IOException("Invalid transfer length");}
    }
    static void send(Channel channel,byte[] data)throws Exception {
        channel.say(Integer.toString(data.length));
        channel.say(hex(sha().digest(data)));
        int pos=integer(channel.hear(),data.length);
        while(pos<data.length){
            int end=Math.min(data.length,pos+BLOCK);
            channel.send(Arrays.copyOfRange(data,pos,end));pos=end;
        }
    }
    static byte[] fetch(Channel channel,File home)throws Exception{
        int size=integer(channel.hear(),LIMIT);
        String hash=channel.hear();
        require(size>0 && hash.matches("[0-9a-f]{64}"),"Bad checksum");
        Files.createDirectories(home.toPath());
        File partial=new File(home,"incoming.part"),signature=new File(home,"incoming.sha");
        byte[] expected=hash.getBytes("US-ASCII");
        try(RandomAccessFile out=new RandomAccessFile(partial,"rw")){
            if(!signature.isFile() || !Arrays.equals(Files.readAllBytes(signature.toPath()),expected)
               || out.length()>size){
                out.setLength(0);write(signature,expected);
            }
            int pos=(int)out.length();out.seek(pos);
            channel.say(Integer.toString(pos));
            while(pos<size){
                byte[] chunk=channel.get(Math.min(size-pos,BLOCK));
                require(chunk.length>0,"Empty transfer block");
                out.write(chunk);pos+=chunk.length;
            }
            out.getFD().sync();
        }
        byte[] data=Files.readAllBytes(partial.toPath());
        Files.deleteIfExists(partial.toPath());Files.deleteIfExists(signature.toPath());
        require(hex(sha().digest(data)).equals(hash),"Transfer checksum failed");
        return data;
    }
}
