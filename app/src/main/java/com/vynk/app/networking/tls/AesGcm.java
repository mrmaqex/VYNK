package com.vynk.app.networking.tls;

import java.io.IOException;

/**
 * AES-128 with GCM authenticated encryption in plain Java.
 * The JCE AES/GCM provider is missing on Android 2.2 - 4.4, so the app carries its own.
 */
public final class AesGcm {
    private final int[] rk = new int[44];

    private static final int[] SBOX = {
            0x63, 0x7c, 0x77, 0x7b, 0xf2, 0x6b, 0x6f, 0xc5, 0x30, 0x01, 0x67, 0x2b, 0xfe, 0xd7, 0xab, 0x76,
            0xca, 0x82, 0xc9, 0x7d, 0xfa, 0x59, 0x47, 0xf0, 0xad, 0xd4, 0xa2, 0xaf, 0x9c, 0xa4, 0x72, 0xc0,
            0xb7, 0xfd, 0x93, 0x26, 0x36, 0x3f, 0xf7, 0xcc, 0x34, 0xa5, 0xe5, 0xf1, 0x71, 0xd8, 0x31, 0x15,
            0x04, 0xc7, 0x23, 0xc3, 0x18, 0x96, 0x05, 0x9a, 0x07, 0x12, 0x80, 0xe2, 0xeb, 0x27, 0xb2, 0x75,
            0x09, 0x83, 0x2c, 0x1a, 0x1b, 0x6e, 0x5a, 0xa0, 0x52, 0x3b, 0xd6, 0xb3, 0x29, 0xe3, 0x2f, 0x84,
            0x53, 0xd1, 0x00, 0xed, 0x20, 0xfc, 0xb1, 0x5b, 0x6a, 0xcb, 0xbe, 0x39, 0x4a, 0x4c, 0x58, 0xcf,
            0xd0, 0xef, 0xaa, 0xfb, 0x43, 0x4d, 0x33, 0x85, 0x45, 0xf9, 0x02, 0x7f, 0x50, 0x3c, 0x9f, 0xa8,
            0x51, 0xa3, 0x40, 0x8f, 0x92, 0x9d, 0x38, 0xf5, 0xbc, 0xb6, 0xda, 0x21, 0x10, 0xff, 0xf3, 0xd2,
            0xcd, 0x0c, 0x13, 0xec, 0x5f, 0x97, 0x44, 0x17, 0xc4, 0xa7, 0x7e, 0x3d, 0x64, 0x5d, 0x19, 0x73,
            0x60, 0x81, 0x4f, 0xdc, 0x22, 0x2a, 0x90, 0x88, 0x46, 0xee, 0xb8, 0x14, 0xde, 0x5e, 0x0b, 0xdb,
            0xe0, 0x32, 0x3a, 0x0a, 0x49, 0x06, 0x24, 0x5c, 0xc2, 0xd3, 0xac, 0x62, 0x91, 0x95, 0xe4, 0x79,
            0xe7, 0xc8, 0x37, 0x6d, 0x8d, 0xd5, 0x4e, 0xa9, 0x6c, 0x56, 0xf4, 0xea, 0x65, 0x7a, 0xae, 0x08,
            0xba, 0x78, 0x25, 0x2e, 0x1c, 0xa6, 0xb4, 0xc6, 0xe8, 0xdd, 0x74, 0x1f, 0x4b, 0xbd, 0x8b, 0x8a,
            0x70, 0x3e, 0xb5, 0x66, 0x48, 0x03, 0xf6, 0x0e, 0x61, 0x35, 0x57, 0xb9, 0x86, 0xc1, 0x1d, 0x9e,
            0xe1, 0xf8, 0x98, 0x11, 0x69, 0xd9, 0x8e, 0x94, 0x9b, 0x1e, 0x87, 0xe9, 0xce, 0x55, 0x28, 0xdf,
            0x8c, 0xa1, 0x89, 0x0d, 0xbf, 0xe6, 0x42, 0x68, 0x41, 0x99, 0x2d, 0x0f, 0xb0, 0x54, 0xbb, 0x16
    };

    private static final int[] RCON = {0x01, 0x02, 0x04, 0x08, 0x10, 0x20, 0x40, 0x80, 0x1b, 0x36};

    private static final byte[] ZERO = new byte[16];

    public AesGcm(byte[] key) {
        if (key == null || key.length != 16) throw new IllegalArgumentException("AES-128 key must be 16 bytes");
        expandKey(key);
    }

    private void expandKey(byte[] key) {
        for (int i = 0; i < 4; i++) {
            rk[i] = ((key[4 * i] & 0xff) << 24) | ((key[4 * i + 1] & 0xff) << 16)
                    | ((key[4 * i + 2] & 0xff) << 8) | (key[4 * i + 3] & 0xff);
        }
        for (int i = 4; i < 44; i++) {
            int t = rk[i - 1];
            if (i % 4 == 0) {
                t = ((t << 8) | (t >>> 24));
                t = (SBOX[(t >>> 24) & 0xff] << 24) | (SBOX[(t >>> 16) & 0xff] << 16)
                        | (SBOX[(t >>> 8) & 0xff] << 8) | SBOX[t & 0xff];
                t ^= RCON[i / 4 - 1] << 24;
            }
            rk[i] = rk[i - 4] ^ t;
        }
    }

    public void encryptBlock(byte[] in, int inOff, byte[] out, int outOff) {
        byte[] s = new byte[16];
        System.arraycopy(in, inOff, s, 0, 16);
        addRoundKey(s, 0);
        for (int round = 1; round <= 10; round++) {
            for (int i = 0; i < 16; i++) s[i] = (byte) SBOX[s[i] & 0xff];
            shiftRows(s);
            if (round != 10) mixColumns(s);
            addRoundKey(s, round);
        }
        System.arraycopy(s, 0, out, outOff, 16);
    }

    private void addRoundKey(byte[] s, int round) {
        for (int c = 0; c < 4; c++) {
            int k = rk[round * 4 + c];
            s[4 * c] ^= (byte) (k >>> 24);
            s[4 * c + 1] ^= (byte) (k >>> 16);
            s[4 * c + 2] ^= (byte) (k >>> 8);
            s[4 * c + 3] ^= (byte) k;
        }
    }

    private static void shiftRows(byte[] s) {
        byte[] t = new byte[16];
        System.arraycopy(s, 0, t, 0, 16);
        for (int r = 1; r < 4; r++) {
            for (int c = 0; c < 4; c++) {
                s[r + 4 * c] = t[r + 4 * ((c + r) & 3)];
            }
        }
    }

    private static byte xtime(byte x) {
        return (byte) ((x << 1) ^ (((x & 0x80) != 0) ? 0x1b : 0));
    }

    private static void mixColumns(byte[] s) {
        for (int c = 0; c < 4; c++) {
            int i = 4 * c;
            byte a0 = s[i], a1 = s[i + 1], a2 = s[i + 2], a3 = s[i + 3];
            byte t = (byte) (a0 ^ a1 ^ a2 ^ a3);
            s[i] = (byte) (a0 ^ t ^ xtime((byte) (a0 ^ a1)));
            s[i + 1] = (byte) (a1 ^ t ^ xtime((byte) (a1 ^ a2)));
            s[i + 2] = (byte) (a2 ^ t ^ xtime((byte) (a2 ^ a3)));
            s[i + 3] = (byte) (a3 ^ t ^ xtime((byte) (a3 ^ a0)));
        }
    }

    // ------------------------------------------------------------------
    // GCM (nonce is always 12 bytes here, tag is 16 bytes)
    // ------------------------------------------------------------------

    /** Returns ciphertext followed by the 16-byte tag. */
    public static byte[] seal(AesGcm aes, byte[] nonce, byte[] aad, byte[] plain, int off, int len) {
        byte[] h = new byte[16];
        aes.encryptBlock(ZERO, 0, h, 0);
        byte[] j0 = new byte[16];
        System.arraycopy(nonce, 0, j0, 0, 12);
        j0[15] = 0x01;

        byte[] ct = new byte[len];
        byte[] counter = new byte[16];
        System.arraycopy(j0, 0, counter, 0, 16);
        int pos = 0;
        while (pos < len) {
            inc32(counter);
            byte[] ks = new byte[16];
            aes.encryptBlock(counter, 0, ks, 0);
            int n = Math.min(16, len - pos);
            for (int i = 0; i < n; i++) ct[pos + i] = (byte) (plain[off + pos + i] ^ ks[i]);
            pos += n;
        }
        byte[] s = ghash(h, aad, ct, 0, len);
        byte[] eJ0 = new byte[16];
        aes.encryptBlock(j0, 0, eJ0, 0);
        byte[] out = new byte[len + 16];
        System.arraycopy(ct, 0, out, 0, len);
        for (int i = 0; i < 16; i++) out[len + i] = (byte) (eJ0[i] ^ s[i]);
        return out;
    }

    /** ctAndTag is ciphertext followed by the 16-byte tag. Throws IOException if authentication fails. */
    public static byte[] open(AesGcm aes, byte[] nonce, byte[] aad, byte[] ctAndTag, int off, int len)
            throws IOException {
        if (len < 16) throw new IOException("TLS: encrypted record is too short");
        int ctLen = len - 16;
        byte[] h = new byte[16];
        aes.encryptBlock(ZERO, 0, h, 0);
        byte[] j0 = new byte[16];
        System.arraycopy(nonce, 0, j0, 0, 12);
        j0[15] = 0x01;

        byte[] s = ghash(h, aad, ctAndTag, off, ctLen);
        byte[] eJ0 = new byte[16];
        aes.encryptBlock(j0, 0, eJ0, 0);
        byte[] expected = new byte[16];
        for (int i = 0; i < 16; i++) expected[i] = (byte) (eJ0[i] ^ s[i]);
        byte[] tag = new byte[16];
        System.arraycopy(ctAndTag, off + ctLen, tag, 0, 16);
        if (!Sha2.constantTimeEquals(expected, tag)) {
            throw new IOException("TLS: bad record authentication (GCM tag mismatch)");
        }
        byte[] pt = new byte[ctLen];
        byte[] counter = new byte[16];
        System.arraycopy(j0, 0, counter, 0, 16);
        int pos = 0;
        while (pos < ctLen) {
            inc32(counter);
            byte[] ks = new byte[16];
            aes.encryptBlock(counter, 0, ks, 0);
            int n = Math.min(16, ctLen - pos);
            for (int i = 0; i < n; i++) pt[pos + i] = (byte) (ctAndTag[off + pos + i] ^ ks[i]);
            pos += n;
        }
        return pt;
    }

    private static void inc32(byte[] c) {
        for (int i = 15; i >= 12; i--) {
            c[i] = (byte) (c[i] + 1);
            if (c[i] != 0) break;
        }
    }

    private static byte[] ghash(byte[] h, byte[] aad, byte[] ct, int ctOff, int ctLen) {
        long hHi = readLong(h, 0);
        long hLo = readLong(h, 8);
        long yHi = 0, yLo = 0;
        byte[] block = new byte[16];
        int aadLen = aad == null ? 0 : aad.length;
        for (int off = 0; off < aadLen; off += 16) {
            int n = Math.min(16, aadLen - off);
            for (int i = 0; i < 16; i++) block[i] = i < n ? aad[off + i] : 0;
            yHi ^= readLong(block, 0);
            yLo ^= readLong(block, 8);
            long[] r = mul(hHi, hLo, yHi, yLo);
            yHi = r[0];
            yLo = r[1];
        }
        for (int off = 0; off < ctLen; off += 16) {
            int n = Math.min(16, ctLen - off);
            for (int i = 0; i < 16; i++) block[i] = i < n ? ct[ctOff + off + i] : 0;
            yHi ^= readLong(block, 0);
            yLo ^= readLong(block, 8);
            long[] r = mul(hHi, hLo, yHi, yLo);
            yHi = r[0];
            yLo = r[1];
        }
        long aadBits = (long) aadLen * 8L;
        long ctBits = (long) ctLen * 8L;
        writeLong(block, 0, aadBits);
        writeLong(block, 8, ctBits);
        yHi ^= readLong(block, 0);
        yLo ^= readLong(block, 8);
        long[] r = mul(hHi, hLo, yHi, yLo);
        byte[] out = new byte[16];
        writeLong(out, 0, r[0]);
        writeLong(out, 8, r[1]);
        return out;
    }

    /** Multiplication in GF(2^128) with the GCM bit order (reflected, R = 11100001 || 0^120). */
    private static long[] mul(long xHi, long xLo, long yHi, long yLo) {
        long zHi = 0, zLo = 0;
        long vHi = yHi, vLo = yLo;
        for (int i = 0; i < 128; i++) {
            int bit;
            if (i < 64) bit = (int) ((xHi >>> (63 - i)) & 1L);
            else bit = (int) ((xLo >>> (127 - i)) & 1L);
            if (bit != 0) {
                zHi ^= vHi;
                zLo ^= vLo;
            }
            boolean lsb = (vLo & 1L) != 0;
            vLo = (vLo >>> 1) | (vHi << 63);
            vHi = vHi >>> 1;
            if (lsb) vHi ^= 0xe100000000000000L;
        }
        return new long[]{zHi, zLo};
    }

    private static long readLong(byte[] b, int off) {
        long v = 0;
        for (int i = 0; i < 8; i++) v = (v << 8) | (b[off + i] & 0xffL);
        return v;
    }

    private static void writeLong(byte[] b, int off, long v) {
        for (int i = 0; i < 8; i++) b[off + i] = (byte) (v >>> (56 - 8 * i));
    }
}
