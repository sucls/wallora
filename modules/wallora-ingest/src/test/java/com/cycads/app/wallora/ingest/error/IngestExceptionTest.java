package com.cycads.app.wallora.ingest.error;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class IngestExceptionTest {

    @Test
    void illegalArgumentBuildsBusinessExceptionWithModuleCodeAndDetail() {
        BusinessException e = IngestException.illegalArgument("分页游标非法（应为页码/偏移量）", "abc");
        assertThat(e.errorCode()).isEqualTo(ErrorCode.INGEST_BAD_REQUEST);
        assertThat(e.errorCode().httpStatus()).isEqualTo(400);
        assertThat(e.getMessage()).isEqualTo("分页游标非法（应为页码/偏移量）: abc");
    }

    @Test
    void illegalArgumentKeepsCause() {
        IllegalArgumentException cause = new IllegalArgumentException("bad json");
        BusinessException e = IngestException.illegalArgument("配置不合法", cause);
        assertThat(e.errorCode()).isEqualTo(ErrorCode.INGEST_BAD_REQUEST);
        assertThat(e.getCause()).isSameAs(cause);
    }
}
