package uk.savepoint.local;

import java.io.*;
import java.net.Socket;
import java.security.MessageDigest;
import javax.crypto.*;
import javax.crypto.spec.*;
import static uk.savepoint.local.Snapshot.*;

/** Mutual challenge-response and independent, ordered AEAD streams. Never send a short decimal PIN. */
final class Channel {
    final DataInputStream in;
    final DataOutputStream out;
    final SecretKeySpec tx,rx;
    final String secret;
    long sent,received;
    Channel(Socket socket,boolean server,String code) throws Exception {
        socket.setSoTimeout(20000);
        in=new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        out=new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        byte[] both=new byte[64], rnd=new byte[32];
        Wire.RNG.nextBytes(rnd);
        out.writeInt(0x53500202);out.write(rnd);out.flush();
        require(in.readInt()==0x53500202,"Wrong service");
        System.arraycopy(rnd,0,both,server?0:32,32);
        in.readFully(both,server?32:0,32);
        out.write(Wire.mac(code,server?11:12,both));out.flush();
        byte[] proof=new byte[32];in.readFully(proof);
        require(MessageDigest.isEqual(proof,Wire.mac(code,server?12:11,both)),"Check pairing code");
        tx=new SecretKeySpec(Wire.mac(code,server?13:14,both),"AES");
        rx=new SecretKeySpec(Wire.mac(code,server?14:13,both),"AES");
        secret=hex(Wire.mac(code,15,both));
    }
    byte[] crypt(int mode,long seq,byte[] bytes) throws Exception {
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        byte[] nonce=java.nio.ByteBuffer.allocate(12).putInt(2).putLong(seq).array();
        cipher.init(mode,mode==Cipher.ENCRYPT_MODE?tx:rx,new GCMParameterSpec(128,nonce));
        return cipher.doFinal(bytes);
    }
    void send(byte[] plain)throws Exception{
        require(plain.length<=LIMIT,"Packet too large");
        byte[] enc=crypt(Cipher.ENCRYPT_MODE,sent++,plain);
        out.writeInt(enc.length);out.write(enc);out.flush();
    }
    byte[] get(int max)throws Exception{
        int n=in.readInt();require(n>=16 && n<=max+16,"Invalid packet");
        byte[] enc=new byte[n];in.readFully(enc);
        return crypt(Cipher.DECRYPT_MODE,received++,enc);
    }
    void say(String text)throws Exception{send(text.getBytes("UTF-8"));}
    String hear()throws Exception{return new String(get(8192),"UTF-8");}
}
