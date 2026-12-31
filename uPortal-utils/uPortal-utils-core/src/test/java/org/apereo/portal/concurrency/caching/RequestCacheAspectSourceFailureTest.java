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
package org.apereo.portal.concurrency.caching;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;
import org.apereo.portal.url.IPortalRequestUtils;
import org.apereo.portal.utils.SourceFailures;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.Signature;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

public class RequestCacheAspectSourceFailureTest {

    /** Later in the request, the layout store has to know that the answer isn't certain. */
    @Test
    public void aCachedResultComesBackWithItsNote() throws Throwable {
        final IPortalRequestUtils requests = mock(IPortalRequestUtils.class);
        when(requests.getCurrentPortalRequest()).thenReturn(new MockHttpServletRequest());
        final RequestCacheAspect aspect = new RequestCacheAspect();
        aspect.setPortalRequestUtils(requests);
        final RequestCache requestCache = mock(RequestCache.class);
        when(requestCache.keyMask()).thenReturn(new boolean[0]);
        final ProceedingJoinPoint check = mock(ProceedingJoinPoint.class);
        when(check.getSignature()).thenReturn(mock(Signature.class));
        when(check.getArgs()).thenReturn(new Object[] {"zoe"});
        when(check.proceed())
                .thenAnswer(
                        i -> {
                            SourceFailures.add("ldap", new IllegalStateException("refused"));
                            return false;
                        });

        for (int i = 0; i < 2; i++) {
            try (SourceFailures.Recorder failures = SourceFailures.record()) {
                assertEquals(false, aspect.cacheRequest(check, requestCache));
                assertEquals(Collections.singleton("ldap"), failures.getSources());
            }
        }
        verify(check, times(1)).proceed();
    }
}
