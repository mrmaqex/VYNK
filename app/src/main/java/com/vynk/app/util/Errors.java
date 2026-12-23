package com.vynk.app.util;

import com.vynk.app.networking.ApiException;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

/** Turns exceptions into short messages that make sense to users. */
public final class Errors {
    private Errors() {
    }

    public static String friendly(Throwable t) {
        if (t == null) return "Something went wrong.";
        if (t instanceof OutOfMemoryError) return "The phone ran out of memory. Close other apps or use a smaller photo.";
        if (t instanceof ApiException) return ((ApiException) t).friendly();
        if (t instanceof UnknownHostException) return "No connection. Check your internet and try again.";
        if (t instanceof SocketTimeoutException) return "The connection timed out. Please try again.";
        if (t instanceof IOException) return "Network error. Check your connection and try again.";
        String m = t.getMessage();
        return (m == null || m.trim().length() == 0) ? "Something went wrong." : m;
    }
}
