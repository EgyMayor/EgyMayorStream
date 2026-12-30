package com.egymayor.tv;
import android.content.Context;
import android.content.pm.*;
import android.os.Build;
import android.util.Log;
import java.io.File;
import java.security.MessageDigest;
import java.util.Arrays;

// Signing-certificate check for a downloaded APK.
// Pure framework code with no app dependencies, so this exact file is also compiled into the emulator
// probe and the shipped logic can be exercised on an API 28 image.
final class Sign {
  static final String TAG = "EgyMayorSign";
  static final String COULD_NOT_READ = SignMatch.COULD_NOT_READ;
  static final String DIFFERENT = SignMatch.DIFFERENT;

  // GET_SIGNATURES is what makes getPackageArchiveInfo collect AND verify the archive's
  // certificates. On API 28 and later, asking for GET_SIGNING_CERTIFICATES alone returns a null
  // signingInfo, because AOSP PackageManager.getPackageArchiveInfo only collects certificates
  // inside `if ((flags & GET_SIGNATURES) != 0)`. That was the 1.1.4 update bug.
  static int flags() { return PackageManager.GET_SIGNATURES | PackageManager.GET_SIGNING_CERTIFICATES; }

  static String sha256(byte[] b) {
    try {
      MessageDigest md = MessageDigest.getInstance("SHA-256");
      StringBuilder s = new StringBuilder();
      for (byte x : md.digest(b)) s.append(String.format("%02x", x));
      return s.toString();
    } catch (Throwable t) { return null; }
  }

  // certificate fingerprints of the signers the platform reports for a package, sorted, or null.
  // Only what the platform verified is ever used; nothing is read out of the zip by hand.
  @SuppressWarnings("deprecation")
  static String[] signers(PackageInfo p) {
    Signature[] s = null;
    if (p == null) return null;
    if (Build.VERSION.SDK_INT >= 28) { if (p.signingInfo != null) s = p.signingInfo.getApkContentsSigners(); }
    else s = p.signatures;
    if (s == null || s.length == 0) return null;
    String[] out = new String[s.length];
    for (int i = 0; i < s.length; i++) { out[i] = sha256(s[i].toByteArray()); if (out[i] == null) return null; }
    Arrays.sort(out);
    return out;
  }

  // null when the archive is signed by the installed app's own current signer, otherwise the reason to show.
  // Fails closed: if the platform gives no verified signing info, the update is refused.
  static String check(Context c, File f, int wantCode) {
    PackageManager pm = c.getPackageManager();
    PackageInfo ni = null, oi = null;
    try { ni = pm.getPackageArchiveInfo(f.getAbsolutePath(), flags()); }
    catch (Throwable t) { if (com.egymayor.tv.BuildConfig.DEBUG) Log.w(TAG, "archive read failed: " + t); }
    if (ni == null) return "The downloaded file is not a valid app";
    if (!c.getPackageName().equals(ni.packageName)) return "The downloaded file is a different app, rejected";
    try { oi = pm.getPackageInfo(c.getPackageName(), flags()); }
    catch (Throwable t) { if (com.egymayor.tv.BuildConfig.DEBUG) Log.w(TAG, "installed package read failed: " + t); }
    if (oi == null) return "Could not read the installed app's signing certificate";
    if (ni.versionCode <= oi.versionCode) return "The downloaded file is not newer than the installed version";
    if (wantCode > 0 && ni.versionCode != wantCode) return "The downloaded version does not match the version file, rejected";
    String[] mine = signers(oi), theirs = signers(ni);
    if (com.egymayor.tv.BuildConfig.DEBUG) Log.i(TAG, "installed signer=" + Arrays.toString(mine) + " downloaded signer=" + Arrays.toString(theirs));
    return SignMatch.verdict(mine, theirs);
  }
}
