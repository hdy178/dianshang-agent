package com.macro.mall.portal.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class GlobalCorsConfigTest {

    @Test
    void allowsConfiguredOriginsAndRejectsUnknownOrigins() throws Exception {
        var filter = new GlobalCorsConfig(List.of(
                "https://shop.example.com", "https://agent.example.com")).corsFilter();

        MockHttpServletResponse allowed = preflight(filter, "https://shop.example.com");
        assertThat(allowed.getHeader("Access-Control-Allow-Origin"))
                .isEqualTo("https://shop.example.com");
        assertThat(allowed.getHeader("Access-Control-Allow-Credentials")).isEqualTo("true");
        assertThat(allowed.getHeader("Access-Control-Allow-Headers")).contains("source-client");

        MockHttpServletResponse denied = preflight(filter, "https://untrusted.example.com");
        assertThat(denied.getHeader("Access-Control-Allow-Origin")).isNull();
    }

    private static MockHttpServletResponse preflight(
            org.springframework.web.filter.CorsFilter filter, String origin) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("OPTIONS", "/agent/conversations");
        request.addHeader("Origin", origin);
        request.addHeader("Access-Control-Request-Method", "POST");
        request.addHeader(
                "Access-Control-Request-Headers", "Authorization, Content-Type, source-client");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }
}
