package com.cycads.app.wallora.pipeline.domain;

import com.cycads.app.wallora.ingest.spi.IngestStage;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.util.Locale;

/** 入库阶段枚举小写转换，与库内约定一致（见 ImageStatusConverter）。 */
@Converter
public class IngestStageConverter implements AttributeConverter<IngestStage, String> {

    @Override
    public String convertToDatabaseColumn(IngestStage attribute) {
        return attribute == null ? null : attribute.name().toLowerCase(Locale.ROOT);
    }

    @Override
    public IngestStage convertToEntityAttribute(String dbData) {
        return dbData == null || dbData.isBlank()
                ? null
                : IngestStage.valueOf(dbData.trim().toUpperCase(Locale.ROOT));
    }
}
