package com.vynk.app.networking.tls;

import java.math.BigInteger;
import java.security.SecureRandom;

/**
 * Elliptic curve math for the two NIST curves used by the Supabase endpoint
 * (P-256 for the server key, P-384 for the certificate chain): ECDH key agreement
 * and ECDSA signature verification, in plain Java with BigInteger.
 */
public final class Ec {
    private Ec() {
    }

    private static final BigInteger TWO = BigInteger.valueOf(2);
    private static final BigInteger THREE = BigInteger.valueOf(3);
    private static final BigInteger FOUR = BigInteger.valueOf(4);
    private static final BigInteger EIGHT = BigInteger.valueOf(8);

    public static final class Curve {
        public final String oid;
        public final int fieldBytes;
        public final BigInteger p;
        public final BigInteger a;
        public final BigInteger b;
        public final BigInteger n;
        public final BigInteger gx;
        public final BigInteger gy;

        Curve(String oid, int fieldBytes, String p, String a, String b, String n, String gx, String gy) {
            this.oid = oid;
            this.fieldBytes = fieldBytes;
            this.p = new BigInteger(p, 16);
            this.a = new BigInteger(a, 16);
            this.b = new BigInteger(b, 16);
            this.n = new BigInteger(n, 16);
            this.gx = new BigInteger(gx, 16);
            this.gy = new BigInteger(gy, 16);
        }
    }

    public static final Curve P256 = new Curve("1.2.840.10045.3.1.7", 32,
            "ffffffff00000001000000000000000000000000ffffffffffffffffffffffff",
            "ffffffff00000001000000000000000000000000fffffffffffffffffffffffc",
            "5ac635d8aa3a93e7b3ebbd55769886bc651d06b0cc53b0f63bce3c3e27d2604b",
            "ffffffff00000000ffffffffffffffffbce6faada7179e84f3b9cac2fc632551",
            "6b17d1f2e12c4247f8bce6e563a440f277037d812deb33a0f4a13945d898c296",
            "4fe342e2fe1a7f9b8ee7eb4a7c0f9e162bce33576b315ececbb6406837bf51f5");

    public static final Curve P384 = new Curve("1.3.132.0.34", 48,
            "fffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffeffffffff0000000000000000ffffffff",
            "fffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffeffffffff0000000000000000fffffffc",
            "b3312fa7e23ee7e4988e056be3f82d19181d9c6efe8141120314088f5013875ac656398d8a2ed19d2a85c8edd3ec2aef",
            "ffffffffffffffffffffffffffffffffffffffffffffffffc7634d81f4372ddf581a0db248b0a77aecec196accc52973",
            "aa87ca22be8b05378eb1c71ef320ad746e1d3b628ba79b9859f741e082542a385502f25dbf55296c3a545e3872760ab7",
            "3617de4a96262c6f5d9e98bf9292dc29f8f41dbd289a147ce9da3113b5f0b8c00a60b1ce1d7e819d7a431d7c90ea0e5f");

    public static Curve byOid(String oid) {
        if (P256.oid.equals(oid)) return P256;
        if (P384.oid.equals(oid)) return P384;
        return null;
    }

    /** Affine point. A null Point means the point at infinity. */
    public static final class Point {
        public final BigInteger x;
        public final BigInteger y;

        public Point(BigInteger x, BigInteger y) {
            this.x = x;
            this.y = y;
        }
    }

    public static boolean isOnCurve(Curve c, BigInteger x, BigInteger y) {
        if (x == null || y == null) return false;
        if (x.signum() < 0 || x.compareTo(c.p) >= 0) return false;
        if (y.signum() < 0 || y.compareTo(c.p) >= 0) return false;
        BigInteger lhs = y.multiply(y).mod(c.p);
        BigInteger rhs = x.multiply(x).mod(c.p).multiply(x).add(c.a.multiply(x)).add(c.b).mod(c.p);
        return lhs.equals(rhs);
    }

    public static byte[] encodePoint(Point p) {
        // Only uncompressed points are used here (P-256 for ECDHE); caller picks the length.
        int fb = p.x.bitLength() > 256 ? 48 : 32;
        return encodePoint(p, fb);
    }

    public static byte[] encodePoint(Point p, int fieldBytes) {
        byte[] out = new byte[1 + 2 * fieldBytes];
        out[0] = 0x04;
        writeFixed(p.x, out, 1, fieldBytes);
        writeFixed(p.y, out, 1 + fieldBytes, fieldBytes);
        return out;
    }

    /** Decodes an uncompressed point (0x04 || X || Y) and checks that it is on the curve. */
    public static Point decodePoint(Curve c, byte[] buf, int off, int len) {
        if (buf == null || len != 1 + 2 * c.fieldBytes || off < 0 || off + len > buf.length) {
            throw new IllegalArgumentException("TLS: bad EC point length");
        }
        if ((buf[off] & 0xff) != 0x04) throw new IllegalArgumentException("TLS: only uncompressed EC points are supported");
        BigInteger x = new BigInteger(1, copyOfRange(buf, off + 1, off + 1 + c.fieldBytes));
        BigInteger y = new BigInteger(1, copyOfRange(buf, off + 1 + c.fieldBytes, off + len));
        if (!isOnCurve(c, x, y)) throw new IllegalArgumentException("TLS: EC point is not on the curve");
        return new Point(x, y);
    }

    public static BigInteger randomScalar(Curve c, SecureRandom rnd) {
        byte[] b = new byte[c.fieldBytes];
        while (true) {
            rnd.nextBytes(b);
            BigInteger d = new BigInteger(1, b);
            if (d.signum() > 0 && d.compareTo(c.n) < 0) return d;
        }
    }

    public static Point publicFromPrivate(Curve c, BigInteger d) {
        return multiply(c, d, new Point(c.gx, c.gy));
    }

    /** ECDH shared secret: the x coordinate of d * pub, as a fixed-length big-endian byte array. */
    public static byte[] ecdh(Curve c, BigInteger d, Point pub) {
        Point shared = multiply(c, d, pub);
        if (shared == null) throw new IllegalArgumentException("TLS: ECDH produced the point at infinity");
        byte[] out = new byte[c.fieldBytes];
        writeFixed(shared.x, out, 0, c.fieldBytes);
        return out;
    }

    public static Point multiply(Curve c, BigInteger k, Point p) {
        if (p == null) return null;
        if (c == P256 || c == P384) return FastEc.multiply(c, k, p);
        return multiplyBig(c, k, p);
    }

    /** Reference implementation with BigInteger (used for tests and unknown curves). */
    static Point multiplyBig(Curve c, BigInteger k, Point p) {
        if (p == null) return null;
        BigInteger kk = k.mod(c.n);
        if (kk.signum() == 0) return null;
        BigInteger[] r = {BigInteger.ZERO, BigInteger.ONE, BigInteger.ZERO};
        BigInteger[] a = {p.x, p.y, BigInteger.ONE};
        for (int i = kk.bitLength() - 1; i >= 0; i--) {
            r = jDouble(c, r);
            if (kk.testBit(i)) r = jAdd(c, r, a);
        }
        return toAffine(c, r);
    }

    private static BigInteger[] jDouble(Curve c, BigInteger[] pt) {
        BigInteger p = c.p;
        BigInteger x = pt[0], y = pt[1], z = pt[2];
        if (z.signum() == 0 || y.signum() == 0) return new BigInteger[]{BigInteger.ZERO, BigInteger.ONE, BigInteger.ZERO};
        BigInteger z2 = z.multiply(z).mod(p);
        // M = 3 * (X - Z^2) * (X + Z^2) because a = -3
        BigInteger m = THREE.multiply(x.subtract(z2).multiply(x.add(z2))).mod(p);
        BigInteger y2 = y.multiply(y).mod(p);
        BigInteger s = FOUR.multiply(x).multiply(y2).mod(p);
        BigInteger x3 = m.multiply(m).subtract(TWO.multiply(s)).mod(p);
        BigInteger y3 = m.multiply(s.subtract(x3)).subtract(EIGHT.multiply(y2).multiply(y2)).mod(p);
        BigInteger z3 = TWO.multiply(y).multiply(z).mod(p);
        return new BigInteger[]{x3, y3, z3};
    }

    private static BigInteger[] jAdd(Curve c, BigInteger[] p1, BigInteger[] p2) {
        BigInteger p = c.p;
        if (p1[2].signum() == 0) return p2;
        if (p2[2].signum() == 0) return p1;
        BigInteger z1z1 = p1[2].multiply(p1[2]).mod(p);
        BigInteger z2z2 = p2[2].multiply(p2[2]).mod(p);
        BigInteger u1 = p1[0].multiply(z2z2).mod(p);
        BigInteger u2 = p2[0].multiply(z1z1).mod(p);
        BigInteger s1 = p1[1].multiply(p2[2]).multiply(z2z2).mod(p);
        BigInteger s2 = p2[1].multiply(p1[2]).multiply(z1z1).mod(p);
        if (u1.equals(u2)) {
            if (s1.equals(s2)) return jDouble(c, p1);
            return new BigInteger[]{BigInteger.ZERO, BigInteger.ONE, BigInteger.ZERO};
        }
        BigInteger h = u2.subtract(u1).mod(p);
        BigInteger r = s2.subtract(s1).mod(p);
        BigInteger h2 = h.multiply(h).mod(p);
        BigInteger h3 = h2.multiply(h).mod(p);
        BigInteger u1h2 = u1.multiply(h2).mod(p);
        BigInteger x3 = r.multiply(r).subtract(h3).subtract(TWO.multiply(u1h2)).mod(p);
        BigInteger y3 = r.multiply(u1h2.subtract(x3)).subtract(s1.multiply(h3)).mod(p);
        BigInteger z3 = h.multiply(p1[2]).multiply(p2[2]).mod(p);
        return new BigInteger[]{x3, y3, z3};
    }

    private static Point toAffine(Curve c, BigInteger[] pt) {
        BigInteger p = c.p;
        BigInteger z = pt[2];
        if (z.signum() == 0) return null;
        BigInteger zi = z.modInverse(p);
        BigInteger zi2 = zi.multiply(zi).mod(p);
        BigInteger x = pt[0].multiply(zi2).mod(p);
        BigInteger y = pt[1].multiply(zi2).multiply(zi).mod(p);
        return new Point(x, y);
    }

    /** ECDSA verification over a message hash (already computed). */
    public static boolean verifyEcdsa(Curve c, Point pub, byte[] hash, BigInteger r, BigInteger s) {
        if (pub == null || r == null || s == null) return false;
        if (r.signum() <= 0 || r.compareTo(c.n) >= 0) return false;
        if (s.signum() <= 0 || s.compareTo(c.n) >= 0) return false;
        int nBits = c.n.bitLength();
        BigInteger e = new BigInteger(1, hash);
        if (hash.length * 8 > nBits) {
            e = e.shiftRight(hash.length * 8 - nBits);
        }
        if (c == P256 || c == P384) return FastEc.verifyEcdsa(c, pub, r, s, e);
        return verifyEcdsaBig(c, pub, e, r, s);
    }

    /** Reference implementation with BigInteger (used for tests). */
    static boolean verifyEcdsaBig(Curve c, Point pub, BigInteger e, BigInteger r, BigInteger s) {
        if (pub == null || r == null || s == null) return false;
        if (r.signum() <= 0 || r.compareTo(c.n) >= 0) return false;
        if (s.signum() <= 0 || s.compareTo(c.n) >= 0) return false;
        BigInteger w = s.modInverse(c.n);
        BigInteger u1 = e.multiply(w).mod(c.n);
        BigInteger u2 = r.multiply(w).mod(c.n);
        BigInteger[] g = {c.gx, c.gy, BigInteger.ONE};
        BigInteger[] q = {pub.x, pub.y, BigInteger.ONE};
        BigInteger[] sum = {BigInteger.ZERO, BigInteger.ONE, BigInteger.ZERO};
        if (u1.signum() != 0) sum = jAdd(c, sum, scalarJacobian(c, u1, g));
        if (u2.signum() != 0) sum = jAdd(c, sum, scalarJacobian(c, u2, q));
        Point x = toAffine(c, sum);
        if (x == null) return false;
        return x.x.mod(c.n).equals(r);
    }

    private static BigInteger[] scalarJacobian(Curve c, BigInteger k, BigInteger[] pt) {
        BigInteger[] r = {BigInteger.ZERO, BigInteger.ONE, BigInteger.ZERO};
        BigInteger[] a = pt;
        for (int i = k.bitLength() - 1; i >= 0; i--) {
            r = jDouble(c, r);
            if (k.testBit(i)) r = jAdd(c, r, a);
        }
        return r;
    }

    /**
     * Verifies a DER-encoded ECDSA signature over a message. Uses the platform provider when
     * available (Android 4.0+) and falls back to the pure-Java BigInteger code otherwise.
     */
    public static boolean verifyDerSignature(Curve c, Point pub, String sigAlg, byte[] message, byte[] derSig) {
        Boolean fast = PlatformCrypto.verifyEcdsa(c, pub, sigAlg, message, derSig);
        if (fast != null) return fast.booleanValue();
        byte[] hash = "SHA384withECDSA".equals(sigAlg) ? Sha2.sha384(message) : Sha2.sha256(message);
        return verifyDerSignature(c, pub, hash, derSig);
    }

    /** Verifies a DER-encoded ECDSA signature (SEQUENCE { INTEGER r, INTEGER s }). */
    public static boolean verifyDerSignature(Curve c, Point pub, byte[] hash, byte[] derSig) {
        if (hash == null || derSig == null) return false;
        try {
            Der d = new Der(derSig, 0, derSig.length);
            Der.Tlv seq = d.next();
            if (seq.tag != 0x30 || d.hasMore()) return false;
            Der sd = seq.content;
            Der.Tlv rt = sd.next();
            Der.Tlv st = sd.next();
            if (rt.tag != 0x02 || st.tag != 0x02 || sd.hasMore()) return false;
            BigInteger r = new BigInteger(rt.contentBytes());
            BigInteger s = new BigInteger(st.contentBytes());
            return verifyEcdsa(c, pub, hash, r, s);
        } catch (RuntimeException e) {
            return false;
        }
    }

    static byte[] copyOfRange(byte[] src, int from, int to) {
        byte[] out = new byte[to - from];
        System.arraycopy(src, from, out, 0, out.length);
        return out;
    }

    public static void writeFixed(BigInteger v, byte[] out, int off, int len) {
        byte[] raw = v.toByteArray();
        int src = 0;
        if (raw.length > len) {
            src = raw.length - len; // drop leading sign zero
        }
        int n = raw.length - src;
        int dst = off + len - n;
        System.arraycopy(raw, src, out, dst, n);
    }

    public static BigInteger readBig(byte[] buf, int off, int len) {
        return new BigInteger(1, copyOfRange(buf, off, off + len));
    }
}
