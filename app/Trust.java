package uk.savepoint.local;

import android.content.SharedPreferences;
import android.security.keystore.*;
import android.util.Base64;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

final class Trust {
    private static final String ALIAS="savepoint.pair.v2";
    static KeyStore store()throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);return ks;
    }
    static void remember(SharedPreferences prefs,String secret,String name,String address,String peer)throws Exception{
        KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build());
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,g.generateKey());
        String blob=Base64.encodeToString(c.doFinal(secret.getBytes("UTF-8")),Base64.NO_WRAP);
        Snapshot.require(prefs.edit().putString("iv",Base64.encodeToString(c.getIV(),Base64.NO_WRAP))
                .putString("blob",blob).putString("peer",peer).putString("name",name)
                .putString("address",address).commit(),"Could not remember device");
    }
    static String load(SharedPreferences prefs)throws Exception {
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,store().getKey(ALIAS,null),
            new GCMParameterSpec(128,Base64.decode(prefs.getString("iv",""),Base64.NO_WRAP)));
        return new String(c.doFinal(Base64.decode(prefs.getString("blob",""),Base64.NO_WRAP)),"UTF-8");
    }
    static void forget(SharedPreferences prefs)throws Exception{
        prefs.edit().remove("blob").remove("iv").remove("name").remove("address").remove("peer")
                .remove("last").remove("auto").commit();
        store().deleteEntry(ALIAS);
    }
}
