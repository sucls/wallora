package com.cycads.app.wallora.pipeline.service.checks;

import com.cycads.app.wallora.pipeline.service.IngestProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** 文件大小：字节数超出 [最小, 最大] 拒绝；默认值取 wallora.ingest.min/max-file-bytes。 */
@Component
@Order(5)
@RequiredArgsConstructor
public class FileSizeCheck implements IngestCheck {

    private final IngestProperties properties;

    @Override
    public CheckDefinition definition() {
        return new CheckDefinition("file-size", "文件大小",
                "字节数超出 [最小, 最大] 拒绝；防无效小图与超大原图撑爆存储",
                false, true,
                List.of(
                        new ParamDef("min-bytes", "long", properties.minFileBytes(), 0, null),
                        new ParamDef("max-bytes", "long", properties.maxFileBytes(), 1, null)));
    }

    @Override
    public String check(CheckContext context, Map<String, Object> params) {
        long min = Params.toLong(params, "min-bytes", properties.minFileBytes());
        long max = Params.toLong(params, "max-bytes", properties.maxFileBytes());
        long size = context.asset().bytes() == null ? 0 : context.asset().bytes().length;
        if (size < min) {
            return "文件过小: " + size + " 字节 < " + min + " 字节";
        }
        if (size > max) {
            return "文件过大: " + size + " 字节 > " + max + " 字节";
        }
        return null;
    }
}
