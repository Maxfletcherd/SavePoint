package uk.savepoint.local;

import java.io.*;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import java.nio.charset.StandardCharsets;

final class Wire {
    static final int LIMIT = 32*1024*1024, PORT = 45831;
    static final SecureRandom RNG = new SecureRandom();

    static String code() {
        StringBuilder s = new StringBuilder();
        for (int i=0; i<20; i++) s.append("0123456789ABCDEF".charAt(RNG.nextInt(16)));
        return s.toString();
    }
    static byte[] mac(String code, int purpose, byte[] nonce) throws Exception {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(code.getBytes(StandardCharsets.US_ASCII),"HmacSHA256"));
        m.update((byte)purpose);
        return m.doFinal(nonce);
    }
    static byte[] crypt(int mode, String code, byte[] nonce, byte[] data) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(mode,new SecretKeySpec(mac(code,2,nonce),"AES"),new GCMParameterSpec(128,nonce,0,12));
        return c.doFinal(data);
    }
    static void send(InputStream input, OutputStream out, String code, byte[] zip) throws Exception {
        byte[] nonce = new byte[32], proof = new byte[32];
        RNG.nextBytes(nonce);
        out.write(nonce);
        out.flush();
        DataInputStream in = new DataInputStream(input);
        in.readFully(proof);
        if (!MessageDigest.isEqual(proof,mac(code,1,nonce))) throw new IOException("Wrong code");
        byte[] data = crypt(Cipher.ENCRYPT_MODE,code,nonce,zip);
        new DataOutputStream(out).writeInt(data.length);
        out.write(data);
        out.flush();
        in.readFully(proof);
        if (!MessageDigest.isEqual(proof,mac(code,3,nonce))) throw new IOException("No receipt");
    }
    static byte[] fetch(InputStream input, OutputStream out, String code) throws Exception {
        DataInputStream in = new DataInputStream(input);
        byte[] nonce = new byte[32];
        in.readFully(nonce);
        out.write(mac(code,1,nonce));
        out.flush();
        int size = in.readInt();
        if (size<=16 || size>LIMIT+16) throw new IOException("Invalid size");
        byte[] data = new byte[size];
        in.readFully(data);
        byte[] zip = crypt(Cipher.DECRYPT_MODE,code,nonce,data);
        out.write(mac(code,3,nonce));
        out.flush();
        return zip;
    }
}
