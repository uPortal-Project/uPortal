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
package org.apereo.portal.persondir;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.IdentitySwapperManager;
import org.apereo.portal.url.IPortalRequestUtils;
import org.apereo.portal.utils.SourceFailures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

public class ImpersonationStatusPersonAttributeDaoTest {

    @InjectMocks
    private ImpersonationStatusPersonAttributeDao impersonationStatusPersonAttributeDao;

    @Mock private IPersonManager personManager;

    @Mock private IPerson person;

    @Mock private IdentitySwapperManager identitySwapperManager;

    @Mock private IPortalRequestUtils portalRequestUtils;

    @Mock private HttpServletRequest httpServletRequest;

    private String queryUid = "UserId";

    @BeforeEach
    public void setup() throws Exception {
        MockitoAnnotations.initMocks(this);
        when(portalRequestUtils.getCurrentPortalRequest()).thenReturn(httpServletRequest);
        when(person.getID()).thenReturn(1010);
        when(person.getFullName()).thenReturn("John Doe");
        when(person.getUserName()).thenReturn(queryUid);
        when(personManager.getPerson(httpServletRequest)).thenReturn(person);
        when(identitySwapperManager.isImpersonating(httpServletRequest)).thenReturn(true);
    }

    @Test
    public void theCurrentUserHasTheStatus() {
        final PersonAttributes person = impersonationStatusPersonAttributeDao.getPerson(queryUid);
        assertEquals(queryUid, person.getName());
        assertEquals(Map.of("impersonating", List.of("true")), person.getAttributes());
        assertNull(impersonationStatusPersonAttributeDao.getPerson("somebody.else"));
    }

    /** For example at the end of a session, or in a background job */
    @Test
    public void thereIsNoStatusWithoutARequest() {
        when(portalRequestUtils.getCurrentPortalRequest())
                .thenThrow(new IllegalStateException("No request"));

        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            assertNull(impersonationStatusPersonAttributeDao.getPerson(queryUid));
            // What follows from the answer is cached only if there are none
            assertEquals(Collections.emptySet(), failures.getSources());
        }
    }

    @Test
    public void aFaultInARequestCountsAsAFailedSource() {
        final IllegalStateException fault = new IllegalStateException("Broken request");
        when(portalRequestUtils.getCurrentPortalRequest()).thenThrow(fault);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(httpServletRequest));
        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            assertSame(
                    fault,
                    assertThrows(
                            IllegalStateException.class,
                            () -> impersonationStatusPersonAttributeDao.getPerson(queryUid)));
            assertEquals(Collections.singleton("impersonating"), failures.getSources());
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }
}
