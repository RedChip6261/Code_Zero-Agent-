package app.codezero.glideplus;

import android.content.*;
import android.security.keystore.*;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

final class Vault {
  static final String ID = "glide.personal";

  static SharedPreferences prefs(Context c) {
    return c.getSharedPreferences("glide", 0);
  }

  static boolean has(Context c) {
    return prefs(c).contains("key");
  }

  static KeyStore store() throws Exception {
    KeyStore s = KeyStore.getInstance("AndroidKeyStore");
    s.load(null);
    return s;
  }

  static void save(Context c, String key) throws Exception {
    KeyStore s = store();
    if (!s.containsAlias(ID)) {
      KeyGenerator gen = KeyGenerator.getInstance("AES", "AndroidKeyStore");
      gen.init(
          new KeyGenParameterSpec.Builder(
                  ID, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
              .setBlockModes("GCM")
              .setEncryptionPaddings("NoPadding")
              .setKeySize(256)
              .build());
      gen.generateKey();
    }
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(Cipher.ENCRYPT_MODE, s.getKey(ID, null));
    byte[] data = cipher.doFinal(key.getBytes(StandardCharsets.UTF_8));
    if (!prefs(c)
        .edit()
        .putString("key", Base64.encodeToString(data, 2))
        .putString("iv", Base64.encodeToString(cipher.getIV(), 2))
        .commit()) throw new Exception();
  }

  static String get(Context c) throws Exception {
    SharedPreferences p = prefs(c);
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(
        Cipher.DECRYPT_MODE,
        store().getKey(ID, null),
        new GCMParameterSpec(128, Base64.decode(p.getString("iv", ""), 2)));
    return new String(
        cipher.doFinal(Base64.decode(p.getString("key", ""), 2)), StandardCharsets.UTF_8);
  }

  static void remove(Context c) {
    prefs(c).edit().remove("key").remove("iv").commit();
    try {
      store().deleteEntry(ID);
    } catch (Exception ignored) {
    }
  }
}
