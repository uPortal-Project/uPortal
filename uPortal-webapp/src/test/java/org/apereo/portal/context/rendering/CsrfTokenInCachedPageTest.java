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
package org.apereo.portal.context.rendering;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apereo.portal.character.stream.CharacterEventBufferReader;
import org.apereo.portal.character.stream.CharacterEventReader;
import org.apereo.portal.character.stream.events.CharacterDataEvent;
import org.apereo.portal.character.stream.events.CharacterDataEventImpl;
import org.apereo.portal.character.stream.events.CharacterEvent;
import org.apereo.portal.rendering.CharacterPipelineComponent;
import org.apereo.portal.rendering.CsrfTokenIncorporationComponent;
import org.apereo.portal.rendering.CsrfTokenPlaceholderEventSource;
import org.apereo.portal.rendering.PipelineEventReaderImpl;
import org.apereo.portal.rendering.xslt.StaticTransformerConfigurationSource;
import org.apereo.portal.spring.spel.IPortalSpELService;
import org.junit.jupiter.api.Test;
import org.springframework.expression.Expression;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.springframework.web.context.request.WebRequest;

/**
 * The page of a session is cached although the text of its CSRF token differs from request to
 * request.
 */
public class CsrfTokenInCachedPageTest {

    private static final String META = "<meta name=\"_csrf\" content=\"%s\"/>";

    private final MockHttpServletResponse response = new MockHttpServletResponse();

    /** What an expression of the theme's parameters finds under {@code request}. */
    public static final class Root {
        private final WebRequest request;

        Root(WebRequest request) {
            this.request = request;
        }

        public WebRequest getRequest() {
            return request;
        }
    }

    private static StaticTransformerConfigurationSource themeParameters() {
        final IPortalSpELService expressions = mock(IPortalSpELService.class);
        when(expressions.parseExpression(anyString()))
                .thenAnswer(
                        call ->
                                new SpelExpressionParser()
                                        .parseExpression((String) call.getArgument(0)));
        when(expressions.getValue(any(Expression.class), any(WebRequest.class)))
                .thenAnswer(
                        call -> {
                            final Expression expression = call.getArgument(0);
                            if (!expression.getExpressionString().contains("csrf")) {
                                return null; // needs beans of the portal
                            }
                            return expression.getValue(
                                    new StandardEvaluationContext(new Root(call.getArgument(1))));
                        });
        final StaticTransformerConfigurationSource source =
                (StaticTransformerConfigurationSource)
                        new RenderingPipelineConfiguration()
                                .getStaticTransformerConfigurationSourceForTheme();
        source.setPortalSpELService(expressions);
        source.init();
        return source;
    }

    private static MockHttpServletRequest requestWith(String token) {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        if (token != null) {
            request.setAttribute(
                    CsrfToken.class.getName(),
                    new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", token));
        }
        return request;
    }

    @Test
    public void theTokenIsNotPartOfTheCacheKey() {
        final StaticTransformerConfigurationSource theme = themeParameters();

        assertEquals(
                theme.getCacheKey(requestWith("one"), response),
                theme.getCacheKey(requestWith("two"), response));
        assertNotEquals(
                theme.getCacheKey(requestWith("one"), response),
                theme.getCacheKey(requestWith(null), response),
                "a page without the meta tags has a key of its own");
        assertNull(theme.getParameters(requestWith(null), response).get("CSRF_TOKEN"));
    }

    @Test
    public void eachRequestGetsItsOwnTokenInTheCachedPage() {
        final String placeholder =
                (String)
                        themeParameters()
                                .getParameters(requestWith("one"), response)
                                .get("CSRF_TOKEN");
        final List<CharacterEvent> cached = chunk(String.format(META, placeholder));
        final CharacterPipelineComponent cache = mock(CharacterPipelineComponent.class);
        when(cache.getEventReader(any(), any()))
                .thenAnswer(
                        call ->
                                new PipelineEventReaderImpl<CharacterEventReader, CharacterEvent>(
                                        new CharacterEventBufferReader(cached.listIterator()),
                                        Collections.emptyMap()));
        final CsrfTokenIncorporationComponent component = new CsrfTokenIncorporationComponent();
        component.setWrappedComponent(cache);

        assertEquals(String.format(META, "one"), text(component, requestWith("one")));
        assertEquals(String.format(META, "two"), text(component, requestWith("two")));
    }

    @Test
    public void onlyThePlaceholderOfTheThemeIsReplaced() {
        final String placeholder = CsrfTokenPlaceholderEventSource.PLACEHOLDER;
        assertTrue(placeholder.matches("\\{up-csrf-token-[0-9a-f-]{36}\\}"), placeholder);

        final String link = "<a href=\"https://example.org/?a={up-csrf-token}\">";

        assertEquals(1, chunk(link).size());
    }

    /** Splits the text at the placeholder, as the serializer of the theme does. */
    private static List<CharacterEvent> chunk(String text) {
        final List<CharacterEvent> events = new ArrayList<>();
        final Matcher matcher =
                Pattern.compile(Pattern.quote(CsrfTokenPlaceholderEventSource.PLACEHOLDER))
                        .matcher(text);
        int end = 0;
        while (matcher.find()) {
            events.add(CharacterDataEventImpl.create(text.substring(end, matcher.start())));
            new CsrfTokenPlaceholderEventSource().generateCharacterEvents(null, matcher, events);
            end = matcher.end();
        }
        events.add(CharacterDataEventImpl.create(text.substring(end)));
        return events;
    }

    private String text(CsrfTokenIncorporationComponent component, HttpServletRequest request) {
        final StringBuilder text = new StringBuilder();
        final CharacterEventReader reader =
                component.getEventReader(request, response).getEventReader();
        while (reader.hasNext()) {
            text.append(((CharacterDataEvent) reader.next()).getData());
        }
        return text.toString();
    }
}
