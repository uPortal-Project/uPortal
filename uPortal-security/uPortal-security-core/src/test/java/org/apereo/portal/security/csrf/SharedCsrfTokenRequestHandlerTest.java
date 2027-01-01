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
package org.apereo.portal.security.csrf;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.DefaultCsrfToken;

public class SharedCsrfTokenRequestHandlerTest {

    private static final int THREADS = 4;

    private final ExecutorService portlets = Executors.newFixedThreadPool(THREADS);

    @AfterEach
    public void stopThreads() {
        portlets.shutdownNow();
    }

    @Test
    public void thePortletsOfAPageGetTheSameNewToken() throws Exception {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final CountDownLatch creating = new CountDownLatch(2);
        final CsrfTokenRequestAttributeHandler attributes = new CsrfTokenRequestAttributeHandler();
        attributes.setCsrfRequestAttributeName("_csrf");
        new SharedCsrfTokenRequestHandler(attributes)
                .handle(request, new MockHttpServletResponse(), () -> newToken(creating));

        final List<Future<String>> reads = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            reads.add(
                    portlets.submit(() -> ((CsrfToken) request.getAttribute("_csrf")).getToken()));
        }

        final Set<String> tokens = new HashSet<>();
        for (Future<String> read : reads) {
            tokens.add(read.get(10, TimeUnit.SECONDS));
        }
        assertEquals(1, tokens.size(), "tokens created");
    }

    @Test
    public void aSubmittedTokenIsReadByTheHandler() {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("_csrf", "submitted");

        assertEquals(
                "submitted",
                new SharedCsrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())
                        .resolveCsrfTokenValue(
                                request, new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "a")));
    }

    /** Creates a token, and first gives a second thread the time to create one too. */
    private static CsrfToken newToken(CountDownLatch creating) {
        creating.countDown();
        try {
            creating.await(500, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", UUID.randomUUID().toString());
    }
}
