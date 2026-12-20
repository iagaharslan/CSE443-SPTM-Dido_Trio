package edu.gtu.sptm.common;

import edu.gtu.sptm.common.crypto.AesGcmCipher;
import org.junit.jupiter.api.Test;

import java.security.SecureRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AesGcmCipherTest {

    private final AesGcmCipher cipher = new AesGcmCipher(randomKey());

    private static byte[] randomKey() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        return key;
    }

    @Test
    void roundTripKeepsUnicode() {
        String text = "Dürüstlükle yaşamak, öğrenmeye devam etmek";
        assertThat(cipher.decrypt(cipher.encrypt(text))).isEqualTo(text);
    }

    @Test
    void sameTextGivesDifferentCiphertexts() {
        assertThat(cipher.encrypt("x")).isNotEqualTo(cipher.encrypt("x")).startsWith(AesGcmCipher.PREFIX);
    }

    @Test
    void plainLegacyValuesAndNullPassThrough() {
        assertThat(cipher.decrypt("legacy")).isEqualTo("legacy");
        assertThat(cipher.encrypt(null)).isNull();
        assertThat(cipher.decrypt(null)).isNull();
    }

    @Test
    void tamperedValueIsRejected() {
        char[] chars = cipher.encrypt("secret mission").toCharArray();
        chars[20] = chars[20] == 'A' ? 'B' : 'A';
        assertThatThrownBy(() -> cipher.decrypt(new String(chars))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void otherKeyCannotRead() {
        AesGcmCipher other = AesGcmCipher.fromBase64("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
        String encrypted = cipher.encrypt("secret");
        assertThatThrownBy(() -> other.decrypt(encrypted)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void keyMustBe256Bits() {
        assertThatThrownBy(() -> AesGcmCipher.fromBase64("c2hvcnQ=")).isInstanceOf(IllegalArgumentException.class);
    }
}
