package com.vynk.app.util;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Date and time helpers compatible with Android 2.2. */
public final class TimeUtils {
    private TimeUtils() {
    }

    private static String pad(int v, int len) {
        String s = String.valueOf(v);
        while (s.length() < len) s = "0" + s;
        return s;
    }

    /** Parses ISO-8601 timestamps from PostgreSQL/JSON (with or without fraction and offset). */
    public static long parseIso(String iso) {
        if (iso == null) return 0L;
        try {
            String s = iso.trim();
            if (s.length() < 19) return 0L;
            String datePart = s.substring(0, 10);
            String timePart = s.substring(11, 19);
            String rest = s.length() > 19 ? s.substring(19) : "";
            int millis = 0;
            int offsetMinutes = 0;
            if (rest.startsWith(".")) {
                int i = 1;
                StringBuilder frac = new StringBuilder();
                while (i < rest.length() && Character.isDigit(rest.charAt(i))) {
                    if (frac.length() < 3) frac.append(rest.charAt(i));
                    i++;
                }
                while (frac.length() < 3) frac.append('0');
                millis = Integer.parseInt(frac.toString());
                rest = rest.substring(i);
            }
            if (rest.startsWith("+") || rest.startsWith("-")) {
                int sign = rest.charAt(0) == '-' ? -1 : 1;
                String tz = rest.substring(1).replace(":", "");
                if (tz.length() >= 2) {
                    int hh = Integer.parseInt(tz.substring(0, 2));
                    int mm = tz.length() >= 4 ? Integer.parseInt(tz.substring(2, 4)) : 0;
                    offsetMinutes = sign * (hh * 60 + mm);
                }
            }
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date d = f.parse(datePart + "T" + timePart);
            if (d == null) return 0L;
            return d.getTime() + millis - offsetMinutes * 60000L;
        } catch (Throwable t) {
            return 0L;
        }
    }

    public static String formatTime(long millis) {
        if (millis <= 0) return "";
        SimpleDateFormat f = new SimpleDateFormat("HH:mm", Locale.getDefault());
        return f.format(new Date(millis));
    }

    private static boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    public static String formatDay(long millis) {
        if (millis <= 0) return "";
        Calendar now = Calendar.getInstance();
        Calendar then = Calendar.getInstance();
        then.setTimeInMillis(millis);
        if (sameDay(now, then)) return "Today";
        now.add(Calendar.DAY_OF_YEAR, -1);
        if (sameDay(now, then)) return "Yesterday";
        Calendar thisYear = Calendar.getInstance();
        String pattern = then.get(Calendar.YEAR) == thisYear.get(Calendar.YEAR) ? "d MMM" : "d MMM yyyy";
        return new SimpleDateFormat(pattern, Locale.getDefault()).format(new Date(millis));
    }

    public static String listTime(long millis) {
        if (millis <= 0) return "";
        Calendar now = Calendar.getInstance();
        Calendar then = Calendar.getInstance();
        then.setTimeInMillis(millis);
        if (sameDay(now, then)) return formatTime(millis);
        now.add(Calendar.DAY_OF_YEAR, -1);
        if (sameDay(now, then)) return "Yesterday";
        return new SimpleDateFormat("dd/MM/yy", Locale.getDefault()).format(new Date(millis));
    }

    public static String timeAgo(long millis) {
        if (millis <= 0) return "";
        long diff = System.currentTimeMillis() - millis;
        if (diff < 60000L) return "just now";
        long minutes = diff / 60000L;
        if (minutes < 60) return minutes + "m ago";
        long hours = minutes / 60;
        if (hours < 24) return hours + "h ago";
        long days = hours / 24;
        if (days < 7) return days + "d ago";
        return new SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(new Date(millis));
    }

    public static String lastSeen(long millis) {
        if (millis <= 0) return "last seen recently";
        return "last seen " + timeAgo(millis);
    }

    public static String clockDuration(long seconds) {
        if (seconds < 0) seconds = 0;
        long m = seconds / 60;
        long s = seconds % 60;
        return pad((int) m, 2) + ":" + pad((int) s, 2);
    }

    public static String duration(int millis) {
        long sec = Math.max(0, millis / 1000);
        long m = sec / 60;
        long s = sec % 60;
        return m + ":" + pad((int) s, 2);
    }

    public static String fileSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return (bytes / 1024) + " KB";
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    public static String createdDate(long millis) {
        if (millis <= 0) return "";
        return new SimpleDateFormat("d MMMM yyyy", Locale.getDefault()).format(new Date(millis));
    }
}
