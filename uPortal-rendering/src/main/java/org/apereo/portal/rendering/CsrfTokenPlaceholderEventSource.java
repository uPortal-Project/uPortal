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
import java.util.Collection;
import java.util.UUID;
import java.util.regex.MatchResult;
import org.apereo.portal.character.stream.BasePlaceholderEventSource;
import org.apereo.portal.character.stream.events.CharacterEvent;
import org.apereo.portal.character.stream.events.CsrfTokenPlaceholderEvent;

/** Finds the text that the theme writes in place of the session's CSRF token. */
public class CsrfTokenPlaceholderEventSource extends BasePlaceholderEventSource {

    /**
     * The value of the theme's {@code CSRF_TOKEN} parameter. It is another one after each start, so
     * that only the theme can write it. Text from elsewhere in the page, such as the URL of a
     * portlet's publisher, never has it. The cache of the pages has an event in its place.
     */
    public static final String PLACEHOLDER = "{up-csrf-token-" + UUID.randomUUID() + "}";

    @Override
    public void generateCharacterEvents(
            HttpServletRequest servletRequest,
            MatchResult matchResult,
            Collection<CharacterEvent> eventBuffer) {
        eventBuffer.add(CsrfTokenPlaceholderEvent.INSTANCE);
    }
}
