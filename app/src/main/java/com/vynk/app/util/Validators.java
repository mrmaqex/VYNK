package com.vynk.app.util;

import java.util.regex.Pattern;

/** Input validation shared by the account and profile screens. */
public final class Validators {
    private static final Pattern USERNAME = Pattern.compile("^[a-z0-9_]{3,20}$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}$");

    private Validators() {
    }

    public static boolean isValidUsername(String s) {
        return s != null && USERNAME.matcher(s).matches();
    }

    public static boolean isValidEmail(String s) {
        return s != null && s.length() <= 120 && EMAIL.matcher(s).matches();
    }
}
