package com.cycads.app.wallora.common.error;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ErrorFactoryTest {

    @Test
    void formatAppendsSingleDetailWithoutDuplicatingExistingText() {
        assertThat(ErrorFactory.format("分页游标非法（应为页码/偏移量）", "abc"))
                .isEqualTo("分页游标非法（应为页码/偏移量）: abc");
        assertThat(ErrorFactory.format("图源已停用: demo", "demo"))
                .isEqualTo("图源已停用: demo");
    }

    @Test
    void formatReplacesPlaceholdersAndJoinsMultipleArgs() {
        assertThat(ErrorFactory.format("参数 {} 不合法，期望 {}", "page", "正整数"))
                .isEqualTo("参数 page 不合法，期望 正整数");
        assertThat(ErrorFactory.format("宽高不合法", 100, 200))
                .isEqualTo("宽高不合法: 100, 200");
        assertThat(ErrorFactory.format("无参数消息")).isEqualTo("无参数消息");
    }

    @Test
    void ofKeepsErrorCodeMessageAndCause() {
        IllegalStateException cause = new IllegalStateException("boom");
        BusinessException e = ErrorFactory.of(ErrorCode.INGEST_BAD_REQUEST, "解析失败", cause);
        assertThat(e.errorCode()).isEqualTo(ErrorCode.INGEST_BAD_REQUEST);
        assertThat(e.getMessage()).isEqualTo("解析失败");
        assertThat(e.getCause()).isSameAs(cause);
    }
}
