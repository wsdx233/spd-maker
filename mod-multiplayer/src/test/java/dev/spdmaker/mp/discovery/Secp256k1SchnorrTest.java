package dev.spdmaker.mp.discovery;

import org.junit.Test;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import static org.junit.Assert.*;

public final class Secp256k1SchnorrTest {
    // Official bitcoin/bips bip-0340/test-vectors.csv, including variable-length messages.
    @Test public void allOfficialVectors() throws Exception {
        InputStream fixture = getClass().getResourceAsStream("bip340-test-vectors.csv");
        assertNotNull("BIP-340 fixture", fixture);
        try (BufferedReader csv = new BufferedReader(new InputStreamReader(fixture, StandardCharsets.US_ASCII))) {
            assertTrue(csv.readLine().startsWith("index,secret key,public key,"));
            int count = 0;
            for (String row; (row = csv.readLine()) != null; count++) {
                String[] col = row.split(",", 8);
                assertEquals(Integer.toString(count), col[0]);
                byte[] publicKey = hex(col[2]), message = hex(col[4]), signature = hex(col[5]);
                String label = "BIP-340 vector " + count + ": " + col[7];
                assertEquals(label, "TRUE".equals(col[6]), Secp256k1Schnorr.verify(message, publicKey, signature));
                if (!col[1].isEmpty()) {
                    byte[] secret = hex(col[1]);
                    assertArrayEquals(label, publicKey, Secp256k1Schnorr.publicKey(secret));
                    assertArrayEquals(label, signature, Secp256k1Schnorr.sign(message, secret, hex(col[3])));
                }
            }
            assertEquals("all current published vectors", 19, count);
        }
    }

    @Test public void generatedIdentityRejectsTamperedMessageKeyAndSignature() {
        byte[] secret = Secp256k1Schnorr.generateSecret();
        byte[] publicKey = Secp256k1Schnorr.publicKey(secret);
        byte[] message = {1, 2, 3};
        byte[] signature = Secp256k1Schnorr.sign(message, secret);
        assertTrue(Secp256k1Schnorr.verify(message, publicKey, signature));
        assertFalse(Secp256k1Schnorr.verify(new byte[] {1, 2, 4}, publicKey, signature));
        byte[] other = Secp256k1Schnorr.publicKey(Secp256k1Schnorr.generateSecret());
        assertFalse(Secp256k1Schnorr.verify(message, other, signature));
        signature[63] ^= 1;
        assertFalse(Secp256k1Schnorr.verify(message, publicKey, signature));
        assertFalse(Secp256k1Schnorr.verify(message, publicKey, Arrays.copyOf(signature, 63)));
        assertThrows(IllegalArgumentException.class, () -> Secp256k1Schnorr.publicKey(new byte[32]));
        assertThrows(IllegalArgumentException.class, () -> Secp256k1Schnorr.publicKey(hex("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEBAAEDCE6AF48A03BBFD25E8CD0364141")));
    }

    private static byte[] hex(String value) {
        byte[] bytes = Secp256k1Schnorr.unhex(value.toLowerCase(Locale.ROOT), value.length() / 2);
        assertNotNull(bytes);
        return bytes;
    }
}
