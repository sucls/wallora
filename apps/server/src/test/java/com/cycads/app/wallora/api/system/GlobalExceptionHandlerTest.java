package com.cycads.app.wallora.api.system;

import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void businessExceptionMapsHttpStatusByErrorCode() {
        ResponseEntity<ApiResponse<Void>> r1 = handler.handleBusiness(new BusinessException(ErrorCode.UNAUTHORIZED));
        assertThat(r1.getStatusCode().value()).isEqualTo(401);
        assertThat(r1.getBody()).isNotNull();
        assertThat(r1.getBody().code()).isEqualTo(40100);

        ResponseEntity<ApiResponse<Void>> r2 = handler.handleBusiness(new BusinessException(ErrorCode.QUOTA_EXCEEDED));
        assertThat(r2.getStatusCode().value()).isEqualTo(429);
        assertThat(r2.getBody().code()).isEqualTo(41001);

        ResponseEntity<ApiResponse<Void>> r3 = handler.handleBusiness(new BusinessException(ErrorCode.FORBIDDEN));
        assertThat(r3.getStatusCode().value()).isEqualTo(403);
    }

    @Test
    void unexpectedExceptionHidesInternals() {
        ResponseEntity<ApiResponse<Void>> r = handler.handleOther(new IllegalStateException("db password=secret"));
        assertThat(r.getStatusCode().value()).isEqualTo(500);
        assertThat(r.getBody()).isNotNull();
        assertThat(r.getBody().code()).isEqualTo(50000);
        assertThat(r.getBody().message()).doesNotContain("secret").doesNotContain("db password");
    }
}
