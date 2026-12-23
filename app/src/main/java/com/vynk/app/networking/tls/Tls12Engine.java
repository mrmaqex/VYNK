package com.vynk.app.networking.tls;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.Socket;
import java.security.SecureRandom;

/**
 * A small TLS 1.2 client used on Android versions below 5.0 (API 20).
 *
 * It implements exactly what the Supabase endpoint needs: TLS 1.2 with
 * TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256, SNI, extended master secret, X.509 chain
 * validation against the pinned GTS Root R4 certificate, and host name checking.
 * No client certificates, no resumption, no renegotiation, no compression.
 */
public final class Tls12Engine {
    public static final String SUITE_NAME = "TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256";
    public static final String PROTOCOL = "TLSv1.2";

    private static final int SUITE_ID = 0xC02B;
    private static final int MAX_FRAGMENT = 16384;
    private static final int MAX_RECORD = MAX_FRAGMENT + 2048;
    private static final int MAX_HANDSHAKE = 65536;

    private final Socket raw;
    private final InputStream in;
    private final OutputStream out;
    private final String host;
    private final SecureRandom random = new SecureRandom();
    private final Sha2.SHA256 transcript = new Sha2.SHA256();
    private final byte[] rhdr = new byte[5];

    private byte[] clientRandom;
    private byte[] serverRandom;
    private boolean ems;
    private byte[] masterSecret;
    private AesGcm clientAes;
    private AesGcm serverAes;
    private byte[] clientSalt;
    private byte[] serverSalt;
    private long writeSeq;
    private long readSeq;
    private boolean writeEncrypted;
    private boolean readEncrypted;
    private boolean handshakeDone;
    private boolean peerClosed;
    private boolean closed;
    private X509Cert leafCert;
    private byte[][] chain;

    private byte[] hbuf = new byte[8192];
    private int hlen;
    private byte[] appBuf;
    private int appPos;
    private int appLen;

    public Tls12Engine(Socket raw, String host, int port) throws IOException {
        this.raw = raw;
        this.in = raw.getInputStream();
        this.out = raw.getOutputStream();
        this.host = host;
    }

    public String getHost() {
        return host;
    }

    public boolean hostMatches(String h) {
        return leafCert != null && leafCert.matchesHost(h);
    }

    public byte[][] getChainRaw() {
        return chain;
    }

    public boolean isHandshakeDone() {
        return handshakeDone;
    }

    // ------------------------------------------------------------------
    // Handshake
    // ------------------------------------------------------------------

    public synchronized void handshake() throws IOException {
        if (handshakeDone) return;
        clientRandom = new byte[32];
        random.nextBytes(clientRandom);

        byte[] hello = buildClientHello();
        addToTranscript(hello);
        writeRecord(22, hello, 0, hello.length, true);

        boolean gotHello = false;
        boolean gotCert = false;
        boolean gotSke = false;
        boolean certRequested = false;
        X509Cert leaf = null;
        Ec.Point serverPub = null;

        while (true) {
            byte[] msg = readHandshakeMessage();
            addToTranscript(msg);
            int type = msg[0] & 0xff;
            if (type == 2) {
                if (gotHello) throw new IOException("TLS: duplicate ServerHello");
                parseServerHello(msg);
                gotHello = true;
            } else if (type == 11) {
                if (!gotHello || gotCert) throw new IOException("TLS: unexpected Certificate");
                chain = parseCertificateMessage(msg);
                leaf = PinnedTrust.validate(chain, host, System.currentTimeMillis());
                leafCert = leaf;
                gotCert = true;
            } else if (type == 12) {
                if (!gotCert || gotSke) throw new IOException("TLS: unexpected ServerKeyExchange");
                serverPub = parseAndVerifyServerKeyExchange(msg, leaf);
                gotSke = true;
            } else if (type == 13) {
                certRequested = true;
            } else if (type == 14) {
                if (!gotHello || !gotCert || !gotSke) throw new IOException("TLS: incomplete server handshake");
                break;
            } else if (type == 4) {
                // NewSessionTicket: not requested, ignore if sent.
            } else {
                throw new IOException("TLS: unexpected handshake message " + type);
            }
        }

        // Client flight: [Certificate], ClientKeyExchange, ChangeCipherSpec, Finished.
        if (certRequested) {
            byte[] emptyCert = handshakeMessage(11, new byte[]{0, 0, 0});
            addToTranscript(emptyCert);
            writeRecord(22, emptyCert, 0, emptyCert.length, false);
        }
        // ClientKeyExchange (ECDH). The platform EC provider is used when available; Dalvik's
        // BigInteger is too slow for the pure-Java point multiplication.
        Ec.Point[] clientPub = new Ec.Point[1];
        byte[] pms = PlatformCrypto.ecdhP256(serverPub, random, clientPub);
        Ec.Point qc = clientPub[0];
        if (pms == null) {
            BigInteger d = Ec.randomScalar(Ec.P256, random);
            qc = Ec.publicFromPrivate(Ec.P256, d);
            pms = Ec.ecdh(Ec.P256, d, serverPub);
        }
        byte[] qcBytes = Ec.encodePoint(qc, Ec.P256.fieldBytes);
        byte[] ckeBody = new byte[1 + qcBytes.length];
        ckeBody[0] = (byte) qcBytes.length;
        System.arraycopy(qcBytes, 0, ckeBody, 1, qcBytes.length);
        byte[] cke = handshakeMessage(16, ckeBody);
        if (Sha2.isAllZero(pms)) throw new IOException("TLS: ECDH produced an invalid secret");
        addToTranscript(cke);
        writeRecord(22, cke, 0, cke.length, false);

        if (ems) {
            masterSecret = Sha2.prfSha256(pms, "extended master secret", transcript.digest(), 48);
        } else {
            masterSecret = Sha2.prfSha256(pms, "master secret", Sha2.concat(clientRandom, serverRandom), 48);
        }
        byte[] keyBlock = Sha2.prfSha256(masterSecret, "key expansion",
                Sha2.concat(serverRandom, clientRandom), 40);
        clientAes = new AesGcm(Ec.copyOfRange(keyBlock, 0, 16));
        serverAes = new AesGcm(Ec.copyOfRange(keyBlock, 16, 32));
        clientSalt = Ec.copyOfRange(keyBlock, 32, 36);
        serverSalt = Ec.copyOfRange(keyBlock, 36, 40);

        writeRecord(20, new byte[]{1}, 0, 1, false);
        writeEncrypted = true;
        writeSeq = 0;

        byte[] clientVerify = Sha2.prfSha256(masterSecret, "client finished", transcript.digest(), 12);
        byte[] fin = handshakeMessage(20, clientVerify);
        addToTranscript(fin);
        writeRecord(22, fin, 0, fin.length, false);

        // Server ChangeCipherSpec + Finished.
        hlen = 0;
        boolean gotCcs = false;
        while (true) {
            int total = completeHandshakeMessageLength();
            if (total > 0) {
                byte[] msg = takeHandshakeMessage();
                int type = msg[0] & 0xff;
                if (type == 20) {
                    if (!gotCcs) throw new IOException("TLS: Finished before ChangeCipherSpec");
                    byte[] expect = Sha2.prfSha256(masterSecret, "server finished", transcript.digest(), 12);
                    byte[] got = Ec.copyOfRange(msg, 4, msg.length);
                    if (!Sha2.constantTimeEquals(expect, got)) {
                        throw new IOException("TLS: server Finished did not verify");
                    }
                    addToTranscript(msg);
                    handshakeDone = true;
                    return;
                } else if (type == 4) {
                    addToTranscript(msg);
                } else {
                    throw new IOException("TLS: unexpected handshake message " + type + " after ServerHelloDone");
                }
                continue;
            }
            Record r = readRecord();
            if (r.type == 20) {
                if (readEncrypted || r.len != 1 || r.data[0] != 1) {
                    throw new IOException("TLS: bad ChangeCipherSpec");
                }
                readEncrypted = true;
                readSeq = 0;
                gotCcs = true;
            } else if (r.type == 21) {
                handleAlert(r.data, r.len);
                if (peerClosed) throw new EOFException("TLS: server closed the connection during the handshake");
            } else if (r.type == 22) {
                if (!gotCcs) throw new IOException("TLS: handshake record before ChangeCipherSpec");
                appendHandshake(r.data, r.len);
            } else {
                throw new IOException("TLS: unexpected record type " + r.type + " after ServerHelloDone");
            }
        }
    }

    private byte[] buildClientHello() {
        String sni = host;
        while (sni.endsWith(".")) sni = sni.substring(0, sni.length() - 1);
        sni = sni.toLowerCase();
        byte[] hostBytes = Sha2.ascii(sni);

        ByteArrayOutputStream exts = new ByteArrayOutputStream();
        // server_name (SNI)
        ByteArrayOutputStream sniBody = new ByteArrayOutputStream();
        int listLen = 1 + 2 + hostBytes.length;
        sniBody.write(listLen >>> 8);
        sniBody.write(listLen);
        sniBody.write(0); // host_name
        sniBody.write(hostBytes.length >>> 8);
        sniBody.write(hostBytes.length);
        sniBody.write(hostBytes, 0, hostBytes.length);
        writeExt(exts, 0x0000, sniBody.toByteArray());
        // renegotiation_info (no renegotiation)
        writeExt(exts, 0xff01, new byte[]{0});
        // supported_groups: secp256r1
        writeExt(exts, 0x000a, new byte[]{0, 2, 0, 0x17});
        // ec_point_formats: uncompressed
        writeExt(exts, 0x000b, new byte[]{1, 0});
        // signature_algorithms: ecdsa_secp256r1_sha256, ecdsa_secp384r1_sha384
        writeExt(exts, 0x000d, new byte[]{0, 4, 0x04, 0x03, 0x05, 0x03});
        // extended_master_secret
        writeExt(exts, 0x0017, new byte[0]);

        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(0x03);
        body.write(0x03);
        body.write(clientRandom, 0, 32);
        body.write(0); // no session id
        body.write(0x00);
        body.write(0x02);
        body.write(0xC0);
        body.write(0x2B);
        body.write(0x01);
        body.write(0x00);
        byte[] e = exts.toByteArray();
        body.write(e.length >>> 8);
        body.write(e.length);
        body.write(e, 0, e.length);
        return handshakeMessage(1, body.toByteArray());
    }

    private static void writeExt(ByteArrayOutputStream out, int type, byte[] data) {
        out.write(type >>> 8);
        out.write(type);
        out.write(data.length >>> 8);
        out.write(data.length);
        out.write(data, 0, data.length);
    }

    private void parseServerHello(byte[] msg) throws IOException {
        byte[] b = bodyOf(msg);
        if (b.length < 38) throw new IOException("TLS: ServerHello too short");
        int pos = 0;
        int ver = readU16(b, pos);
        pos += 2;
        if (ver != 0x0303) {
            throw new IOException("TLS: server chose an unsupported version 0x" + Integer.toHexString(ver));
        }
        serverRandom = Ec.copyOfRange(b, pos, pos + 32);
        pos += 32;
        int sidLen = b[pos++] & 0xff;
        if (sidLen > 32 || pos + sidLen > b.length) throw new IOException("TLS: bad session id in ServerHello");
        pos += sidLen;
        if (pos + 3 > b.length) throw new IOException("TLS: ServerHello too short");
        int suite = readU16(b, pos);
        pos += 2;
        if (suite != SUITE_ID) {
            throw new IOException("TLS: server chose an unsupported cipher suite 0x" + Integer.toHexString(suite));
        }
        if ((b[pos++] & 0xff) != 0) throw new IOException("TLS: compression is not supported");
        ems = false;
        if (pos + 2 <= b.length) {
            int extLen = readU16(b, pos);
            pos += 2;
            int end = pos + extLen;
            if (end > b.length) throw new IOException("TLS: bad ServerHello extensions");
            while (pos + 4 <= end) {
                int et = readU16(b, pos);
                int el = readU16(b, pos + 2);
                pos += 4;
                if (pos + el > end) throw new IOException("TLS: bad ServerHello extension");
                if (et == 0x0017 && el == 0) ems = true;
                pos += el;
            }
        }
    }

    private static byte[][] parseCertificateMessage(byte[] msg) throws IOException {
        byte[] b = bodyOf(msg);
        if (b.length < 3) throw new IOException("TLS: bad Certificate message");
        int total = readU24(b, 0);
        if (total != b.length - 3) throw new IOException("TLS: bad Certificate message length");
        java.util.ArrayList<byte[]> list = new java.util.ArrayList<byte[]>();
        int pos = 3;
        while (pos < b.length) {
            if (pos + 3 > b.length) throw new IOException("TLS: bad Certificate entry");
            int len = readU24(b, pos);
            pos += 3;
            if (len <= 0 || pos + len > b.length) throw new IOException("TLS: bad Certificate entry length");
            list.add(Ec.copyOfRange(b, pos, pos + len));
            pos += len;
        }
        return list.toArray(new byte[list.size()][]);
    }

    private Ec.Point parseAndVerifyServerKeyExchange(byte[] msg, X509Cert leaf) throws IOException {
        byte[] b = bodyOf(msg);
        int pos = 0;
        if (b.length < 4) throw new IOException("TLS: ServerKeyExchange too short");
        int curveType = b[pos++] & 0xff;
        if (curveType != 3) throw new IOException("TLS: unsupported ECDHE curve type " + curveType);
        int namedCurve = readU16(b, pos);
        pos += 2;
        if (namedCurve != 0x0017) throw new IOException("TLS: server chose an unsupported curve 0x" + Integer.toHexString(namedCurve));
        int pubLen = b[pos++] & 0xff;
        if (pubLen != 1 + 2 * Ec.P256.fieldBytes || pos + pubLen + 4 > b.length) {
            throw new IOException("TLS: bad server ECDHE key");
        }
        Ec.Point serverPub;
        try {
            serverPub = Ec.decodePoint(Ec.P256, b, pos, pubLen);
        } catch (RuntimeException e) {
            throw new IOException("TLS: bad server ECDHE key: " + e.getMessage());
        }
        byte[] params = Ec.copyOfRange(b, 0, pos + pubLen);
        pos += pubLen;
        int sigAlg = readU16(b, pos);
        pos += 2;
        int sigLen = readU16(b, pos);
        pos += 2;
        if (sigLen != b.length - pos || sigLen < 8) throw new IOException("TLS: bad ServerKeyExchange signature");
        byte[] sig = Ec.copyOfRange(b, pos, b.length);

        byte[] signedData = Sha2.concat(Sha2.concat(clientRandom, serverRandom), params);
        String sigAlgName;
        if (sigAlg == 0x0403) {
            sigAlgName = "SHA256withECDSA";
        } else if (sigAlg == 0x0503) {
            sigAlgName = "SHA384withECDSA";
        } else {
            throw new IOException("TLS: unsupported ServerKeyExchange signature algorithm 0x" + Integer.toHexString(sigAlg));
        }
        Ec.Point leafPub;
        try {
            leafPub = Ec.decodePoint(leaf.curve, leaf.point, 0, leaf.point.length);
        } catch (RuntimeException e) {
            throw new IOException("TLS: bad server certificate key");
        }
        if (!Ec.verifyDerSignature(leaf.curve, leafPub, sigAlgName, signedData, sig)) {
            throw new IOException("TLS: ServerKeyExchange signature did not verify");
        }
        return serverPub;
    }

    // ------------------------------------------------------------------
    // Application data
    // ------------------------------------------------------------------

    public int read(byte[] b, int off, int len) throws IOException {
        if (len == 0) return 0;
        while (appLen == 0) {
            if (peerClosed) return -1;
            Record r = readRecord();
            if (r.type == 23) {
                if (r.len == 0) continue;
                appBuf = r.data;
                appPos = 0;
                appLen = r.len;
            } else if (r.type == 21) {
                handleAlert(r.data, r.len);
                if (peerClosed) return -1;
            } else if (r.type == 22) {
                handlePostHandshake(r.data, r.len);
            } else if (r.type == 20) {
                throw new IOException("TLS: unexpected ChangeCipherSpec");
            } else {
                throw new IOException("TLS: unexpected record type " + r.type);
            }
        }
        int n = Math.min(len, appLen);
        System.arraycopy(appBuf, appPos, b, off, n);
        appPos += n;
        appLen -= n;
        return n;
    }

    private static void handlePostHandshake(byte[] data, int len) throws IOException {
        if (len < 1) return;
        int type = data[0] & 0xff;
        if (type == 0 || type == 4) return; // HelloRequest (ignored) or NewSessionTicket
        throw new IOException("TLS: renegotiation is not supported");
    }

    public void write(byte[] b, int off, int len) throws IOException {
        while (len > 0) {
            int n = Math.min(MAX_FRAGMENT, len);
            writeRecord(23, b, off, n, false);
            off += n;
            len -= n;
        }
    }

    public void close() {
        if (closed) return;
        closed = true;
        try {
            if (handshakeDone) writeRecord(21, new byte[]{1, 0}, 0, 2, false);
        } catch (Throwable ignored) {
        }
        try {
            raw.close();
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------
    // Record layer
    // ------------------------------------------------------------------

    private static final class Record {
        int type;
        byte[] data;
        int len;
    }

    private void writeRecord(int type, byte[] data, int off, int len, boolean initial) throws IOException {
        if (len > MAX_FRAGMENT) throw new IOException("TLS: record too large");
        if (writeEncrypted) {
            byte[] explicit = new byte[8];
            writeLong64(explicit, 0, writeSeq);
            byte[] nonce = new byte[12];
            System.arraycopy(clientSalt, 0, nonce, 0, 4);
            System.arraycopy(explicit, 0, nonce, 4, 8);
            byte[] aad = new byte[13];
            writeLong64(aad, 0, writeSeq);
            aad[8] = (byte) type;
            aad[9] = 0x03;
            aad[10] = 0x03;
            aad[11] = (byte) (len >>> 8);
            aad[12] = (byte) len;
            byte[] plain = Ec.copyOfRange(data, off, off + len);
            byte[] sealed = AesGcm.seal(clientAes, nonce, aad, plain, 0, plain.length);
            int recLen = 8 + sealed.length;
            byte[] rec = new byte[5 + recLen];
            rec[0] = (byte) type;
            rec[1] = 0x03;
            rec[2] = 0x03;
            rec[3] = (byte) (recLen >>> 8);
            rec[4] = (byte) recLen;
            System.arraycopy(explicit, 0, rec, 5, 8);
            System.arraycopy(sealed, 0, rec, 13, sealed.length);
            out.write(rec);
            out.flush();
            writeSeq++;
        } else {
            int ver = initial ? 0x0301 : 0x0303;
            byte[] rec = new byte[5 + len];
            rec[0] = (byte) type;
            rec[1] = (byte) (ver >>> 8);
            rec[2] = (byte) ver;
            rec[3] = (byte) (len >>> 8);
            rec[4] = (byte) len;
            if (len > 0) System.arraycopy(data, off, rec, 5, len);
            out.write(rec);
            out.flush();
        }
    }

    private Record readRecord() throws IOException {
        readFully(rhdr, 0, 5);
        int type = rhdr[0] & 0xff;
        int ver = ((rhdr[1] & 0xff) << 8) | (rhdr[2] & 0xff);
        int len = ((rhdr[3] & 0xff) << 8) | (rhdr[4] & 0xff);
        if (type < 20 || type > 23) throw new IOException("TLS: unknown record type " + type);
        if (len > MAX_RECORD) throw new IOException("TLS: record too large");
        byte[] payload = new byte[len];
        readFully(payload, 0, len);
        if (readEncrypted) {
            if (len < 24) throw new IOException("TLS: encrypted record too short");
            byte[] explicit = Ec.copyOfRange(payload, 0, 8);
            int ctLen = len - 8;
            int ptLen = ctLen - 16;
            byte[] nonce = new byte[12];
            System.arraycopy(serverSalt, 0, nonce, 0, 4);
            System.arraycopy(explicit, 0, nonce, 4, 8);
            byte[] aad = new byte[13];
            writeLong64(aad, 0, readSeq);
            aad[8] = (byte) type;
            aad[9] = (byte) (ver >>> 8);
            aad[10] = (byte) ver;
            aad[11] = (byte) (ptLen >>> 8);
            aad[12] = (byte) ptLen;
            byte[] pt = AesGcm.open(serverAes, nonce, aad, payload, 8, ctLen);
            readSeq++;
            Record r = new Record();
            r.type = type;
            r.data = pt;
            r.len = pt.length;
            return r;
        }
        Record r = new Record();
        r.type = type;
        r.data = payload;
        r.len = len;
        return r;
    }

    private void readFully(byte[] buf, int off, int len) throws IOException {
        int remaining = len;
        int pos = off;
        while (remaining > 0) {
            int n = in.read(buf, pos, remaining);
            if (n < 0) throw new EOFException("TLS: connection closed by the server");
            pos += n;
            remaining -= n;
        }
    }

    private boolean peerClosedAlert;

    private void handleAlert(byte[] data, int len) throws IOException {
        if (len < 2) throw new IOException("TLS: bad alert record");
        int level = data[0] & 0xff;
        int desc = data[1] & 0xff;
        if (desc == 0) { // close_notify
            peerClosed = true;
            peerClosedAlert = true;
            return;
        }
        throw new IOException("TLS: " + (level == 2 ? "fatal" : "warning") + " alert " + desc + alertName(desc));
    }

    private static String alertName(int desc) {
        switch (desc) {
            case 10: return " (unexpected_message)";
            case 20: return " (bad_record_mac)";
            case 22: return " (record_overflow)";
            case 40: return " (handshake_failure)";
            case 42: return " (bad_certificate)";
            case 43: return " (unsupported_certificate)";
            case 46: return " (certificate_unknown)";
            case 47: return " (illegal_parameter)";
            case 48: return " (unknown_ca)";
            case 50: return " (decode_error)";
            case 51: return " (decrypt_error)";
            case 70: return " (protocol_version)";
            case 71: return " (insufficient_security)";
            case 80: return " (internal_error)";
            case 90: return " (user_canceled)";
            case 112: return " (unrecognized_name)";
            case 116: return " (certificate_required)";
            default: return "";
        }
    }

    // ------------------------------------------------------------------
    // Handshake message buffer (messages may span records)
    // ------------------------------------------------------------------

    private int completeHandshakeMessageLength() throws IOException {
        if (hlen < 4) return 0;
        int bodyLen = ((hbuf[1] & 0xff) << 16) | ((hbuf[2] & 0xff) << 8) | (hbuf[3] & 0xff);
        if (bodyLen > MAX_HANDSHAKE) throw new IOException("TLS: handshake message too large");
        if (hlen < 4 + bodyLen) return 0;
        return 4 + bodyLen;
    }

    private byte[] takeHandshakeMessage() {
        int bodyLen = ((hbuf[1] & 0xff) << 16) | ((hbuf[2] & 0xff) << 8) | (hbuf[3] & 0xff);
        int total = 4 + bodyLen;
        byte[] msg = Ec.copyOfRange(hbuf, 0, total);
        System.arraycopy(hbuf, total, hbuf, 0, hlen - total);
        hlen -= total;
        return msg;
    }

    private void appendHandshake(byte[] data, int len) throws IOException {
        if (len <= 0) return;
        if (hlen + len > MAX_HANDSHAKE) throw new IOException("TLS: handshake message too large");
        if (hlen + len > hbuf.length) {
            int cap = hbuf.length;
            while (cap < hlen + len) cap *= 2;
            byte[] bigger = new byte[cap];
            System.arraycopy(hbuf, 0, bigger, 0, hlen);
            hbuf = bigger;
        }
        System.arraycopy(data, 0, hbuf, hlen, len);
        hlen += len;
    }

    private byte[] readHandshakeMessage() throws IOException {
        while (true) {
            int total = completeHandshakeMessageLength();
            if (total > 0) return takeHandshakeMessage();
            Record r = readRecord();
            if (r.type == 22) {
                appendHandshake(r.data, r.len);
            } else if (r.type == 21) {
                handleAlert(r.data, r.len);
                if (peerClosed) throw new EOFException("TLS: server closed the connection during the handshake");
            } else {
                throw new IOException("TLS: unexpected record type " + r.type + " during the handshake");
            }
        }
    }

    private void addToTranscript(byte[] msg) {
        transcript.update(msg, 0, msg.length);
    }

    // ------------------------------------------------------------------
    // Small helpers
    // ------------------------------------------------------------------

    private static byte[] handshakeMessage(int type, byte[] body) {
        byte[] out = new byte[4 + body.length];
        out[0] = (byte) type;
        out[1] = (byte) (body.length >>> 16);
        out[2] = (byte) (body.length >>> 8);
        out[3] = (byte) body.length;
        System.arraycopy(body, 0, out, 4, body.length);
        return out;
    }

    private static byte[] bodyOf(byte[] msg) {
        return Ec.copyOfRange(msg, 4, msg.length);
    }

    private static int readU16(byte[] b, int off) {
        return ((b[off] & 0xff) << 8) | (b[off + 1] & 0xff);
    }

    private static int readU24(byte[] b, int off) {
        return ((b[off] & 0xff) << 16) | ((b[off + 1] & 0xff) << 8) | (b[off + 2] & 0xff);
    }

    static void writeLong64(byte[] out, int off, long v) {
        for (int i = 0; i < 8; i++) out[off + i] = (byte) (v >>> (56 - 8 * i));
    }
}
