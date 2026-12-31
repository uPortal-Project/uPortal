/**
 * Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright ownership. Apereo
 * licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
 * this file except in compliance with the License. You may obtain a copy of the License at the
 * following location:
 *
 * <p>
 *
 * <p>http://www.apache.org/licenses/LICENSE-2.0
 *
 * <p>
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apereo.portal.security.oauth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Base64;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.soffit.service.AbstractJwtService;
import org.apereo.portal.soffit.service.JwtSignatureAlgorithmFactory;
import org.apereo.portal.url.IAuthUrlCustomizer;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributes;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

public class IdTokenFactoryTest {
    private static final String ISSUER = "/uPortal";

    /**
     * The audience of the ID token is one JSON string, as in uPortal 5. A client that reads the
     * claim as a string fails on an array with one element.
     */
    @Test
    public void testAudienceIsAString() throws Exception {
        final IdTokenFactory idTokenFactory = newIdTokenFactory();
        final String jwt;
        try (MockedStatic<GroupService> groupService = mockStatic(GroupService.class)) {
            jwt = idTokenFactory.createUserInfo(mock(HttpServletRequest.class), "student");
        }

        final JsonNode claims =
                new ObjectMapper().readTree(Base64.getUrlDecoder().decode(jwt.split("\\.")[1]));
        assertEquals("\"" + ISSUER + "\"", claims.get("aud").toString());
        assertEquals(ISSUER, claims.get("iss").asText());
        assertEquals("student", claims.get("sub").asText());
    }

    private static IdTokenFactory newIdTokenFactory() {
        final JwtSignatureAlgorithmFactory algorithmFactory = new JwtSignatureAlgorithmFactory();
        ReflectionTestUtils.setField(
                algorithmFactory,
                "algorithmStr",
                JwtSignatureAlgorithmFactory.SIGNATURE_ALGORITHM_DEFAULT);
        algorithmFactory.init();

        final IPersonAttributeDao personAttributeDao = mock(IPersonAttributeDao.class);
        when(personAttributeDao.getPerson(anyString(), any()))
                .thenReturn(mock(IPersonAttributes.class));
        final IAuthUrlCustomizer issuerUrlCustomizer = mock(IAuthUrlCustomizer.class);
        when(issuerUrlCustomizer.customizeUrl(any(), anyString()))
                .thenAnswer(invocation -> invocation.getArgument(1));

        final IdTokenFactory idTokenFactory = new IdTokenFactory();
        ReflectionTestUtils.setField(idTokenFactory, "issuer", ISSUER);
        ReflectionTestUtils.setField(idTokenFactory, "personAttributeDao", personAttributeDao);
        ReflectionTestUtils.setField(
                idTokenFactory, "signatureKey", AbstractJwtService.DEFAULT_SIGNATURE_KEY);
        ReflectionTestUtils.setField(idTokenFactory, "algorithmFactory", algorithmFactory);
        ReflectionTestUtils.setField(idTokenFactory, "timeoutSeconds", 300L);
        ReflectionTestUtils.setField(idTokenFactory, "groupsWhitelistProperty", "");
        ReflectionTestUtils.setField(idTokenFactory, "customClaimsProperty", "");
        ReflectionTestUtils.setField(idTokenFactory, "issuerUrlCustomizer", issuerUrlCustomizer);
        ReflectionTestUtils.setField(idTokenFactory, "signIns", mock(SignIns.class));
        idTokenFactory.init();
        return idTokenFactory;
    }
}
