package com.vynk.app.calling;

/** G.711 mu-law (PCMU) encoder and decoder for 8 kHz mono voice. */
public final class PcmuCodec {
    private static final int BIAS = 0x84;
    private static final int CLIP = 32635;

    private PcmuCodec() {
    }

    public static byte encode(short pcm) {
        int sample = pcm;
        int sign = 0;
        if (sample < 0) {
            sign = 0x80;
            sample = -sample;
        }
        if (sample > CLIP) sample = CLIP;
        sample += BIAS;
        int exponent = 7;
        for (int expMask = 0x4000; (sample & expMask) == 0 && exponent > 0; exponent--, expMask >>= 1) {
            // find highest set bit
        }
        int mantissa = (sample >> (exponent + 3)) & 0x0F;
        return (byte) (~(sign | (exponent << 4) | mantissa));
    }

    public static short decode(byte ulaw) {
        int u = (~ulaw) & 0xFF;
        int sign = u & 0x80;
        int exponent = (u >> 4) & 0x07;
        int mantissa = u & 0x0F;
        int sample = ((mantissa << 3) + BIAS) << exponent;
        sample -= BIAS;
        if (sign != 0) sample = -sample;
        if (sample > 32767) sample = 32767;
        if (sample < -32768) sample = -32768;
        return (short) sample;
    }

    /** Encodes 320 bytes of 16-bit little-endian PCM into 160 bytes of PCMU. */
    public static void encodeFrame(byte[] pcm, byte[] out, int outOffset) {
        for (int i = 0, o = 0; i + 1 < pcm.length && o < 160; i += 2, o++) {
            short s = (short) ((pcm[i] & 0xFF) | (pcm[i + 1] << 8));
            out[outOffset + o] = encode(s);
        }
    }

    /** Decodes PCMU bytes into 16-bit little-endian PCM. */
    public static int decodeFrame(byte[] ulaw, int offset, int length, byte[] pcmOut) {
        int n = Math.min(length, pcmOut.length / 2);
        for (int i = 0; i < n; i++) {
            short s = decode(ulaw[offset + i]);
            pcmOut[i * 2] = (byte) (s & 0xFF);
            pcmOut[i * 2 + 1] = (byte) ((s >> 8) & 0xFF);
        }
        return n * 2;
    }
}
