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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.function.Supplier;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;

/**
 * Loads a request's deferred CSRF token once, also when several threads ask for it at the same
 * time. The portlets of a page render in threads of their own, and each one that writes an action
 * URL reads the token from the shared request. In a session without a token yet, Spring Security's
 * deferred token could then create one token per thread. The session keeps only one of them, and
 * the portal refuses the others.
 */
public class SharedCsrfTokenRequestHandler implements CsrfTokenRequestHandler {

    private final CsrfTokenRequestHandler handler;

    /**
     * @param handler puts the token on the request and reads it from a submitted one
     */
    public SharedCsrfTokenRequestHandler(CsrfTokenRequestHandler handler) {
        this.handler = handler;
    }

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            Supplier<CsrfToken> deferredCsrfToken) {
        handler.handle(request, response, new SharedToken(deferredCsrfToken));
    }

    @Override
    public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken csrfToken) {
        return handler.resolveCsrfTokenValue(request, csrfToken);
    }

    private static final class SharedToken implements Supplier<CsrfToken> {
        private final Supplier<CsrfToken> deferred;
        private CsrfToken token;

        SharedToken(Supplier<CsrfToken> deferred) {
            this.deferred = deferred;
        }

        @Override
        public synchronized CsrfToken get() {
            if (token == null) {
                token = deferred.get();
            }
            return token;
        }
    }
}
