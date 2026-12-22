package com.cycads.app.wallora.web;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class WebConfigTest {

    @Test
    void allowsConfiguredOriginsAndChromeExtensionOriginsButRejectsOthers() {
        WebConfig webConfig = new WebConfig(
                new CorsProperties(List.of("http://localhost:17000", "http://localhost:17001")),
                mock(PermissionInterceptor.class));
        CorsConfigurationSource source = webConfig.corsConfigurationSource();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/admin/push");
        request.addHeader("Origin", "chrome-extension://abcdefghijklmnop");

        CorsConfiguration config = source.getCorsConfiguration(request);

        assertThat(config).isNotNull();
        assertThat(config.checkOrigin("chrome-extension://abcdefghijklmnop"))
                .isEqualTo("chrome-extension://abcdefghijklmnop");
        assertThat(config.checkOrigin("http://localhost:17000")).isEqualTo("http://localhost:17000");
        assertThat(config.checkOrigin("http://evil.example")).isNull();
        assertThat(config.getAllowedMethods()).contains("POST", "OPTIONS");
        assertThat(config.getAllowedHeaders()).contains("Authorization", "Content-Type");
    }
}
