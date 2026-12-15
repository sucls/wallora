package com.cycads.app.wallora.content.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.util.Locale;

/**
 * 枚举与数据库之间的小写转换：库内约定用小写下划线值（如 {@code pending_review}），
 * 与迁移脚本的默认值、check 约束及原生 SQL 保持一致。
 */
@Converter
public class ImageStatusConverter implements AttributeConverter<ImageStatus, String> {

    @Override
    public String convertToDatabaseColumn(ImageStatus attribute) {
        return attribute == null ? null : attribute.name().toLowerCase(Locale.ROOT);
    }

    @Override
    public ImageStatus convertToEntityAttribute(String dbData) {
        return dbData == null || dbData.isBlank()
                ? null
                : ImageStatus.valueOf(dbData.trim().toUpperCase(Locale.ROOT));
    }
}
