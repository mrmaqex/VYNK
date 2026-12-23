package com.vynk.app.networking.tls;

import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECFieldFp;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.security.spec.EllipticCurve;

import javax.crypto.KeyAgreement;

/**
 * Uses the platform EC implementation (Android 4.0+ and desktop Java) for ECDSA verification
 * and ECDH when it is available. Dalvik's BigInteger is very slow, so the pure-Java fallback
 * in {@link Ec} is only used on Android 2.3 and older, where the platform has no EC support.
 *
 * Every call returns null instead of throwing when the platform cannot do the operation.
 */
final class PlatformCrypto {
    private PlatformCrypto() {
    }

    private static ECParameterSpec params(Ec.Curve c) {
        EllipticCurve curve = new EllipticCurve(new ECFieldFp(c.p), c.a, c.b);
        return new ECParameterSpec(curve, new ECPoint(c.gx, c.gy), c.n, 1);
    }

    private static PublicKey publicKey(Ec.Curve c, Ec.Point pub) throws Exception {
        KeyFactory kf = KeyFactory.getInstance("EC");
        return kf.generatePublic(new ECPublicKeySpec(new ECPoint(pub.x, pub.y), params(c)));
    }

    /** Returns null when the platform has no usable ECDSA implementation. */
    static Boolean verifyEcdsa(Ec.Curve c, Ec.Point pub, String sigAlg, byte[] message, byte[] derSig) {
        try {
            Signature sig = Signature.getInstance(sigAlg);
            sig.initVerify(publicKey(c, pub));
            sig.update(message);
            return sig.verify(derSig) ? Boolean.TRUE : Boolean.FALSE;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * P-256 ECDH with the platform provider. Returns the 32-byte shared secret and writes the
     * client public point to clientPubOut[0], or returns null when the platform cannot do it.
     */
    static byte[] ecdhP256(Ec.Point serverPub, SecureRandom random, Ec.Point[] clientPubOut) {
        try {
            KeyPairGenerator kpg = KeyPairGenerator.getInstance("EC");
            kpg.initialize(new ECGenParameterSpec("secp256r1"), random);
            KeyPair kp = kpg.generateKeyPair();
            if (!(kp.getPublic() instanceof ECPublicKey)) return null;
            ECPoint w = ((ECPublicKey) kp.getPublic()).getW();
            Ec.Point qc = new Ec.Point(w.getAffineX(), w.getAffineY());
            if (qc.x == null || qc.y == null) return null;

            KeyAgreement ka = KeyAgreement.getInstance("ECDH");
            ka.init(kp.getPrivate());
            ka.doPhase(publicKey(Ec.P256, serverPub), true);
            byte[] secret = ka.generateSecret();
            if (secret == null || secret.length != Ec.P256.fieldBytes) return null;
            if (Sha2.isAllZero(secret)) return null;

            clientPubOut[0] = qc;
            return secret;
        } catch (Throwable t) {
            return null;
        }
    }
}
