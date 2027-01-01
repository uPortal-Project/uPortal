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
package org.apereo.portal.services;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.SimplePersonAttributes;
import org.apereo.portal.portlets.swapper.IdentitySwapperSecurityContext;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPrincipal;
import org.apereo.portal.security.provider.PersonImpl;
import org.apereo.portal.utils.SourceFailures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class SignInAttributesTest {

    private final PersonAttributeSource dao = mock(PersonAttributeSource.class);
    private final SignInAttributes signInAttributes = new SignInAttributes(dao);
    private final IPerson zoe = new PersonImpl();
    private boolean ldapAnswers;

    @BeforeEach
    public void setUp() {
        zoe.setUserName("zoe");
        when(dao.getPerson("zoe"))
                .thenAnswer(
                        i -> {
                            final Map<String, List<Object>> attributes = new HashMap<>();
                            attributes.put("username", Collections.singletonList("zoe"));
                            attributes.put("mail", Collections.singletonList("zoe@example.org"));
                            if (ldapAnswers) {
                                attributes.put("role", Collections.singletonList("staff"));
                            } else {
                                SourceFailures.add("ldap", new IllegalStateException("refused"));
                            }
                            return new SimplePersonAttributes("zoe", attributes);
                        });
    }

    @Test
    public void getsTheMissingAttributesOnceTheSourceIsBack() {
        signInAttributes.set(zoe);
        zoe.setAttribute("mail", "changed by an extension");
        assertNull(zoe.getAttribute("role"));

        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            signInAttributes.complete(zoe);
            assertEquals(Collections.singleton("ldap"), failures.getSources());
        }
        assertNull(zoe.getAttribute("role"));

        ldapAnswers = true;
        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            signInAttributes.complete(zoe);
            assertTrue(failures.isEmpty());
        }
        assertEquals("staff", zoe.getAttribute("role"));
        assertEquals("changed by an extension", zoe.getAttribute("mail"));
        assertNull(zoe.getAttribute(SignInAttributes.FAILED_SOURCES));
    }

    @Test
    public void doesNotAskAgainIfAllSourcesAnswered() {
        ldapAnswers = true;
        signInAttributes.set(zoe);
        assertEquals("staff", zoe.getAttribute("role"));
        final PersonAttributeSource unused = mock(PersonAttributeSource.class);

        new SignInAttributes(unused).complete(zoe);

        verify(unused, never()).getPerson("zoe");
    }

    /** The session of an administrator who acts as zoe stays as it was at the start. */
    @Test
    public void leavesAnImpersonatedPersonAlone() {
        zoe.setSecurityContext(new IdentitySwapperSecurityContext(mock(IPrincipal.class)));
        signInAttributes.set(zoe);
        final Map<String, List<Object>> before = new HashMap<>(zoe.getAttributeMap());
        ldapAnswers = true;

        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            signInAttributes.complete(zoe);
            assertEquals(Collections.singleton("ldap"), failures.getSources());
        }

        assertEquals(before, zoe.getAttributeMap());
    }
}
