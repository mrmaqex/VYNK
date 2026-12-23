package com.vynk.app.networking.tls;

/** Minimal ASN.1 DER reader (definite lengths, single-byte tags) used for X.509 certificates. */
final class Der {
    final byte[] b;
    int pos;
    final int end;

    Der(byte[] b, int off, int len) {
        this.b = b;
        this.pos = off;
        this.end = off + len;
    }

    static final class Tlv {
        int tag;
        Der content;
        int start;
        int end;

        byte[] contentBytes() {
            return content.contentBytes();
        }
    }

    boolean hasMore() {
        return pos < end;
    }

    Tlv next() {
        if (pos + 2 > end) throw new IllegalArgumentException("DER: truncated");
        int start = pos;
        int tag = b[pos++] & 0xff;
        int first = b[pos++] & 0xff;
        int len;
        if (first < 0x80) {
            len = first;
        } else if (first == 0x80) {
            throw new IllegalArgumentException("DER: indefinite length not allowed");
        } else {
            int count = first & 0x7f;
            if (count > 3 || pos + count > end) throw new IllegalArgumentException("DER: length too large");
            len = 0;
            for (int i = 0; i < count; i++) len = (len << 8) | (b[pos++] & 0xff);
        }
        if (len < 0 || pos + len > end) throw new IllegalArgumentException("DER: bad length");
        Tlv t = new Tlv();
        t.tag = tag;
        t.start = start;
        t.content = new Der(b, pos, len);
        pos += len;
        t.end = pos;
        return t;
    }

    byte[] contentBytes() {
        byte[] out = new byte[end - pos];
        System.arraycopy(b, pos, out, 0, out.length);
        return out;
    }

    byte[] encodedBytes(Tlv t) {
        byte[] out = new byte[t.end - t.start];
        System.arraycopy(b, t.start, out, 0, out.length);
        return out;
    }

    byte[] encodedBytes() {
        byte[] out = new byte[end - pos];
        System.arraycopy(b, pos, out, 0, out.length);
        return out;
    }

    /** Decodes an OBJECT IDENTIFIER value (content bytes) to dotted form. */
    static String oid(byte[] content) {
        if (content == null || content.length == 0) throw new IllegalArgumentException("DER: empty OID");
        StringBuilder sb = new StringBuilder();
        int first = content[0] & 0xff;
        if (first < 40) {
            sb.append('0').append('.').append(first);
        } else if (first < 80) {
            sb.append('1').append('.').append(first - 40);
        } else {
            sb.append('2').append('.').append(first - 80);
        }
        long value = 0;
        for (int i = 1; i < content.length; i++) {
            int v = content[i] & 0xff;
            if (value > (Long.MAX_VALUE >> 7)) throw new IllegalArgumentException("DER: OID arc too large");
            value = (value << 7) | (v & 0x7f);
            if ((v & 0x80) == 0) {
                sb.append('.').append(value);
                value = 0;
            }
        }
        return sb.toString();
    }

    static long parseTime(int tag, byte[] content) {
        String s = ascii(content);
        int year, month, day, hour, minute, second;
        if (tag == 0x17) { // UTCTime: YYMMDDHHMMSSZ
            if (s.length() < 13) throw new IllegalArgumentException("DER: bad UTCTime");
            int yy = Integer.parseInt(s.substring(0, 2));
            year = yy >= 50 ? 1900 + yy : 2000 + yy;
            month = Integer.parseInt(s.substring(2, 4));
            day = Integer.parseInt(s.substring(4, 6));
            hour = Integer.parseInt(s.substring(6, 8));
            minute = Integer.parseInt(s.substring(8, 10));
            second = Integer.parseInt(s.substring(10, 12));
        } else if (tag == 0x18) { // GeneralizedTime: YYYYMMDDHHMMSSZ
            if (s.length() < 15) throw new IllegalArgumentException("DER: bad GeneralizedTime");
            year = Integer.parseInt(s.substring(0, 4));
            month = Integer.parseInt(s.substring(4, 6));
            day = Integer.parseInt(s.substring(6, 8));
            hour = Integer.parseInt(s.substring(8, 10));
            minute = Integer.parseInt(s.substring(10, 12));
            second = Integer.parseInt(s.substring(12, 14));
        } else {
            throw new IllegalArgumentException("DER: not a time");
        }
        // Only UTC ("Z") is expected; reject offsets instead of misreading them.
        if (!s.endsWith("Z")) throw new IllegalArgumentException("DER: time is not UTC");
        long days = daysFromCivil(year, month, day);
        return days * 86400000L + hour * 3600000L + minute * 60000L + second * 1000L;
    }

    /** Days since 1970-01-01 for a proleptic Gregorian date (Howard Hinnant's algorithm). */
    private static long daysFromCivil(int y, int m, int d) {
        long yy = y - (m <= 2 ? 1 : 0);
        long era = (yy >= 0 ? yy : yy - 399) / 400;
        long yoe = yy - era * 400;
        long doy = (153 * (m + (m > 2 ? -3 : 9)) + 2) / 5 + d - 1;
        long doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
        return era * 146097 + doe - 719468;
    }

    static String ascii(byte[] b) {
        char[] c = new char[b.length];
        for (int i = 0; i < b.length; i++) c[i] = (char) (b[i] & 0xff);
        return new String(c);
    }
}
