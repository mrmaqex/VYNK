package com.vynk.app.networking.tls;

import java.util.Arrays;

/**
 * SHA-256, SHA-384, HMAC and the TLS 1.2 PRF in plain Java.
 * Android 2.2 has no usable HMAC-SHA256/384 guarantee for our needs, so this is self-contained.
 */
public final class Sha2 {
    private Sha2() {
    }

    private static final int[] K256 = {
            0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
            0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
            0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
            0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
            0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
            0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
            0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
            0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2
    };

    private static final long[] K512 = {
            0x428a2f98d728ae22L, 0x7137449123ef65cdL, 0xb5c0fbcfec4d3b2fL, 0xe9b5dba58189dbbcL,
            0x3956c25bf348b538L, 0x59f111f1b605d019L, 0x923f82a4af194f9bL, 0xab1c5ed5da6d8118L,
            0xd807aa98a3030242L, 0x12835b0145706fbeL, 0x243185be4ee4b28cL, 0x550c7dc3d5ffb4e2L,
            0x72be5d74f27b896fL, 0x80deb1fe3b1696b1L, 0x9bdc06a725c71235L, 0xc19bf174cf692694L,
            0xe49b69c19ef14ad2L, 0xefbe4786384f25e3L, 0x0fc19dc68b8cd5b5L, 0x240ca1cc77ac9c65L,
            0x2de92c6f592b0275L, 0x4a7484aa6ea6e483L, 0x5cb0a9dcbd41fbd4L, 0x76f988da831153b5L,
            0x983e5152ee66dfabL, 0xa831c66d2db43210L, 0xb00327c898fb213fL, 0xbf597fc7beef0ee4L,
            0xc6e00bf33da88fc2L, 0xd5a79147930aa725L, 0x06ca6351e003826fL, 0x142929670a0e6e70L,
            0x27b70a8546d22ffcL, 0x2e1b21385c26c926L, 0x4d2c6dfc5ac42aedL, 0x53380d139d95b3dfL,
            0x650a73548baf63deL, 0x766a0abb3c77b2a8L, 0x81c2c92e47edaee6L, 0x92722c851482353bL,
            0xa2bfe8a14cf10364L, 0xa81a664bbc423001L, 0xc24b8b70d0f89791L, 0xc76c51a30654be30L,
            0xd192e819d6ef5218L, 0xd69906245565a910L, 0xf40e35855771202aL, 0x106aa07032bbd1b8L,
            0x19a4c116b8d2d0c8L, 0x1e376c085141ab53L, 0x2748774cdf8eeb99L, 0x34b0bcb5e19b48a8L,
            0x391c0cb3c5c95a63L, 0x4ed8aa4ae3418acbL, 0x5b9cca4f7763e373L, 0x682e6ff3d6b2b8a3L,
            0x748f82ee5defb2fcL, 0x78a5636f43172f60L, 0x84c87814a1f0ab72L, 0x8cc702081a6439ecL,
            0x90befffa23631e28L, 0xa4506cebde82bde9L, 0xbef9a3f7b2c67915L, 0xc67178f2e372532bL,
            0xca273eceea26619cL, 0xd186b8c721c0c207L, 0xeada7dd6cde0eb1eL, 0xf57d4f7fee6ed178L,
            0x06f067aa72176fbaL, 0x0a637dc5a2c898a6L, 0x113f9804bef90daeL, 0x1b710b35131c471bL,
            0x28db77f523047d84L, 0x32caab7b40c72493L, 0x3c9ebe0a15c9bebcL, 0x431d67c49c100d4cL,
            0x4cc5d4becb3e42b6L, 0x597f299cfc657e2aL, 0x5fcb6fab3ad6faecL, 0x6c44198c4a475817L
    };

    public static byte[] sha256(byte[] data) {
        return new SHA256().update(data, 0, data.length).digest();
    }

    public static byte[] sha256(byte[] data, int off, int len) {
        return new SHA256().update(data, off, len).digest();
    }

    public static byte[] sha384(byte[] data) {
        return new SHA384().update(data, 0, data.length).digest();
    }

    public static byte[] sha384(byte[] data, int off, int len) {
        return new SHA384().update(data, off, len).digest();
    }

    /** Incremental SHA-256 (used for the TLS handshake transcript). */
    public static final class SHA256 {
        private final int[] h = {
                0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a,
                0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19
        };
        private final byte[] buf = new byte[64];
        private final int[] w = new int[64];
        private int bufLen;
        private long total;

        public SHA256 update(byte[] data, int off, int len) {
            total += len;
            while (len > 0) {
                int n = Math.min(len, 64 - bufLen);
                System.arraycopy(data, off, buf, bufLen, n);
                bufLen += n;
                off += n;
                len -= n;
                if (bufLen == 64) {
                    compress(buf, 0);
                    bufLen = 0;
                }
            }
            return this;
        }

        /** Returns the hash without changing the running state (it can be called more than once). */
        public byte[] digest() {
            SHA256 c = new SHA256();
            System.arraycopy(h, 0, c.h, 0, 8);
            System.arraycopy(buf, 0, c.buf, 0, 64);
            c.bufLen = bufLen;
            c.total = total;
            return c.finish();
        }

        private byte[] finish() {
            long bits = total * 8L;
            int padLen = (bufLen < 56) ? (56 - bufLen) : (120 - bufLen);
            byte[] pad = new byte[padLen + 8];
            pad[0] = (byte) 0x80;
            for (int i = 0; i < 8; i++) {
                pad[pad.length - 1 - i] = (byte) (bits >>> (8 * i));
            }
            update(pad, 0, pad.length);
            byte[] out = new byte[32];
            for (int i = 0; i < 8; i++) {
                out[4 * i] = (byte) (h[i] >>> 24);
                out[4 * i + 1] = (byte) (h[i] >>> 16);
                out[4 * i + 2] = (byte) (h[i] >>> 8);
                out[4 * i + 3] = (byte) h[i];
            }
            return out;
        }

        private void compress(byte[] b, int off) {
            int[] w = this.w;
            for (int i = 0; i < 16; i++) {
                w[i] = ((b[off + 4 * i] & 0xff) << 24) | ((b[off + 4 * i + 1] & 0xff) << 16)
                        | ((b[off + 4 * i + 2] & 0xff) << 8) | (b[off + 4 * i + 3] & 0xff);
            }
            for (int i = 16; i < 64; i++) {
                int s0 = Integer.rotateRight(w[i - 15], 7) ^ Integer.rotateRight(w[i - 15], 18) ^ (w[i - 15] >>> 3);
                int s1 = Integer.rotateRight(w[i - 2], 17) ^ Integer.rotateRight(w[i - 2], 19) ^ (w[i - 2] >>> 10);
                w[i] = w[i - 16] + s0 + w[i - 7] + s1;
            }
            int a = h[0], bb = h[1], c = h[2], d = h[3], e = h[4], f = h[5], g = h[6], hh = h[7];
            for (int i = 0; i < 64; i++) {
                int s1 = Integer.rotateRight(e, 6) ^ Integer.rotateRight(e, 11) ^ Integer.rotateRight(e, 25);
                int ch = (e & f) ^ (~e & g);
                int t1 = hh + s1 + ch + K256[i] + w[i];
                int s0 = Integer.rotateRight(a, 2) ^ Integer.rotateRight(a, 13) ^ Integer.rotateRight(a, 22);
                int maj = (a & bb) ^ (a & c) ^ (bb & c);
                int t2 = s0 + maj;
                hh = g; g = f; f = e; e = d + t1; d = c; c = bb; bb = a; a = t1 + t2;
            }
            h[0] += a; h[1] += bb; h[2] += c; h[3] += d; h[4] += e; h[5] += f; h[6] += g; h[7] += hh;
        }
    }

    /** Incremental SHA-384 (SHA-512 core, truncated to 48 bytes). */
    public static final class SHA384 {
        private final long[] h = {
                0xcbbb9d5dc1059ed8L, 0x629a292a367cd507L, 0x9159015a3070dd17L, 0x152fecd8f70e5939L,
                0x67332667ffc00b31L, 0x8eb44a8768581511L, 0xdb0c2e0d64f98fa7L, 0x47b5481dbefa4fa4L
        };
        private final byte[] buf = new byte[128];
        private final long[] w = new long[80];
        private int bufLen;
        private long total;

        public SHA384 update(byte[] data, int off, int len) {
            total += len;
            while (len > 0) {
                int n = Math.min(len, 128 - bufLen);
                System.arraycopy(data, off, buf, bufLen, n);
                bufLen += n;
                off += n;
                len -= n;
                if (bufLen == 128) {
                    compress(buf, 0);
                    bufLen = 0;
                }
            }
            return this;
        }

        /** Returns the hash without changing the running state (it can be called more than once). */
        public byte[] digest() {
            SHA384 c = new SHA384();
            System.arraycopy(h, 0, c.h, 0, 8);
            System.arraycopy(buf, 0, c.buf, 0, 128);
            c.bufLen = bufLen;
            c.total = total;
            return c.finish();
        }

        private byte[] finish() {
            long bitsHigh = total >>> 61;
            long bitsLow = total << 3;
            int padLen = (bufLen < 112) ? (112 - bufLen) : (240 - bufLen);
            byte[] pad = new byte[padLen + 16];
            pad[0] = (byte) 0x80;
            for (int i = 0; i < 8; i++) {
                pad[pad.length - 1 - i] = (byte) (bitsLow >>> (8 * i));
                pad[pad.length - 9 - i] = (byte) (bitsHigh >>> (8 * i));
            }
            update(pad, 0, pad.length);
            byte[] out = new byte[48];
            for (int i = 0; i < 6; i++) {
                long v = h[i];
                for (int j = 0; j < 8; j++) {
                    out[8 * i + j] = (byte) (v >>> (56 - 8 * j));
                }
            }
            return out;
        }

        private void compress(byte[] b, int off) {
            long[] w = this.w;
            for (int i = 0; i < 16; i++) {
                long v = 0;
                for (int j = 0; j < 8; j++) {
                    v = (v << 8) | (b[off + 8 * i + j] & 0xffL);
                }
                w[i] = v;
            }
            for (int i = 16; i < 80; i++) {
                long s0 = Long.rotateRight(w[i - 15], 1) ^ Long.rotateRight(w[i - 15], 8) ^ (w[i - 15] >>> 7);
                long s1 = Long.rotateRight(w[i - 2], 19) ^ Long.rotateRight(w[i - 2], 61) ^ (w[i - 2] >>> 6);
                w[i] = w[i - 16] + s0 + w[i - 7] + s1;
            }
            long a = h[0], bb = h[1], c = h[2], d = h[3], e = h[4], f = h[5], g = h[6], hh = h[7];
            for (int i = 0; i < 80; i++) {
                long s1 = Long.rotateRight(e, 14) ^ Long.rotateRight(e, 18) ^ Long.rotateRight(e, 41);
                long ch = (e & f) ^ (~e & g);
                long t1 = hh + s1 + ch + K512[i] + w[i];
                long s0 = Long.rotateRight(a, 28) ^ Long.rotateRight(a, 34) ^ Long.rotateRight(a, 39);
                long maj = (a & bb) ^ (a & c) ^ (bb & c);
                long t2 = s0 + maj;
                hh = g; g = f; f = e; e = d + t1; d = c; c = bb; bb = a; a = t1 + t2;
            }
            h[0] += a; h[1] += bb; h[2] += c; h[3] += d; h[4] += e; h[5] += f; h[6] += g; h[7] += hh;
        }
    }

    public static byte[] hmacSha256(byte[] key, byte[] data) {
        int block = 64;
        byte[] k = key.length > block ? sha256(key) : key;
        byte[] ipad = new byte[block];
        byte[] opad = new byte[block];
        for (int i = 0; i < block; i++) {
            byte kb = i < k.length ? k[i] : 0;
            ipad[i] = (byte) (kb ^ 0x36);
            opad[i] = (byte) (kb ^ 0x5c);
        }
        byte[] inner = new SHA256().update(ipad, 0, block).update(data, 0, data.length).digest();
        return new SHA256().update(opad, 0, block).update(inner, 0, inner.length).digest();
    }

    public static byte[] hmacSha384(byte[] key, byte[] data) {
        int block = 128;
        byte[] k = key.length > block ? sha384(key) : key;
        byte[] ipad = new byte[block];
        byte[] opad = new byte[block];
        for (int i = 0; i < block; i++) {
            byte kb = i < k.length ? k[i] : 0;
            ipad[i] = (byte) (kb ^ 0x36);
            opad[i] = (byte) (kb ^ 0x5c);
        }
        byte[] inner = new SHA384().update(ipad, 0, block).update(data, 0, data.length).digest();
        return new SHA384().update(opad, 0, block).update(inner, 0, inner.length).digest();
    }

    public static byte[] ascii(String s) {
        byte[] out = new byte[s.length()];
        for (int i = 0; i < out.length; i++) out[i] = (byte) s.charAt(i);
        return out;
    }

    /** TLS 1.2 PRF with SHA-256 (P_SHA256). Used for our single cipher suite. */
    public static byte[] prfSha256(byte[] secret, String label, byte[] seed, int length) {
        byte[] labelBytes = ascii(label);
        byte[] labelSeed = new byte[labelBytes.length + seed.length];
        System.arraycopy(labelBytes, 0, labelSeed, 0, labelBytes.length);
        System.arraycopy(seed, 0, labelSeed, labelBytes.length, seed.length);
        byte[] out = new byte[length];
        byte[] a = labelSeed;
        int pos = 0;
        while (pos < length) {
            a = hmacSha256(secret, a);
            byte[] input = new byte[a.length + labelSeed.length];
            System.arraycopy(a, 0, input, 0, a.length);
            System.arraycopy(labelSeed, 0, input, a.length, labelSeed.length);
            byte[] block = hmacSha256(secret, input);
            int n = Math.min(block.length, length - pos);
            System.arraycopy(block, 0, out, pos, n);
            pos += n;
        }
        return out;
    }

    public static boolean constantTimeEquals(byte[] a, byte[] b) {
        if (a == null || b == null || a.length != b.length) return false;
        int diff = 0;
        for (int i = 0; i < a.length; i++) diff |= a[i] ^ b[i];
        return diff == 0;
    }

    static boolean isAllZero(byte[] a) {
        int acc = 0;
        for (int i = 0; i < a.length; i++) acc |= a[i];
        return acc == 0;
    }

    static byte[] concat(byte[] a, byte[] b) {
        byte[] out = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    static byte[] concat(byte[] a, byte[] b, byte[] c) {
        return concat(concat(a, b), c);
    }
}
