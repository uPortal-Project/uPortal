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
package org.apereo.portal.rendering.xslt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.StringReader;
import java.util.List;
import java.util.Map;
import javax.xml.transform.Transformer;
import javax.xml.transform.dom.DOMResult;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamSource;
import org.apereo.portal.url.IPortalUrlBuilder;
import org.apereo.portal.url.IPortletUrlBuilder;
import org.apereo.portal.url.xml.XsltPortalUrlProvider;
import org.apereo.portal.utils.cache.resource.TemplatesBuilder;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.ClassRelativeResourceLoader;
import org.springframework.mock.web.MockHttpServletRequest;

/** The JSON of /api/v1/dlm/layout.json, from a user's layout through both of its stylesheets. */
public class LayoutJsonV1StylesheetTest {
    private static final String STRUCTURE = "/layout/structure/columns/columns-js.xsl";
    private static final String THEME = "/layout/theme/json/json.xsl";

    private static final String HIDDEN = "<parameter name='hideFromMobile' value='true'/>";

    @Test
    public void tabsHaveThePortletsOfTheirColumns() throws Exception {
        final JsonNode layout =
                render(
                        tab(
                                        "t1",
                                        "Say \"hi\" \\ é",
                                        column(channel("n1", "one", "") + channel("n2", "two", ""))
                                                + column(
                                                        "<folder ID='f' type='regular' hidden='false'"
                                                                + " name='Row'>"
                                                                + channel("n3", "three", "")
                                                                + "</folder>"))
                                + tab("t2", "Empty", "")
                                + tab("t3", "Empty column", column("")),
                        "false");

        assertEquals("student", layout.path("user").asText());
        assertEquals("en_US", layout.path("locale").asText());
        final JsonNode folders = layout.path("layout").path("folders");
        assertEquals(List.of("t1", "t2", "t3"), folders.findValuesAsText("id"));
        assertEquals("Say \"hi\" \\ é", folders.path(0).path("title").asText());
        assertEquals(List.of("one", "two", "three"), fnames(folders.path(0)));
        assertEquals(List.of(), fnames(folders.path(1)));
        assertEquals(List.of(), fnames(folders.path(2)));
    }

    @Test
    public void aPortletHasFiveFields() throws Exception {
        final JsonNode layout =
                render(
                        tab(
                                "t1",
                                "Tab",
                                column(
                                        channel("n1", "one", "")
                                                + channel(
                                                        "n2",
                                                        "two",
                                                        "<parameter name='mobileIconUrl'"
                                                                + " value='/icons/two.png'/>"))),
                        "false");

        final JsonNode portlets = layout.path("layout").path("folders").path(0).path("portlets");
        final Map<String, String> expected =
                Map.of(
                        "fname", "one",
                        "title", "The \"one\"",
                        "url", "/uPortal/p/n1",
                        "description", "About \"one\"\nin two lines",
                        "iconUrl", "/uPortal/media/skins/icons/mobile/default.png");
        assertEquals(expected, new ObjectMapper().convertValue(portlets.path(0), Map.class));
        assertEquals("/icons/two.png", portlets.path(1).path("iconUrl").asText());
    }

    @Test
    public void quotesAndBackslashesAreEscaped() throws Exception {
        final JsonNode layout =
                render(
                        tab(
                                "t1",
                                "Tab",
                                channel(
                                        "n1",
                                        "one",
                                        "<parameter name='mobileIconUrl'"
                                                + " value='/i?a=&quot;b&quot;\\c'/>")),
                        "false",
                        "EXAMPLE\\sam \"s\"");

        assertEquals("EXAMPLE\\sam \"s\"", layout.path("user").asText());
        assertEquals("/i?a=\"b\"\\c", layout.findValue("iconUrl").asText());
    }

    @Test
    public void headerAndFooterAreApart() throws Exception {
        final JsonNode layout =
                render(
                                "<folder ID='h' type='header' hidden='false' name='Header'>"
                                        + column(
                                                channel("n1", "one", "")
                                                        + channel("n2", "x", HIDDEN))
                                        + "</folder>"
                                        + "<folder ID='f1' type='footer' hidden='false' name='Footer'>"
                                        + channel("n3", "two", "")
                                        + "</folder>"
                                        + "<folder ID='f2' type='footer' hidden='false' name='Footer'>"
                                        + channel("n4", "three", "")
                                        + "</folder>"
                                        + "<folder ID='r' type='page-top' hidden='false' name='Top'>"
                                        + channel("n5", "four", "")
                                        + "</folder>",
                                "false")
                        .path("layout");

        assertEquals(List.of("one"), fnames(layout.path("header")));
        assertEquals(List.of("two", "three"), fnames(layout.path("footer")));
        assertEquals(0, layout.path("folders").size());
    }

    @Test
    public void aHiddenPortletStaysOut() throws Exception {
        final JsonNode layout =
                render(
                        tab(
                                "t1",
                                "Tab",
                                column(
                                        channel("n1", "first", HIDDEN)
                                                + channel("n2", "one", "")
                                                + channel("n3", "two", "")
                                                + channel("n4", "last", HIDDEN))),
                        "false");

        assertEquals(List.of("one", "two"), fnames(layout.path("layout").path("folders").path(0)));
    }

    @Test
    public void aPortletThatBlocksImpersonationStaysOutOfIt() throws Exception {
        final String tab =
                tab(
                        "t1",
                        "Tab",
                        column(
                                channel("n1", "one", "")
                                        + channel(
                                                "n2",
                                                "private",
                                                "<parameter name='blockImpersonation'"
                                                        + " value='true'/>")));

        assertEquals(
                List.of("one", "private"),
                fnames(render(tab, "false").path("layout").path("folders").path(0)));
        assertEquals(
                List.of("one"), fnames(render(tab, "true").path("layout").path("folders").path(0)));
    }

    private static List<String> fnames(JsonNode parent) {
        return parent.path("portlets").findValuesAsText("fname");
    }

    private static String tab(String id, String name, String content) {
        return "<folder ID='"
                + id
                + "' type='regular' hidden='false' name='"
                + name
                + "' tabGroup='DEFAULT_TABGROUP'>"
                + content
                + "</folder>";
    }

    private static String column(String content) {
        return "<folder ID='c' type='regular' hidden='false' name='Column'>"
                + content
                + "</folder>";
    }

    private static String channel(String id, String fname, String parameters) {
        return String.format(
                "<channel ID='%s' fname='%s' title='The \"%s\"'"
                        + " description='About \"%s\"&#10;in two lines'>%s</channel>",
                id, fname, fname, fname, parameters);
    }

    private static JsonNode render(String folders, String impersonating) throws Exception {
        return render(folders, impersonating, "student");
    }

    private static JsonNode render(String folders, String impersonating, String user)
            throws Exception {
        final Transformer structure = transformer(STRUCTURE);
        structure.setParameter("userImpersonating", impersonating);
        final DOMResult structured = new DOMResult();
        structure.transform(
                new StreamSource(
                        new StringReader(
                                "<layout><folder ID='root' type='root' hidden='false'>"
                                        + folders
                                        + "</folder></layout>")),
                structured);

        final Transformer theme = transformer(THEME);
        theme.setParameter("CONTEXT_PATH", "/uPortal");
        theme.setParameter("USER_ID", user);
        theme.setParameter("USER_LANG", "en_US");
        theme.setParameter("CURRENT_REQUEST", new MockHttpServletRequest());
        theme.setParameter(XsltPortalUrlProvider.XSLT_PORTAL_URL_PROVIDER, urlProvider());
        final DOMResult themed = new DOMResult();
        theme.transform(new DOMSource(structured.getNode()), themed);
        return new ObjectMapper().readTree(themed.getNode().getFirstChild().getTextContent());
    }

    private static Transformer transformer(String file) throws Exception {
        final TemplatesBuilder builder = new TemplatesBuilder();
        builder.setResourceLoader(
                new ClassRelativeResourceLoader(LayoutJsonV1StylesheetTest.class));
        return builder.loadResource(new ClassPathResource(file))
                .getLoadedResource()
                .newTransformer();
    }

    /** Gives each portlet an address with the id of its node. */
    private static XsltPortalUrlProvider urlProvider() {
        final XsltPortalUrlProvider provider = mock(XsltPortalUrlProvider.class);
        when(provider.getPortalUrlBuilder(any(), anyString(), anyString(), anyString()))
                .thenAnswer(
                        call -> {
                            final IPortalUrlBuilder builder = mock(IPortalUrlBuilder.class);
                            when(builder.getUrlString())
                                    .thenReturn("/uPortal/p/" + call.getArgument(2));
                            return builder;
                        });
        when(provider.getPortletUrlBuilder(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(mock(IPortletUrlBuilder.class));
        return provider;
    }
}
