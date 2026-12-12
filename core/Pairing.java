package uk.savepoint.local;

import java.net.Socket;
import java.io.*;
import java.security.*;
import java.security.spec.*;
import javax.crypto.KeyAgreement;
import static uk.savepoint.local.Snapshot.*;

/** Commit to both ephemeral keys before revealing either, then compare the transcript on both screens. */
final class Pairing {
    static String handshake(Socket s,boolean client)throws Exception {
        s.setSoTimeout(18000);
        KeyPairGenerator g=KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair keys=g.generateKeyPair();
        byte[] local=keys.getPublic().getEncoded();
        DataOutputStream out=new DataOutputStream(s.getOutputStream());
        DataInputStream in=new DataInputStream(s.getInputStream());
        out.writeInt(0x53505032);out.write(sha().digest(local));out.flush();
        require(in.readInt()==0x53505032,"Start pairing on both devices");
        byte[] commitment=new byte[32];in.readFully(commitment);
        out.writeInt(local.length);out.write(local);out.flush();
        int n=in.readInt();require(n>=64 && n<=160,"Invalid public key");
        byte[] remote=new byte[n];in.readFully(remote);
        require(MessageDigest.isEqual(sha().digest(remote),commitment) &&
                !MessageDigest.isEqual(local,remote),"Pairing mismatch");
        KeyAgreement k=KeyAgreement.getInstance("ECDH");k.init(keys.getPrivate());
        k.doPhase(KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(remote)),true);
        MessageDigest d=sha();d.update(k.generateSecret());d.update(client?local:remote);d.update(client?remote:local);
        return hex(d.digest());
    }
    static String digits(String secret)throws Exception{
        byte[] digest=Wire.mac(secret,31,new byte[0]);
        int value=java.nio.ByteBuffer.wrap(digest).getInt()&0x7fffffff;
        return String.format(java.util.Locale.ROOT,"%03d %03d",(value/1000)%1000,value%1000);
    }
}
