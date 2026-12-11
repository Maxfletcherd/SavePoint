package uk.savepoint.local;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.*;
public class WireTest {
    public static void main(String[] args) throws Exception {
        String key=Wire.code();
        byte[] payload=new byte[1000000], nonce=new byte[32];
        Wire.RNG.nextBytes(payload);
        byte[] tampered=Wire.crypt(Cipher.ENCRYPT_MODE,key,nonce,payload);
        tampered[0]^=1;
        try { Wire.crypt(Cipher.DECRYPT_MODE,key,nonce,tampered); throw new AssertionError(); }
        catch (AEADBadTagException expected) {}
        for(boolean wrong:new boolean[]{true,false}) {
            java.io.PipedInputStream sender=new java.io.PipedInputStream(65536);
            java.io.PipedInputStream receiver=new java.io.PipedInputStream(65536);
            java.io.PipedOutputStream a=new java.io.PipedOutputStream(receiver);
            java.io.PipedOutputStream b=new java.io.PipedOutputStream(sender);
            FutureTask<Boolean> task=new FutureTask<>(()->{
                try(java.io.OutputStream out=a){
                    Wire.send(sender,out,key,payload);
                    return true;
                }catch(java.io.IOException e){return false;}
            });
            new Thread(task).start();
            try(java.io.OutputStream out=b){
                byte[] got=Wire.fetch(receiver,out,wrong?Wire.code():key);
                if(wrong || !Arrays.equals(got,payload)) throw new AssertionError();
            } catch(java.io.IOException e){if(!wrong) throw e;}
            if(task.get(6,TimeUnit.SECONDS)==wrong) throw new AssertionError();
        }
        System.out.println("Transfer, wrong code and tampering tests passed");
    }
}
