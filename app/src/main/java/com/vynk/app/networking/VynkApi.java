package com.vynk.app.networking;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.HashMap;
import java.util.Map;

/** Thin wrappers around Supabase PostgREST, RPC and Storage REST endpoints. */
public final class VynkApi {
    private VynkApi() {
    }

    public static String enc(String value) {
        if (value == null) return "";
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return value;
        }
    }

    public static String rpcRaw(String fn, JSONObject args) throws ApiException {
        ApiResponse r = ApiClient.request("POST", "/rest/v1/rpc/" + fn, args == null ? "{}" : args.toString(), true, null, null);
        if (!r.ok()) throw new ApiException(r.code, AuthError.of(r));
        return r.text();
    }

    public static JSONObject rpcObject(String fn, JSONObject args) throws ApiException {
        String text = rpcRaw(fn, args);
        try {
            return new JSONObject(text);
        } catch (Throwable t) {
            throw new ApiException(500, "Bad server response");
        }
    }

    /** RPC that returns a scalar text/uuid value (for example a conversation id). */
    public static String rpcString(String fn, JSONObject args) throws ApiException {
        String text = rpcRaw(fn, args).trim();
        try {
            JSONArray one = new JSONArray("[" + text + "]");
            return one.isNull(0) ? null : String.valueOf(one.get(0));
        } catch (Throwable t) {
            return text.replace("\"", "");
        }
    }

    public static JSONArray rpcArray(String fn, JSONObject args) throws ApiException {
        String text = rpcRaw(fn, args);
        try {
            return new JSONArray(text);
        } catch (Throwable t) {
            throw new ApiException(500, "Bad server response");
        }
    }

    public static String rpcVoid(String fn, JSONObject args) throws ApiException {
        return rpcRaw(fn, args);
    }

    public static JSONArray select(String query) throws ApiException {
        ApiResponse r = ApiClient.request("GET", "/rest/v1/" + query, null, true, null, null);
        if (!r.ok()) throw new ApiException(r.code, AuthError.of(r));
        try {
            return new JSONArray(r.text());
        } catch (Throwable t) {
            throw new ApiException(500, "Bad server response");
        }
    }

    public static JSONObject insert(String table, JSONArray rows, boolean returning) throws ApiException {
        Map<String, String> headers = new HashMap<String, String>();
        headers.put("Prefer", returning ? "return=representation" : "return=minimal");
        ApiResponse r = ApiClient.request("POST", "/rest/v1/" + table, rows.toString(), true, null, null, headers);
        if (!r.ok()) throw new ApiException(r.code, AuthError.of(r));
        if (!returning) return new JSONObject();
        try {
            JSONArray arr = new JSONArray(r.text());
            return arr.length() > 0 ? arr.getJSONObject(0) : new JSONObject();
        } catch (Throwable t) {
            return new JSONObject();
        }
    }

    public static JSONArray insertMany(String table, JSONArray rows, boolean returning) throws ApiException {
        Map<String, String> headers = new HashMap<String, String>();
        headers.put("Prefer", returning ? "return=representation" : "return=minimal");
        ApiResponse r = ApiClient.request("POST", "/rest/v1/" + table, rows.toString(), true, null, null, headers);
        if (!r.ok()) throw new ApiException(r.code, AuthError.of(r));
        if (!returning) return new JSONArray();
        try {
            return new JSONArray(r.text());
        } catch (Throwable t) {
            return new JSONArray();
        }
    }

    public static JSONObject upsert(String table, String onConflict, JSONObject row, boolean returning) throws ApiException {
        Map<String, String> headers = new HashMap<String, String>();
        headers.put("Prefer", returning ? "resolution=merge-duplicates,return=representation" : "resolution=merge-duplicates,return=minimal");
        String path = "/rest/v1/" + table + (onConflict != null ? "?on_conflict=" + enc(onConflict) : "");
        ApiResponse r = ApiClient.request("POST", path, "[" + row.toString() + "]", true, null, null, headers);
        if (!r.ok()) throw new ApiException(r.code, AuthError.of(r));
        if (!returning) return new JSONObject();
        try {
            JSONArray arr = new JSONArray(r.text());
            return arr.length() > 0 ? arr.getJSONObject(0) : new JSONObject();
        } catch (Throwable t) {
            return new JSONObject();
        }
    }

    public static void delete(String table, String query) throws ApiException {
        ApiResponse r = ApiClient.request("DELETE", "/rest/v1/" + table + "?" + query, null, true, null, null);
        if (!r.ok()) throw new ApiException(r.code, AuthError.of(r));
    }

    public static JSONObject upload(String bucket, String path, byte[] data, String contentType, boolean upsert) throws ApiException {
        Map<String, String> headers = new HashMap<String, String>();
        if (upsert) headers.put("x-upsert", "true");
        ApiResponse r = ApiClient.request("POST", "/storage/v1/object/" + bucket + "/" + path, null, true, data, contentType, headers);
        if (!r.ok()) throw new ApiException(r.code, AuthError.of(r));
        try {
            return new JSONObject(r.text());
        } catch (Throwable t) {
            return new JSONObject();
        }
    }

    public static void deleteObject(String bucket, String path) throws ApiException {
        ApiResponse r = ApiClient.request("DELETE", "/storage/v1/object/" + bucket + "/" + path, null, true, null, null);
        if (!r.ok()) throw new ApiException(r.code, AuthError.of(r));
    }

    public static byte[] download(String bucket, String path) throws ApiException {
        ApiResponse r = ApiClient.request("GET", "/storage/v1/object/authenticated/" + bucket + "/" + path, null, true, null, null);
        if (!r.ok()) throw new ApiException(r.code, AuthError.of(r));
        return r.bytes == null ? new byte[0] : r.bytes;
    }

    /** Helper to keep AuthManager free of a VynkApi dependency. */
    private static final class AuthError {
        static String of(ApiResponse r) {
            return com.vynk.app.auth.AuthManager.extractError(r);
        }
    }
}
