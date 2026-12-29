package com.asp.gateway.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/** 验证转发给下游的客户端地址优先取 Nginx 写入的 X-Real-IP，非法值回退对端地址。 */
class ApiGatewayClientAddressTest {
    private MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("172.18.0.5");
        return request;
    }

    @Test void usesRealIpFromTrustedProxy() {
        MockHttpServletRequest request = request();
        request.addHeader("X-Real-IP", "203.0.113.7");
        assertEquals("203.0.113.7", ApiGateway.clientAddress(request));
    }

    @Test void acceptsIpv6RealIp() {
        MockHttpServletRequest request = request();
        request.addHeader("X-Real-IP", "2001:db8::1");
        assertEquals("2001:db8::1", ApiGateway.clientAddress(request));
    }

    @Test void fallsBackToRemoteAddrWhenHeaderMissingOrInvalid() {
        assertEquals("172.18.0.5", ApiGateway.clientAddress(request()));
        for (String invalid : new String[]{"203.0.113.7, 10.0.0.1", "evil.example", "1.2.3.4\r\nX-Inject: 1", "abc"}) {
            MockHttpServletRequest request = request();
            request.addHeader("X-Real-IP", invalid);
            assertEquals("172.18.0.5", ApiGateway.clientAddress(request), invalid);
        }
    }
}