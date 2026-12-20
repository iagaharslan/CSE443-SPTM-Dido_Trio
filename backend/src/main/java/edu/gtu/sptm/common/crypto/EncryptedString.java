package edu.gtu.sptm.common.crypto;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * JPA converter that encrypts a String column (NFR-26). Hibernate creates it through
 * Spring's bean container, so the cipher is injected by constructor.
 * Usage: {@code @Convert(converter = EncryptedString.class)}.
 */
@Converter
public class EncryptedString implements AttributeConverter<String, String> {

    private final AesGcmCipher cipher;

    public EncryptedString(AesGcmCipher cipher) {
        this.cipher = cipher;
    }

    @Override
    public String convertToDatabaseColumn(String attribute) {
        return cipher.encrypt(attribute);
    }

    @Override
    public String convertToEntityAttribute(String dbData) {
        return cipher.decrypt(dbData);
    }
}
