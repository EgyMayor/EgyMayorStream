package com.egymayor.tv;

// Pure decision logic for the signing-certificate check. No Android classes, so this exact file is also
// compiled and exercised on a plain JVM (see HANDOFF.md), and the app calls the same method at runtime.
final class SignMatch {
  static final String COULD_NOT_READ = "Could not read the signing certificate of the downloaded file";
  static final String DIFFERENT = "The signing certificate is different, rejected";
  static final String INSTALLED_UNREADABLE = "Could not read the installed app's signing certificate";

  // null when the downloaded archive carries exactly the installed app's current signers, else the reason.
  // Fails closed: an empty or unreadable list on either side is never treated as a match.
  static String verdict(String[] installed, String[] downloaded) {
    if (installed == null || installed.length == 0) return INSTALLED_UNREADABLE;
    if (downloaded == null || downloaded.length == 0) return COULD_NOT_READ;
    if (downloaded.length != installed.length) return DIFFERENT;
    for (int i = 0; i < installed.length; i++) {
      if (installed[i] == null || downloaded[i] == null) return COULD_NOT_READ;
      if (!installed[i].equals(downloaded[i])) return DIFFERENT;
    }
    return null;
  }
}
