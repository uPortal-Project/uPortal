/**
 * Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright ownership. Apereo
 * licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
 * this file except in compliance with the License. You may obtain a copy of the License at the
 * following location:
 *
 * <p>http://www.apache.org/licenses/LICENSE-2.0
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apereo.portal.soffit.security;

import static org.junit.jupiter.api.Assertions.*;

import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;
import org.apereo.portal.soffit.service.AbstractJwtService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Who a Soffit's API takes the user for, given the token of the portal or something else. */
public class SoffitApiPreAuthenticatedProcessingFilterTest {

    private static final String KEY = key('a');

    private SoffitApiPreAuthenticatedProcessingFilter filter;

    @BeforeEach
    public void setUp() {
        filter = new SoffitApiPreAuthenticatedProcessingFilter(KEY);
        filter.setAuthenticationManager(new SoffitApiAuthenticationManager());
        filter.afterPropertiesSet();
    }

    @AfterEach
    public void forgetTheUser() {
        SecurityContextHolder.clearContext();
    }

    private static String key(char letter) {
        final byte[] bytes = new byte[64];
        Arrays.fill(bytes, (byte) letter);
        return Base64.getEncoder().encodeToString(bytes);
    }

    private static JwtBuilder token(String user) {
        return Jwts.builder().subject(user).expiration(in(60));
    }

    private static Date in(int seconds) {
        return new Date(System.currentTimeMillis() + seconds * 1000L);
    }

    private static String signed(JwtBuilder token, String key) {
        return token.signWith(AbstractJwtService.deriveKey(key)).compact();
    }

    /** The user that the API sees for a request with this Authorization header, or null. */
    private Authentication send(String authorization) throws Exception {
        final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/soffit/api/x");
        if (authorization != null) {
            request.addHeader("Authorization", authorization);
        }
        final MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        assertNotNull(chain.getRequest(), "the API decides what a request without a user may do");
        return SecurityContextHolder.getContext().getAuthentication();
    }

    private static List<String> names(Collection<?> authorities) {
        return authorities.stream().map(Object::toString).collect(Collectors.toList());
    }

    @Test
    public void theUserAndTheGroupsComeFromTheToken() throws Exception {
        final Authentication user =
                send(
                        "Bearer "
                                + signed(
                                        token("student")
                                                .claim(
                                                        "groups",
                                                        Arrays.asList("Students", "Everyone")),
                                        KEY));
        assertEquals("student", user.getPrincipal());
        assertEquals(Arrays.asList("Students", "Everyone"), names(user.getAuthorities()));
        assertEquals(true, user.isAuthenticated());
    }

    @Test
    public void aTokenWithoutGroupsGivesNone() throws Exception {
        final Authentication user = send("Bearer " + signed(token("student"), KEY));
        assertEquals("student", user.getPrincipal());
        assertEquals(Collections.emptyList(), names(user.getAuthorities()));
    }

    @Test
    public void aRequestWithoutATokenHasNoUser() throws Exception {
        assertNull(send(null));
    }

    @Test
    public void anotherKindOfAuthorizationIsNoUser() throws Exception {
        assertNull(send("Basic c3R1ZGVudDpzdHVkZW50"));
    }

    @Test
    public void aTokenThatAnotherKeySignedIsNoUser() throws Exception {
        assertNull(send("Bearer " + signed(token("admin"), key('b'))));
    }

    @Test
    public void aTokenWithoutASignatureIsNoUser() throws Exception {
        assertNull(send("Bearer " + token("admin").compact()));
    }

    @Test
    public void aTokenWithAnotherUserPutInIsNoUser() throws Exception {
        final String[] student = signed(token("student"), KEY).split("\\.");
        final String[] admin = signed(token("admin"), key('b')).split("\\.");
        assertNull(send("Bearer " + student[0] + "." + admin[1] + "." + student[2]));
    }

    @Test
    public void anExpiredTokenIsNoUser() throws Exception {
        assertNull(send("Bearer " + signed(token("student").expiration(in(-60)), KEY)));
    }

    @Test
    public void textThatIsNoTokenIsNoUser() throws Exception {
        assertNull(send("Bearer x.y.z"));
        assertNull(send("Bearer "));
    }

    @Test
    public void aTokenWithoutAUserIsNoUser() throws Exception {
        assertNull(send("Bearer " + signed(token(null), KEY)));
    }

    @Test
    public void aKeyThatIsTooShortStopsTheStart() {
        assertThrows(
                IllegalStateException.class,
                () -> new SoffitApiPreAuthenticatedProcessingFilter("c2hvcnQ="));
    }
}
