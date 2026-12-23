package com.vynk.app.networking.tls;

import java.io.IOException;

/**
 * Certificate validation for the Supabase endpoint on old Android versions.
 *
 * Android 2.2 - 4.4 does not trust the current Google Trust Services root CAs
 * (they did not exist when those phones were made), so the app validates the chain
 * against the pinned GTS Root R4 certificate that signs the *.supabase.co chain.
 * The leaf host name, validity dates, CA flags and every ECDSA signature are checked.
 */
public final class PinnedTrust {
    private PinnedTrust() {
    }

    // Google Trust Services, GTS Root R4 (EC P-384, self-signed, valid 2016-06-22 to 2036-06-22).
    // https://pki.goog/repo/certs/gtsr4.pem
    private static final String ROOT_R4_B64 =
            "MIICCTCCAY6gAwIBAgINAgPlwGjvYxqccpBQUjAKBggqhkjOPQQDAzBHMQswCQYD"
            + "VQQGEwJVUzEiMCAGA1UEChMZR29vZ2xlIFRydXN0IFNlcnZpY2VzIExMQzEUMBIG"
            + "A1UEAxMLR1RTIFJvb3QgUjQwHhcNMTYwNjIyMDAwMDAwWhcNMzYwNjIyMDAwMDAw"
            + "WjBHMQswCQYDVQQGEwJVUzEiMCAGA1UEChMZR29vZ2xlIFRydXN0IFNlcnZpY2Vz"
            + "IExMQzEUMBIGA1UEAxMLR1RTIFJvb3QgUjQwdjAQBgcqhkjOPQIBBgUrgQQAIgNi"
            + "AATzdHOnaItgrkO4NcWBMHtLSZ37wWHO5t5GvWvVYRg1rkDdc/eJkTBa6zzuhXyi"
            + "QHY7qca4R9gq55KRanPpsXI5nymfopjTX15YhmUPoYRlBtHci8nHc8iMai/lxKvR"
            + "HYqjQjBAMA4GA1UdDwEB/wQEAwIBhjAPBgNVHRMBAf8EBTADAQH/MB0GA1UdDgQW"
            + "BBSATNbrdP9JNqPV2Py1PsVq8JQdjDAKBggqhkjOPQQDAwNpADBmAjEA6ED/g94D"
            + "9J+uHXqnLrmvT/aDHQ4thQEd0dlq7A/Cr8deVl5c1RxYIigL9zC2L7F8AjEA8GE8"
            + "p/SgguMh1YQdc4acLa/KNJvxn7kjNuK8YAOdgLOaVsjh4rsUecrNIdSUtUlD";

    private static volatile X509Cert root;

    // Chains that already passed the ECDSA signature checks (same raw bytes). On Android 2.2 - 2.3
    // signature checks are slow, and the Supabase chain changes only every few months, so a chain
    // is verified once per app run. Host name and validity dates are checked on every handshake.
    private static final byte[][][] VERIFIED = new byte[4][][];

    static X509Cert root() {
        X509Cert r = root;
        if (r == null) {
            byte[] der = base64Decode(ROOT_R4_B64);
            r = X509Cert.parse(der);
            root = r;
        }
        return r;
    }

    /**
     * Validates the server certificate chain for host and returns the leaf certificate.
     * chain[0] is the server (leaf) certificate.
     */
    public static X509Cert validate(byte[][] chain, String host, long nowMs) throws IOException {
        if (chain == null || chain.length == 0) throw new IOException("TLS: server sent no certificate");
        X509Cert pinned = root();
        X509Cert[] certs = new X509Cert[chain.length];
        try {
            for (int i = 0; i < chain.length; i++) {
                certs[i] = X509Cert.parse(chain[i]);
            }
        } catch (RuntimeException e) {
            throw new IOException("TLS: could not parse the server certificate");
        }
        X509Cert leaf = certs[0];
        if (!leaf.matchesHost(host)) {
            throw new IOException("TLS: the server certificate is not valid for " + host);
        }
        if (!leaf.validAt(nowMs)) {
            throw new IOException("TLS: the server certificate is expired or not yet valid (check the device date and time)");
        }
        if (leaf.isCa) throw new IOException("TLS: the server sent a CA certificate as its own certificate");
        if (leaf.hasEku && !leaf.ekuServerAuth) {
            throw new IOException("TLS: the server certificate is not valid for server authentication");
        }

        boolean cached = isCached(chain);
        X509Cert result = buildChain(chain, certs, pinned, nowMs, !cached);
        if (!cached) remember(chain);
        return result;
    }

    private static synchronized boolean isCached(byte[][] chain) {
        for (int k = 0; k < VERIFIED.length; k++) {
            if (sameChain(VERIFIED[k], chain)) return true;
        }
        return false;
    }

    private static synchronized void remember(byte[][] chain) {
        for (int i = VERIFIED.length - 1; i > 0; i--) VERIFIED[i] = VERIFIED[i - 1];
        VERIFIED[0] = chain;
    }

    private static boolean sameChain(byte[][] a, byte[][] b) {
        if (a == null || b == null || a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) {
            if (a[i] == null || b[i] == null || a[i].length != b[i].length) return false;
            for (int j = 0; j < a[i].length; j++) {
                if (a[i][j] != b[i][j]) return false;
            }
        }
        return true;
    }

    private static X509Cert buildChain(byte[][] chain, X509Cert[] certs, X509Cert pinned, long nowMs, boolean verifySignatures) throws IOException {
        X509Cert leaf = certs[0];
        boolean[] used = new boolean[certs.length];
        X509Cert cur = leaf;
        int intermediatesBelow = 0;
        for (int step = 0; step < 6; step++) {
            if (cur.sameCert(pinned)) return leaf;
            X509Cert issuer = null;
            int issuerIndex = -1;
            for (int i = 1; i < certs.length; i++) {
                if (used[i]) continue;
                X509Cert c = certs[i];
                if (!c.isCa) continue;
                if (!c.validAt(nowMs)) continue;
                if (c.pathLen >= 0 && intermediatesBelow > c.pathLen) continue;
                if (!X509Cert.nameEquals(c.subject, cur.issuer)) continue;
                if (verifySignatures && !signedBy(cur, c)) continue;
                issuer = c;
                issuerIndex = i;
                break;
            }
            if (issuer == null) {
                if (X509Cert.nameEquals(pinned.subject, cur.issuer) && pinned.validAt(nowMs)
                        && (!verifySignatures || signedBy(cur, pinned))) {
                    return leaf;
                }
                throw new IOException("TLS: the server certificate is not issued by the pinned Supabase CA (GTS Root R4)");
            }
            used[issuerIndex] = true;
            if (X509Cert.nameEquals(issuer.subject, pinned.subject) && issuer.publicKeyEquals(pinned)) {
                // Cross-signed copy of the pinned root (for example the GTS Root R4 cross-signed by GlobalSign).
                return leaf;
            }
            cur = issuer;
            intermediatesBelow++;
        }
        throw new IOException("TLS: certificate chain is too long");
    }

    private static boolean signedBy(X509Cert child, X509Cert issuer) {
        try {
            String alg;
            if ("1.2.840.10045.4.3.2".equals(child.sigAlgOid)) {
                alg = "SHA256withECDSA";
            } else if ("1.2.840.10045.4.3.3".equals(child.sigAlgOid)) {
                alg = "SHA384withECDSA";
            } else {
                return false;
            }
            Ec.Point pub = Ec.decodePoint(issuer.curve, issuer.point, 0, issuer.point.length);
            return Ec.verifyDerSignature(issuer.curve, pub, alg, child.tbs, child.signature);
        } catch (RuntimeException e) {
            return false;
        }
    }

    static byte[] base64Decode(String s) {
        int[] map = new int[128];
        for (int i = 0; i < 128; i++) map[i] = -1;
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        for (int i = 0; i < alphabet.length(); i++) map[alphabet.charAt(i)] = i;
        int len = s.length();
        int pad = 0;
        if (len > 0 && s.charAt(len - 1) == '=') pad++;
        if (len > 1 && s.charAt(len - 2) == '=') pad++;
        byte[] out = new byte[(len / 4) * 3 - pad];
        int op = 0;
        int buffer = 0, bits = 0;
        for (int i = 0; i < len; i++) {
            char ch = s.charAt(i);
            if (ch == '=' || ch == '\n' || ch == '\r' || ch == ' ') continue;
            int v = ch < 128 ? map[ch] : -1;
            if (v < 0) throw new IllegalArgumentException("Bad base64");
            buffer = (buffer << 6) | v;
            bits += 6;
            if (bits >= 8) {
                bits -= 8;
                out[op++] = (byte) (buffer >> bits);
            }
        }
        return out;
    }
}
