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
package org.apereo.portal.rendering;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.apereo.portal.character.stream.CharacterEventReader;
import org.apereo.portal.character.stream.FilteringCharacterEventReader;
import org.apereo.portal.character.stream.events.CharacterDataEventImpl;
import org.apereo.portal.character.stream.events.CharacterEvent;
import org.apereo.portal.character.stream.events.CharacterEventTypes;
import org.apereo.portal.utils.cache.CacheKey;
import org.springframework.security.web.csrf.CsrfToken;

/**
 * Writes the session's CSRF token into the page after the theme cache. The token's text differs
 * from request to request, so a page that had it could not be cached.
 */
public class CsrfTokenIncorporationComponent extends CharacterPipelineComponentWrapper {

    @Override
    public CacheKey getCacheKey(HttpServletRequest request, HttpServletResponse response) {
        return this.wrappedComponent.getCacheKey(request, response);
    }

    @Override
    public PipelineEventReader<CharacterEventReader, CharacterEvent> getEventReader(
            HttpServletRequest request, HttpServletResponse response) {
        final PipelineEventReader<CharacterEventReader, CharacterEvent> page =
                this.wrappedComponent.getEventReader(request, response);
        final Map<String, String> outputProperties = page.getOutputProperties();
        return new PipelineEventReaderImpl<CharacterEventReader, CharacterEvent>(
                new TokenEventReader(page.getEventReader(), request), outputProperties);
    }

    private static final class TokenEventReader extends FilteringCharacterEventReader {
        private final HttpServletRequest request;

        TokenEventReader(CharacterEventReader delegate, HttpServletRequest request) {
            super(delegate);
            this.request = request;
        }

        @Override
        protected CharacterEvent filterEvent(CharacterEvent event, boolean peek) {
            if (event.getEventType() != CharacterEventTypes.CSRF_TOKEN) {
                return event;
            }
            final CsrfToken token = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
            return CharacterDataEventImpl.create(token == null ? "" : token.getToken());
        }
    }
}
