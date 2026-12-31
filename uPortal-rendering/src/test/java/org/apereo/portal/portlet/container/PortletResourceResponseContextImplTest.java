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
package org.apereo.portal.portlet.container;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

import java.util.Locale;
import org.apereo.portal.portlet.rendering.PortletResourceOutputHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * P5-d: the resource response parses the Content-Type and Content-Language headers a portlet sets
 * with HttpCore 5. The expected calls are what HttpCore 4 gave for the same values.
 */
public class PortletResourceResponseContextImplTest {

    private PortletResourceResponseContextImpl context;
    private PortletResourceOutputHandler output;

    @BeforeEach
    public void setUp() {
        // The constructor needs a whole portlet request. These tests need only the header parsing.
        context =
                mock(
                        PortletResourceResponseContextImpl.class,
                        withSettings().defaultAnswer(Answers.CALLS_REAL_METHODS));
        output = mock(PortletResourceOutputHandler.class);
        ReflectionTestUtils.setField(context, "portletResourceOutputHandler", output);
    }

    @Test
    public void contentTypeWithCharset() {
        assertTrue(context.handleResourceHeader("Content-Type", "TEXT/HTML;Charset=utf-8"));
        verify(output).setContentType("TEXT/HTML");
        verify(output).setCharacterEncoding("UTF-8");
    }

    @Test
    public void contentTypeWithQuotedCharsetAndOtherParameters() {
        assertTrue(
                context.handleResourceHeader(
                        "Content-Type", "image/png; foo=bar; charset=\"iso-8859-1\""));
        verify(output).setContentType("image/png");
        verify(output).setCharacterEncoding("ISO-8859-1");
    }

    @Test
    public void contentTypeWithoutCharset() {
        assertTrue(context.handleResourceHeader("Content-Type", "multipart/form-data; boundary=a"));
        verify(output).setContentType("multipart/form-data");
        verify(output, never()).setCharacterEncoding(any());
    }

    @Test
    public void contentTypeWithAnUnknownCharset() {
        assertThrows(
                java.nio.charset.UnsupportedCharsetException.class,
                () -> context.handleResourceHeader("Content-Type", "text/plain; charset=bogus-x"));
    }

    /**
     * The locale comes from the value after "=" in the header's first element. A plain language tag
     * has none, so the locale is set to null. HttpCore 4 did the same.
     */
    @Test
    public void contentLanguage() {
        assertTrue(context.handleResourceHeader("Content-Language", "en-US, fr"));
        verify(output).setLocale(null);
        assertTrue(context.handleResourceHeader("Content-Language", "lang=fr_CA"));
        verify(output).setLocale(Locale.CANADA_FRENCH);
    }

    @Test
    public void emptyContentLanguageIsLeftToTheCaller() {
        assertFalse(context.handleResourceHeader("Content-Language", ""));
        verify(output, never()).setLocale(any());
    }
}
