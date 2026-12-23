package com.vynk.app.contacts;

import java.security.MessageDigest;

/** Phone number normalisation + SHA-256 hashing for private contact discovery. */
public final class PhoneHash {
    private PhoneHash() {
    }

    /** Digits only, international "00" prefix removed. Never leaves the device in plain form. */
    public static String normalize(String raw) {
        if (raw == null) return "";
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch >= '0' && ch <= '9') digits.append(ch);
        }
        String d = digits.toString();
        if (d.startsWith("00")) d = d.substring(2);
        return d;
    }

    public static String sha256Hex(String value) {
        if (value == null) return null;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] out = md.digest(value.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder(out.length * 2);
            for (byte b : out) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    public static String hashPhone(String raw) {
        String n = normalize(raw);
        if (n.length() < 6) return null;
        return sha256Hex(n);
    }
}
