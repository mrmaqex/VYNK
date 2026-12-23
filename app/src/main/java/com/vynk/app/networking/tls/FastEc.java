package com.vynk.app.networking.tls;

import java.math.BigInteger;

/**
 * Fast elliptic curve arithmetic for the two NIST curves used by the in-app TLS client.
 *
 * Dalvik's BigInteger on Android 2.2 - 2.3 is very slow: one point multiplication takes
 * seconds, and a TLS handshake needs several of them, so every HTTPS request took minutes.
 * This class does the same math with fixed size 32-bit limbs and Montgomery field
 * multiplication, which is fast enough for old phones.
 *
 * All field elements are kept in Montgomery form (x * R mod p, R = 2^(32*limbs)).
 * Both curves have a = -3.
 */
final class FastEc {
    private FastEc() {
    }

    private static final int W = 4; // wNAF window

    // ------------------------------------------------------------------
    // Field arithmetic modulo p
    // ------------------------------------------------------------------

    static final class Field {
        final int n;
        final int[] mod;      // p
        final int[] r2;       // R^2 mod p
        final int[] one;      // R mod p (Montgomery form of 1)
        final int[] zero;
        final long n0;        // -p^-1 mod 2^32
        final BigInteger prime;
        final BigInteger exp; // p - 2

        Field(BigInteger p, int limbs) {
            prime = p;
            n = limbs;
            mod = toLimbs(p, limbs);
            BigInteger r = BigInteger.ONE.shiftLeft(32 * limbs);
            r2 = toLimbs(r.multiply(r).mod(p), limbs);
            one = toLimbs(r.mod(p), limbs);
            zero = new int[limbs];
            long inv = p.modInverse(BigInteger.ONE.shiftLeft(32)).longValue() & 0xFFFFFFFFL;
            n0 = (0x100000000L - inv) & 0xFFFFFFFFL;
            exp = p.subtract(BigInteger.valueOf(2));
        }

        static int[] toLimbs(BigInteger v, int limbs) {
            int[] out = new int[limbs];
            BigInteger x = v;
            for (int i = 0; i < limbs; i++) {
                out[i] = x.intValue();
                x = x.shiftRight(32);
            }
            return out;
        }

        private BigInteger rawToBig(int[] a) {
            BigInteger v = BigInteger.ZERO;
            for (int i = n - 1; i >= 0; i--) {
                v = v.shiftLeft(32).add(BigInteger.valueOf(a[i] & 0xFFFFFFFFL));
            }
            return v;
        }

        /** Converts a Montgomery form element back to a normal BigInteger. */
        BigInteger toBig(int[] a) {
            return rawToBig(montMul(a, unit()));
        }

        int[] fromBig(BigInteger v) {
            return montMul(toLimbs(v.mod(prime), n), r2);
        }

        int[] fromBytes(byte[] b, int off, int len) {
            return fromBig(new BigInteger(1, Ec.copyOfRange(b, off, off + len)));
        }

        void toBytes(int[] a, byte[] out, int off) {
            byte[] raw = toBig(a).toByteArray();
            int src = 0;
            if (raw.length > n * 4) src = raw.length - n * 4;
            int copy = Math.min(raw.length - src, n * 4);
            java.util.Arrays.fill(out, off, off + n * 4, (byte) 0);
            System.arraycopy(raw, src, out, off + n * 4 - copy, copy);
        }

        private int[] unit() {
            int[] u = new int[n];
            u[0] = 1;
            return u;
        }

        boolean isZero(int[] a) {
            for (int i = 0; i < n; i++) {
                if (a[i] != 0) return false;
            }
            return true;
        }

        boolean eq(int[] a, int[] b) {
            for (int i = 0; i < n; i++) {
                if (a[i] != b[i]) return false;
            }
            return true;
        }

        int cmp(int[] a, int[] b) {
            for (int i = n - 1; i >= 0; i--) {
                long x = a[i] & 0xFFFFFFFFL;
                long y = b[i] & 0xFFFFFFFFL;
                if (x != y) return x < y ? -1 : 1;
            }
            return 0;
        }

        int[] add(int[] a, int[] b) {
            int[] r = new int[n];
            long carry = 0;
            for (int i = 0; i < n; i++) {
                long s = (a[i] & 0xFFFFFFFFL) + (b[i] & 0xFFFFFFFFL) + carry;
                r[i] = (int) s;
                carry = s >>> 32;
            }
            if (carry != 0 || cmp(r, mod) >= 0) subInPlace(r, mod);
            return r;
        }

        int[] sub(int[] a, int[] b) {
            int[] r = new int[n];
            long borrow = 0;
            for (int i = 0; i < n; i++) {
                long d = (a[i] & 0xFFFFFFFFL) - (b[i] & 0xFFFFFFFFL) - borrow;
                r[i] = (int) d;
                borrow = d < 0 ? 1 : 0;
            }
            if (borrow != 0) addInPlace(r, mod);
            return r;
        }

        int[] neg(int[] a) {
            if (isZero(a)) return new int[n];
            return sub(zero, a);
        }

        private void subInPlace(int[] a, int[] b) {
            long borrow = 0;
            for (int i = 0; i < n; i++) {
                long d = (a[i] & 0xFFFFFFFFL) - (b[i] & 0xFFFFFFFFL) - borrow;
                a[i] = (int) d;
                borrow = d < 0 ? 1 : 0;
            }
        }

        private void addInPlace(int[] a, int[] b) {
            long carry = 0;
            for (int i = 0; i < n; i++) {
                long s = (a[i] & 0xFFFFFFFFL) + (b[i] & 0xFFFFFFFFL) + carry;
                a[i] = (int) s;
                carry = s >>> 32;
            }
        }

        /** Montgomery multiplication: a * b * R^-1 mod p, for a, b in [0, p). */
        int[] montMul(int[] a, int[] b) {
            int nn = n;
            long[] t = new long[nn + 2];
            int[] m = mod;
            long n0v = n0;
            for (int i = 0; i < nn; i++) {
                long ai = a[i] & 0xFFFFFFFFL;
                long c = 0;
                for (int j = 0; j < nn; j++) {
                    long uv = t[j] + ai * (b[j] & 0xFFFFFFFFL) + c;
                    t[j] = uv & 0xFFFFFFFFL;
                    c = uv >>> 32;
                }
                long uv = t[nn] + c;
                t[nn] = uv & 0xFFFFFFFFL;
                t[nn + 1] = uv >>> 32;

                long u = (t[0] * n0v) & 0xFFFFFFFFL;
                uv = t[0] + u * (m[0] & 0xFFFFFFFFL);
                c = uv >>> 32;
                for (int j = 1; j < nn; j++) {
                    uv = t[j] + u * (m[j] & 0xFFFFFFFFL) + c;
                    t[j - 1] = uv & 0xFFFFFFFFL;
                    c = uv >>> 32;
                }
                uv = t[nn] + c;
                t[nn - 1] = uv & 0xFFFFFFFFL;
                t[nn] = t[nn + 1] + (uv >>> 32);
                t[nn + 1] = 0;
            }
            int[] r = new int[nn];
            for (int i = 0; i < nn; i++) r[i] = (int) t[i];
            if (t[nn] != 0 || cmp(r, m) >= 0) {
                long borrow = 0;
                for (int i = 0; i < nn; i++) {
                    long d = (r[i] & 0xFFFFFFFFL) - (m[i] & 0xFFFFFFFFL) - borrow;
                    r[i] = (int) d;
                    borrow = d < 0 ? 1 : 0;
                }
            }
            return r;
        }

        int[] sqr(int[] a) {
            return montMul(a, a);
        }

        /** Multiplicative inverse in Montgomery form, by Fermat: a^(p-2). */
        int[] inv(int[] a) {
            int[] result = one.clone();
            int bits = exp.bitLength();
            for (int i = bits - 1; i >= 0; i--) {
                result = montMul(result, result);
                if (exp.testBit(i)) result = montMul(result, a);
            }
            return result;
        }
    }

    // ------------------------------------------------------------------
    // Curve and points
    // ------------------------------------------------------------------

    static final class Curve {
        final Field f;
        final BigInteger order;
        final int[] b;     // Montgomery form
        final int[] gx;
        final int[] gy;
        final int limbBytes;
        final int fieldBytes;
        volatile J[] gTable;

        Curve(Ec.Curve c, int limbs) {
            f = new Field(c.p, limbs);
            order = c.n;
            b = f.fromBig(c.b);
            gx = f.fromBig(c.gx);
            gy = f.fromBig(c.gy);
            limbBytes = limbs * 4;
            fieldBytes = c.fieldBytes;
        }

        boolean isOnCurve(int[] x, int[] y) {
            if (f.cmp(x, f.mod) >= 0 || f.cmp(y, f.mod) >= 0) return false;
            int[] lhs = f.sqr(y);
            int[] x3 = f.montMul(f.sqr(x), x);
            int[] threeX = f.add(f.add(x, x), x);
            int[] rhs = f.add(f.sub(x3, threeX), b);
            return f.eq(lhs, rhs);
        }
    }

    static final class J {
        final int[] x, y, z;

        J(int[] x, int[] y, int[] z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    private static J infinity(Curve c) {
        return new J(c.f.zero, c.f.one, c.f.zero);
    }

    private static boolean isInf(J p) {
        return p == null || isZeroArr(p.z);
    }

    private static boolean isZeroArr(int[] a) {
        for (int i = 0; i < a.length; i++) if (a[i] != 0) return false;
        return true;
    }

    private static J dbl(Curve c, J p) {
        if (isInf(p)) return p;
        Field f = c.f;
        int[] delta = f.sqr(p.z);
        int[] gamma = f.sqr(p.y);
        int[] beta = f.montMul(p.x, gamma);
        int[] alpha = f.montMul(f.sub(p.x, delta), f.add(p.x, delta));
        alpha = f.add(f.add(alpha, alpha), alpha);
        int[] beta2 = f.add(beta, beta);
        int[] beta4 = f.add(beta2, beta2);
        int[] beta8 = f.add(beta4, beta4);
        int[] x3 = f.sub(f.sqr(alpha), beta8);
        int[] gamma2 = f.sqr(gamma);
        int[] gamma2x8 = f.add(f.add(f.add(gamma2, gamma2), f.add(gamma2, gamma2)), f.add(f.add(gamma2, gamma2), f.add(gamma2, gamma2)));
        int[] z3 = f.sub(f.sub(f.sqr(f.add(p.y, p.z)), gamma), delta);
        int[] y3 = f.sub(f.montMul(alpha, f.sub(beta4, x3)), gamma2x8);
        return new J(x3, y3, z3);
    }

    private static J add(Curve c, J p1, J p2) {
        if (isInf(p1)) return p2;
        if (isInf(p2)) return p1;
        Field f = c.f;
        int[] z1z1 = f.sqr(p1.z);
        int[] z2z2 = f.sqr(p2.z);
        int[] u1 = f.montMul(p1.x, z2z2);
        int[] u2 = f.montMul(p2.x, z1z1);
        int[] s1 = f.montMul(f.montMul(p1.y, p2.z), z2z2);
        int[] s2 = f.montMul(f.montMul(p2.y, p1.z), z1z1);
        if (f.eq(u1, u2)) {
            if (f.eq(s1, s2)) return dbl(c, p1);
            return infinity(c);
        }
        int[] h = f.sub(u2, u1);
        int[] r = f.sub(s2, s1);
        int[] h2 = f.sqr(h);
        int[] h3 = f.montMul(h2, h);
        int[] u1h2 = f.montMul(u1, h2);
        int[] x3 = f.sub(f.sub(f.sqr(r), h3), f.add(u1h2, u1h2));
        int[] y3 = f.sub(f.montMul(r, f.sub(u1h2, x3)), f.montMul(s1, h3));
        int[] z3 = f.montMul(f.montMul(h, p1.z), p2.z);
        return new J(x3, y3, z3);
    }

    private static J negate(Curve c, J p) {
        return new J(p.x, c.f.neg(p.y), p.z);
    }

    private static J toAffine(Curve c, J p) {
        if (isInf(p)) return null;
        Field f = c.f;
        int[] zi = f.inv(p.z);
        int[] zi2 = f.sqr(zi);
        int[] x = f.montMul(p.x, zi2);
        int[] y = f.montMul(f.montMul(p.y, zi2), zi);
        return new J(x, y, f.one);
    }

    private static J[] oddTable(Curve c, J p) {
        J[] table = new J[1 << (W - 2)]; // 1P, 3P, ..., (2^W - 1)P
        J p2 = dbl(c, p);
        table[0] = p;
        for (int i = 1; i < table.length; i++) {
            table[i] = add(c, table[i - 1], p2);
        }
        return table;
    }

    private static J[] generatorTable(Curve c) {
        J[] t = c.gTable;
        if (t == null) {
            t = oddTable(c, new J(c.gx, c.gy, c.f.one));
            c.gTable = t;
        }
        return t;
    }

    /** Non-adjacent form with window W. Returns digits least significant first. */
    private static int[] wnaf(BigInteger k) {
        int[] tmp = new int[k.bitLength() + 2];
        int len = 0;
        BigInteger kk = k;
        BigInteger twoW = BigInteger.ONE.shiftLeft(W);
        BigInteger mask = twoW.subtract(BigInteger.ONE);
        int half = 1 << (W - 1);
        int full = 1 << W;
        while (kk.signum() > 0) {
            int d = 0;
            if (kk.testBit(0)) {
                int m = kk.and(mask).intValue();
                if (m >= half) m -= full;
                d = m;
                kk = d > 0 ? kk.subtract(BigInteger.valueOf(d)) : kk.add(BigInteger.valueOf(-d));
            }
            tmp[len++] = d;
            kk = kk.shiftRight(1);
        }
        int[] out = new int[len];
        System.arraycopy(tmp, 0, out, 0, len);
        return out;
    }

    private static J addDigit(Curve c, J acc, J[] table, int digit) {
        J t = table[(digit > 0 ? digit : -digit) >> 1];
        if (digit < 0) t = negate(c, t);
        return add(c, acc, t);
    }

    // ------------------------------------------------------------------
    // Public operations (inputs and outputs as normal, non-Montgomery values)
    // ------------------------------------------------------------------

    /** k * (px, py). Returns null for the point at infinity. */
    static Ec.Point multiply(Ec.Curve ecCurve, BigInteger k, Ec.Point p) {
        Curve c = curveFor(ecCurve);
        if (p == null) return null;
        BigInteger kk = k.mod(c.order);
        if (kk.signum() == 0) return null;
        Field f = c.f;
        int[] px = f.fromBig(p.x);
        int[] py = f.fromBig(p.y);
        if (!c.isOnCurve(px, py)) throw new IllegalArgumentException("TLS: EC point is not on the curve");
        int[] digits = wnaf(kk);
        J[] table = oddTable(c, new J(px, py, f.one));
        J acc = null;
        for (int i = digits.length - 1; i >= 0; i--) {
            if (acc != null) acc = dbl(c, acc);
            int d = digits[i];
            if (d != 0) acc = addDigit(c, acc, table, d);
        }
        J a = toAffine(c, acc);
        if (a == null) return null;
        return new Ec.Point(f.toBig(a.x), f.toBig(a.y));
    }

    /** ECDSA verification with the fast arithmetic. */
    static boolean verifyEcdsa(Ec.Curve ecCurve, Ec.Point pub, BigInteger r, BigInteger s, BigInteger e) {
        if (pub == null || r == null || s == null) return false;
        Curve c = curveFor(ecCurve);
        if (r.signum() <= 0 || r.compareTo(c.order) >= 0) return false;
        if (s.signum() <= 0 || s.compareTo(c.order) >= 0) return false;
        Field f = c.f;
        int[] qx = f.fromBig(pub.x);
        int[] qy = f.fromBig(pub.y);
        if (!c.isOnCurve(qx, qy)) return false;

        BigInteger w = s.modInverse(c.order);
        BigInteger u1 = e.multiply(w).mod(c.order);
        BigInteger u2 = r.multiply(w).mod(c.order);
        int[] d1 = wnaf(u1);
        int[] d2 = wnaf(u2);
        J[] tg = generatorTable(c);
        J[] tq = oddTable(c, new J(qx, qy, f.one));
        int len = Math.max(d1.length, d2.length);
        J acc = null;
        for (int i = len - 1; i >= 0; i--) {
            if (acc != null) acc = dbl(c, acc);
            if (i < d1.length && d1[i] != 0) acc = addDigit(c, acc, tg, d1[i]);
            if (i < d2.length && d2[i] != 0) acc = addDigit(c, acc, tq, d2[i]);
        }
        J a = toAffine(c, acc);
        if (a == null) return false;
        return f.toBig(a.x).mod(c.order).equals(r);
    }

    private static final Curve P256 = new Curve(Ec.P256, 8);
    private static final Curve P384 = new Curve(Ec.P384, 12);

    static Curve curveFor(Ec.Curve ecCurve) {
        if (ecCurve == Ec.P256) return P256;
        if (ecCurve == Ec.P384) return P384;
        throw new IllegalArgumentException("TLS: unsupported EC curve");
    }
}
