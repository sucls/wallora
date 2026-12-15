package com.cycads.app.wallora.content.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.util.Locale;

/** 可见性枚举小写转换，见 {@link ImageStatusConverter}。 */
@Converter
public class ImageVisibilityConverter implements AttributeConverter<ImageVisibility, String> {

    @Override
    public String convertToDatabaseColumn(ImageVisibility attribute) {
        return attribute == null ? null : attribute.name().toLowerCase(Locale.ROOT);
    }

    @Override
    public ImageVisibility convertToEntityAttribute(String dbData) {
        return dbData == null || dbData.isBlank()
                ? null
                : ImageVisibility.valueOf(dbData.trim().toUpperCase(Locale.ROOT));
    }
}
