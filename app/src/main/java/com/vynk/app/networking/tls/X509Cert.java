package com.vynk.app.networking.tls;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The parts of an X.509 certificate that the TLS client needs, parsed from DER. */
final class X509Cert {
    byte[] raw;
    byte[] tbs;
    byte[] issuer;
    byte[] subject;
    long notBefore;
    long notAfter;
    String sigAlgOid;
    byte[] signature;
    Ec.Curve curve;
    byte[] point;
    boolean isCa;
    int pathLen = -1;
    boolean hasEku;
    boolean ekuServerAuth;
    final List<String> dnsNames = new ArrayList<String>();
    String commonName;

    static X509Cert parse(byte[] der) {
        X509Cert c = new X509Cert();
        c.raw = der;
        Der outer = new Der(der, 0, der.length);
        Der.Tlv certT = outer.next();
        if (certT.tag != 0x30 || outer.hasMore()) throw new IllegalArgumentException("X509: bad certificate");
        Der cd = certT.content;
        Der.Tlv tbsT = cd.next();
        if (tbsT.tag != 0x30) throw new IllegalArgumentException("X509: bad tbsCertificate");
        c.tbs = slice(der, tbsT.start, tbsT.end);
        Der.Tlv algT = cd.next();
        if (algT.tag != 0x30) throw new IllegalArgumentException("X509: bad signatureAlgorithm");
        c.sigAlgOid = Der.oid(algT.content.next().contentBytes());
        Der.Tlv sigT = cd.next();
        if (sigT.tag != 0x03) throw new IllegalArgumentException("X509: bad signatureValue");
        c.signature = bitString(sigT);

        Der t = tbsT.content;
        Der.Tlv x = t.next();
        if (x.tag == 0xa0) x = t.next(); // version [0] EXPLICIT
        if (x.tag != 0x02) throw new IllegalArgumentException("X509: missing serial number");
        Der.Tlv innerAlg = t.next(); // signature AlgorithmIdentifier inside tbs
        if (innerAlg.tag != 0x30) throw new IllegalArgumentException("X509: bad inner AlgorithmIdentifier");
        Der.Tlv issuerT = t.next();
        c.issuer = slice(der, issuerT.start, issuerT.end);
        Der.Tlv validityT = t.next();
        Der vd = validityT.content;
        Der.Tlv nb = vd.next();
        Der.Tlv na = vd.next();
        c.notBefore = Der.parseTime(nb.tag, nb.content.contentBytes());
        c.notAfter = Der.parseTime(na.tag, na.content.contentBytes());
        Der.Tlv subjectT = t.next();
        c.subject = slice(der, subjectT.start, subjectT.end);
        c.commonName = findCn(subjectT);
        Der.Tlv spkiT = t.next();
        parseSpki(c, spkiT);
        while (t.hasMore()) {
            Der.Tlv opt = t.next();
            if (opt.tag == 0xa3) parseExtensions(c, opt);
        }
        if (c.curve == null || c.point == null) throw new IllegalArgumentException("X509: missing EC public key");
        Ec.decodePoint(c.curve, c.point, 0, c.point.length); // must be a valid curve point
        return c;
    }

    private static void parseSpki(X509Cert c, Der.Tlv spkiT) {
        Der sd = spkiT.content;
        Der.Tlv algT = sd.next();
        Der ad = algT.content;
        String algOid = Der.oid(ad.next().contentBytes());
        if (!"1.2.840.10045.2.1".equals(algOid)) throw new IllegalArgumentException("X509: public key is not EC");
        String curveOid = Der.oid(ad.next().contentBytes());
        c.curve = Ec.byOid(curveOid);
        if (c.curve == null) throw new IllegalArgumentException("X509: unsupported EC curve " + curveOid);
        Der.Tlv keyT = sd.next();
        c.point = bitString(keyT);
    }

    private static void parseExtensions(X509Cert c, Der.Tlv extWrapper) {
        Der.Tlv seqT = extWrapper.content.next();
        Der list = seqT.content;
        while (list.hasMore()) {
            Der.Tlv extT = list.next();
            Der xd = extT.content;
            String id = Der.oid(xd.next().contentBytes());
            Der.Tlv valT = xd.next();
            if (valT.tag == 0x01) valT = xd.next(); // critical BOOLEAN
            if (valT.tag != 0x04) continue;
            byte[] val = valT.content.contentBytes();
            if ("2.5.29.17".equals(id)) parseSan(c, val);
            else if ("2.5.29.19".equals(id)) parseBasicConstraints(c, val);
            else if ("2.5.29.37".equals(id)) parseEku(c, val);
        }
    }

    private static void parseSan(X509Cert c, byte[] val) {
        Der d = new Der(val, 0, val.length);
        Der.Tlv seq = d.next();
        Der gd = seq.content;
        while (gd.hasMore()) {
            Der.Tlv g = gd.next();
            if (g.tag == 0x82) { // dNSName [2] IA5String
                c.dnsNames.add(Der.ascii(g.content.contentBytes()));
            }
        }
    }

    private static void parseBasicConstraints(X509Cert c, byte[] val) {
        Der d = new Der(val, 0, val.length);
        Der.Tlv seq = d.next();
        Der bc = seq.content;
        c.isCa = false;
        c.pathLen = -1;
        if (bc.hasMore()) {
            Der.Tlv f = bc.next();
            if (f.tag == 0x01) {
                c.isCa = (f.content.contentBytes()[0] & 0xff) != 0;
                if (bc.hasMore()) {
                    Der.Tlv p = bc.next();
                    if (p.tag == 0x02) c.pathLen = new BigInteger(p.content.contentBytes()).intValue();
                }
            } else if (f.tag == 0x02) {
                c.pathLen = new BigInteger(f.content.contentBytes()).intValue();
            }
        }
    }

    private static void parseEku(X509Cert c, byte[] val) {
        c.hasEku = true;
        Der d = new Der(val, 0, val.length);
        Der.Tlv seq = d.next();
        Der ld = seq.content;
        while (ld.hasMore()) {
            Der.Tlv o = ld.next();
            if (o.tag == 0x06 && "1.3.6.1.5.5.7.3.1".equals(Der.oid(o.content.contentBytes()))) {
                c.ekuServerAuth = true;
            }
        }
    }

    private static String findCn(Der.Tlv nameTlv) {
        Der nd = nameTlv.content;
        while (nd.hasMore()) {
            Der.Tlv rdn = nd.next();
            Der rd = rdn.content;
            while (rd.hasMore()) {
                Der.Tlv atv = rd.next();
                Der ad = atv.content;
                Der.Tlv oidT = ad.next();
                Der.Tlv valT = ad.next();
                if ("2.5.4.3".equals(Der.oid(oidT.content.contentBytes()))) {
                    return Der.ascii(valT.content.contentBytes());
                }
            }
        }
        return null;
    }

    private static byte[] bitString(Der.Tlv t) {
        byte[] content = t.content.contentBytes();
        if (content.length < 1) throw new IllegalArgumentException("X509: bad BIT STRING");
        if ((content[0] & 0xff) != 0) throw new IllegalArgumentException("X509: unsupported BIT STRING padding");
        return slice(content, 1, content.length);
    }

    private static byte[] slice(byte[] src, int from, int to) {
        byte[] out = new byte[to - from];
        System.arraycopy(src, from, out, 0, out.length);
        return out;
    }

    boolean validAt(long timeMs) {
        return timeMs >= notBefore && timeMs <= notAfter;
    }

    boolean publicKeyEquals(X509Cert other) {
        return other != null && curve != null && other.curve != null
                && curve.oid.equals(other.curve.oid) && Arrays.equals(point, other.point);
    }

    boolean sameCert(X509Cert other) {
        return other != null && Arrays.equals(raw, other.raw);
    }

    /** Compares X.500 names. Falls back to a canonical attribute string if the DER encodings differ. */
    static boolean nameEquals(byte[] a, byte[] b) {
        if (Arrays.equals(a, b)) return true;
        String na = canonicalName(a);
        String nb = canonicalName(b);
        return na != null && na.equals(nb);
    }

    private static String canonicalName(byte[] nameDer) {
        try {
            StringBuilder sb = new StringBuilder();
            Der nd = new Der(nameDer, 0, nameDer.length);
            Der.Tlv seq = nd.next();
            if (seq.tag != 0x30) return null;
            Der rd = seq.content;
            while (rd.hasMore()) {
                Der.Tlv rdn = rd.next();
                Der r = rdn.content;
                while (r.hasMore()) {
                    Der.Tlv atv = r.next();
                    Der ad = atv.content;
                    String oid = Der.oid(ad.next().contentBytes());
                    String val = Der.ascii(ad.next().contentBytes());
                    sb.append(oid).append('=').append(val).append(';');
                }
            }
            return sb.toString();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Checks a host name against the certificate's SAN dNSName entries (single-label wildcards allowed). */
    boolean matchesHost(String host) {
        if (host == null) return false;
        String h = host.toLowerCase();
        boolean anyDns = false;
        for (int i = 0; i < dnsNames.size(); i++) {
            String p = dnsNames.get(i).toLowerCase();
            anyDns = true;
            if (wildcardMatch(p, h)) return true;
        }
        if (!anyDns && commonName != null) {
            return wildcardMatch(commonName.toLowerCase(), h);
        }
        return false;
    }

    private static boolean wildcardMatch(String pattern, String host) {
        if (pattern.startsWith("*.")) {
            String suffix = pattern.substring(1); // ".supabase.co"
            int dot = host.indexOf('.');
            return dot > 0 && host.substring(dot).equals(suffix);
        }
        return pattern.equals(host);
    }
}
