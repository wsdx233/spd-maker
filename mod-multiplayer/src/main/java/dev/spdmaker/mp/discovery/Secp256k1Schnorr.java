package dev.spdmaker.mp.discovery;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;

/** BIP-340 x-only Schnorr. BigInteger operations are not guaranteed constant time. */
public final class Secp256k1Schnorr {
    private static final BigInteger P = new BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEFFFFFC2F", 16);
    private static final BigInteger N = new BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEBAAEDCE6AF48A03BBFD25E8CD0364141", 16);
    private static final BigInteger ONE = BigInteger.ONE;
    private static final BigInteger ZERO = BigInteger.ZERO;
    private static final BigInteger SEVEN = BigInteger.valueOf(7);
    private static final BigInteger SQRT_EXP = P.add(ONE).shiftRight(2);
    private static final Point G = new Point(
            new BigInteger("79BE667EF9DCBBAC55A06295CE870B07029BFCDB2DCE28D959F2815B16F81798", 16),
            new BigInteger("483ADA7726A3C4655DA4FBFC0E1108A8FD17B448A68554199C47D08FFB10D4B8", 16), ONE);
    private static final Point INFINITY = new Point(ZERO, ONE, ZERO);
    private static final byte[] AUX = tag("BIP0340/aux");
    private static final byte[] NONCE = tag("BIP0340/nonce");
    private static final byte[] CHALLENGE = tag("BIP0340/challenge");
    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();

    private Secp256k1Schnorr() { }

    public static byte[] generateSecret() {
        byte[] secret = new byte[32];
        do { RANDOM.nextBytes(secret); } while (!validSecret(unsigned(secret)));
        return secret;
    }

    public static byte[] publicKey(byte[] secret) {
        return bytes32(multiply(G, secretScalar(secret)).affine().x);
    }

    public static byte[] sign(byte[] message, byte[] secret) {
        byte[] aux = new byte[32];
        RANDOM.nextBytes(aux);
        return sign(message, secret, aux);
    }

    /** Signs messages of any length, with an explicit 32-byte auxiliary input. */
    public static byte[] sign(byte[] message, byte[] secret, byte[] aux) {
        if (message == null || aux == null || aux.length != 32) throw new IllegalArgumentException("Expected message and 32 auxiliary bytes");
        BigInteger d = secretScalar(secret);
        Point pub = multiply(G, d).affine();
        if (pub.y.testBit(0)) d = N.subtract(d);
        byte[] px = bytes32(pub.x);
        byte[] mask = tagged(AUX, aux);
        byte[] t = bytes32(d);
        for (int i = 0; i < 32; i++) t[i] ^= mask[i];
        BigInteger k = unsigned(tagged(NONCE, t, px, message)).mod(N);
        Arrays.fill(t, (byte) 0);
        if (k.signum() == 0) throw new IllegalStateException("BIP-340 nonce is zero");
        Point r = multiply(G, k).affine();
        if (r.y.testBit(0)) k = N.subtract(k);
        byte[] rx = bytes32(r.x);
        BigInteger e = unsigned(tagged(CHALLENGE, rx, px, message)).mod(N);
        byte[] sig = Arrays.copyOf(rx, 64);
        System.arraycopy(bytes32(k.add(e.multiply(d)).mod(N)), 0, sig, 32, 32);
        if (!verify(message, px, sig)) throw new IllegalStateException("BIP-340 signature self-check failed");
        return sig;
    }

    public static boolean verify(byte[] message, byte[] publicKey, byte[] signature) {
        if (message == null || publicKey == null || publicKey.length != 32 || signature == null || signature.length != 64) return false;
        BigInteger x = unsigned(publicKey);
        if (x.compareTo(P) >= 0) return false;
        byte[] rx = Arrays.copyOf(signature, 32);
        BigInteger r = unsigned(rx);
        BigInteger s = unsigned(Arrays.copyOfRange(signature, 32, 64));
        if (r.compareTo(P) >= 0 || s.compareTo(N) >= 0) return false;
        Point pub = lift(x);
        if (pub == null) return false;
        BigInteger e = unsigned(tagged(CHALLENGE, rx, publicKey, message)).mod(N);
        Point result = multiplySum(s, pub, N.subtract(e));
        if (result.z.signum() == 0) return false;
        result = result.affine();
        return !result.y.testBit(0) && result.x.equals(r);
    }

    private static Point lift(BigInteger x) {
        BigInteger c = x.multiply(x).multiply(x).add(SEVEN).mod(P);
        BigInteger y = c.modPow(SQRT_EXP, P);
        if (!square(y).equals(c)) return null;
        return new Point(x, y.testBit(0) ? P.subtract(y) : y, ONE);
    }

    private static Point multiply(Point point, BigInteger scalar) {
        Point result = INFINITY;
        for (int bit = 255; bit >= 0; bit--) {
            result = result.twice();
            if (scalar.testBit(bit)) result = result.add(point);
        }
        return result;
    }

    // Shamir's trick with affine G, P and G+P: one doubling per bit for the verification equation.
    private static Point multiplySum(BigInteger s, Point pub, BigInteger negE) {
        Point both = G.add(pub).affine();
        Point result = INFINITY;
        for (int bit = 255; bit >= 0; bit--) {
            result = result.twice();
            if (s.testBit(bit)) result = result.add(negE.testBit(bit) ? both : G);
            else if (negE.testBit(bit)) result = result.add(pub);
        }
        return result;
    }

    private static BigInteger secretScalar(byte[] secret) {
        if (secret == null || secret.length != 32) throw new IllegalArgumentException("Expected 32-byte secret key");
        BigInteger d = unsigned(secret);
        if (!validSecret(d)) throw new IllegalArgumentException("Invalid secp256k1 secret key");
        return d;
    }

    private static boolean validSecret(BigInteger d) { return d.signum() > 0 && d.compareTo(N) < 0; }
    private static BigInteger unsigned(byte[] bytes) { return new BigInteger(1, bytes); }
    private static BigInteger square(BigInteger a) { return a.multiply(a).mod(P); }

    private static byte[] bytes32(BigInteger number) {
        byte[] result = new byte[32];
        byte[] raw = number.toByteArray();
        int count = Math.min(raw.length, 32);
        System.arraycopy(raw, raw.length - count, result, 32 - count, count);
        return result;
    }

    private static MessageDigest digest() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    static byte[] sha256(byte[] data) { return digest().digest(data); }
    private static byte[] tag(String label) { return sha256(label.getBytes(StandardCharsets.US_ASCII)); }

    private static byte[] tagged(byte[] tag, byte[]... parts) {
        MessageDigest digest = digest();
        digest.update(tag);
        digest.update(tag);
        for (byte[] part : parts) digest.update(part);
        return digest.digest();
    }

    static String hex(byte[] bytes) {
        char[] text = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            text[i * 2] = HEX[(bytes[i] & 255) >>> 4];
            text[i * 2 + 1] = HEX[bytes[i] & 15];
        }
        return new String(text);
    }

    static byte[] unhex(String value, int bytes) {
        if (value == null || value.length() != bytes * 2) return null;
        byte[] result = new byte[bytes];
        for (int i = 0; i < bytes; i++) {
            int high = hexDigit(value.charAt(i * 2)), low = hexDigit(value.charAt(i * 2 + 1));
            if (high < 0 || low < 0) return null;
            result[i] = (byte) ((high << 4) | low);
        }
        return result;
    }

    private static int hexDigit(char c) {
        if (c >= '0' && c <= '9') return c - '0';
        return c >= 'a' && c <= 'f' ? c - 'a' + 10 : -1;
    }

    /** Jacobian coordinates keep field inversions out of the multiplication loop. */
    private static final class Point {
        final BigInteger x, y, z;

        Point(BigInteger x, BigInteger y, BigInteger z) { this.x = x; this.y = y; this.z = z; }

        Point affine() {
            if (z.signum() == 0 || z.equals(ONE)) return this;
            BigInteger inverse = z.modInverse(P), zz = square(inverse);
            return new Point(x.multiply(zz).mod(P), y.multiply(zz).multiply(inverse).mod(P), ONE);
        }

        Point twice() {
            if (z.signum() == 0 || y.signum() == 0) return INFINITY;
            BigInteger yy = square(y);
            BigInteger d = x.multiply(yy).shiftLeft(2).mod(P);
            BigInteger xx = square(x);
            BigInteger m = xx.shiftLeft(1).add(xx).mod(P);
            BigInteger nextX = square(m).subtract(d.shiftLeft(1)).mod(P);
            BigInteger nextY = m.multiply(d.subtract(nextX)).subtract(square(yy).shiftLeft(3)).mod(P);
            return new Point(nextX, nextY, y.multiply(z).shiftLeft(1).mod(P));
        }

        Point add(Point affine) {
            if (z.signum() == 0) return affine;
            if (affine.z.signum() == 0) return this;
            BigInteger zz = square(z), u = affine.x.multiply(zz).mod(P), v = affine.y.multiply(z).multiply(zz).mod(P);
            BigInteger h = u.subtract(x).mod(P), r = v.subtract(y).mod(P);
            if (h.signum() == 0) return r.signum() == 0 ? twice() : INFINITY;
            BigInteger hh = square(h), hhh = h.multiply(hh).mod(P), xhh = x.multiply(hh).mod(P);
            BigInteger nextX = square(r).subtract(hhh).subtract(xhh.shiftLeft(1)).mod(P);
            BigInteger nextY = r.multiply(xhh.subtract(nextX)).subtract(y.multiply(hhh)).mod(P);
            return new Point(nextX, nextY, z.multiply(h).mod(P));
        }
    }
}
