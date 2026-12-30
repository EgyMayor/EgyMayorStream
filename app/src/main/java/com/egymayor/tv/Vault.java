package com.egymayor.tv;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.security.KeyStore;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

// The saved accounts, sealed with a key that never leaves the Android keystore, and the optional password-protected
// export. Nothing here ever writes a password to the preferences in clear on a device that can do better.
//
// Keystore AES-GCM needs API 23. Below that the class reports itself unavailable and the caller keeps the old
// behaviour instead of losing the accounts, so the same build still works on an old box.
class Vault {
  static final String ALIAS = "egymayor-accts";
  static final int ITER = 60000;                       // PBKDF2 rounds: about a second on a slow TV box, painful to guess
  static final int TAG_BITS = 128;

  static boolean available() { return android.os.Build.VERSION.SDK_INT >= 23; }

  static SecretKey key(boolean create) throws Exception {
    KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
    ks.load(null);
    java.security.Key k = ks.getKey(ALIAS, null);
    if (k instanceof SecretKey) return (SecretKey) k;
    if (!create) return null;
    KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
    g.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .setRandomizedEncryptionRequired(true)
        .build());
    return g.generateKey();
  }

  static String b64(byte[] b) { return android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP); }
  static byte[] unb64(String s) { return android.util.Base64.decode(s, android.util.Base64.NO_WRAP); }

  // "v1:<iv>:<ciphertext+tag>", or null when the keystore cannot do it: the caller then stores what it always did
  // rather than losing the accounts.
  static String seal(String plain) {
    if (!available() || plain == null) return null;
    try {
      SecretKey k = key(true);
      if (k == null) return null;
      Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
      c.init(Cipher.ENCRYPT_MODE, k);
      byte[] ct = c.doFinal(plain.getBytes("UTF-8"));
      return "v1:" + b64(c.getIV()) + ":" + b64(ct);
    } catch (Throwable t) { return null; }
  }
  // null on any failure: a key that was invalidated (app data restored to another device, keystore reset) must read
  // as "no accounts", never as a crash and never as a half-parsed list.
  static String open(String sealed) {
    if (!available() || sealed == null || !sealed.startsWith("v1:")) return null;
    try {
      String[] p = sealed.split(":");
      if (p.length != 3) return null;
      SecretKey k = key(false);
      if (k == null) return null;
      Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
      c.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(TAG_BITS, unb64(p[1])));
      return new String(c.doFinal(unb64(p[2])), "UTF-8");
    } catch (Throwable t) { return null; }
  }

  static SecretKeyFactory kdf() {
    try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256"); }
    catch (Throwable t) { try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1"); } catch (Throwable t2) { return null; } }
  }
  // The password-protected export: a self-describing JSON envelope. The salt and the round count travel with the
  // file so it can be opened on another device years later without knowing anything about this one.
  static String sealPassword(String plain, String pw) throws Exception {
    SecretKeyFactory f = kdf();
    if (f == null) throw new Exception("no key derivation on this device");
    byte[] salt = new byte[16]; new SecureRandom().nextBytes(salt);
    byte[] dk = f.generateSecret(new PBEKeySpec(pw.toCharArray(), salt, ITER, 256)).getEncoded();
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(dk, "AES"));
    byte[] ct = c.doFinal(plain.getBytes("UTF-8"));
    org.json.JSONObject o = new org.json.JSONObject();
    o.put("format", "egymayor-accounts-enc");
    o.put("v", 1);
    o.put("kdf", "PBKDF2WithHmacSHA256");
    o.put("iter", ITER);
    o.put("salt", b64(salt));
    o.put("iv", b64(c.getIV()));
    o.put("data", b64(ct));
    return o.toString(2);
  }
  static String openPassword(String json, String pw) throws Exception {
    org.json.JSONObject o = new org.json.JSONObject(json);
    SecretKeyFactory f = kdf();
    if (f == null) throw new Exception("no key derivation on this device");
    int iter = o.optInt("iter", ITER);
    byte[] dk = f.generateSecret(new PBEKeySpec(pw.toCharArray(), unb64(o.getString("salt")), iter, 256)).getEncoded();
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(dk, "AES"), new GCMParameterSpec(TAG_BITS, unb64(o.getString("iv"))));
    return new String(c.doFinal(unb64(o.getString("data"))), "UTF-8");
  }
  static boolean isPasswordExport(String json) { return json != null && json.contains("egymayor-accounts-enc"); }
}
