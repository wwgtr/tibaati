package com.saif.print.core;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Checks the APK's own signing certificate against the one it was built with, so a repackaged
 * copy (the welcome screen or subscribe prompt stripped out, then resigned with another key)
 * can be told apart from the original. This only reads the certificate already on the device;
 * it does not hide the app, inspect other apps, or resist a debugger — none of that is here.
 */
public final class Signature {
    private Signature() { }

    /** Baked in after the first signed build; "" until then, which always passes. */
    private static final String EXPECTED = "";

    public static boolean original(Context c) {
        if (EXPECTED.isEmpty()) return true;
        String got = fingerprint(c);
        return got != null && got.equals(EXPECTED);
    }

    /** The SHA-256 of the signing certificate, as hex. Null if it cannot be read. */
    public static String fingerprint(Context c) {
        try {
            android.content.pm.Signature[] list;
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo info = c.getPackageManager().getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
                list = info.signingInfo.hasMultipleSigners()
                        ? info.signingInfo.getApkContentsSigners() : info.signingInfo.getSigningCertificateHistory();
            } else {
                PackageInfo info = c.getPackageManager().getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNATURES);
                list = info.signatures;
            }
            if (list == null || list.length == 0) return null;
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            byte[] digest = sha.digest(list[0].toByteArray());
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (PackageManager.NameNotFoundException | NoSuchAlgorithmException impossible) {
            return null;
        }
    }
}
