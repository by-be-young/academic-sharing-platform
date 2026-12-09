package com.asp.scholar.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.asp.commons.security.Identity;
import com.asp.commons.security.IdentityFilter;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ApiSupportTest {

    @Test
    void accountIdComesFromVerifiedRequestAttributeInsteadOfClientHeader() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Account-Id", "forged-account");
        request.setAttribute(IdentityFilter.IDENTITY, new Identity("verified-account", "sample", Set.of(), null));

        assertEquals("verified-account", ApiSupport.accountId(request));
    }
}
