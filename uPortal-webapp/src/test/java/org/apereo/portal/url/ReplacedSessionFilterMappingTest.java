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
package org.apereo.portal.url;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * ReplacedSessionFilter must run before any filter that can start a session, and after corsFilter
 * and ExceptionLoggingFilter (MOD-I439). Otherwise a request with a replaced session id could start
 * a session before the filter sees it, a refused cross-origin request would lose its CORS headers,
 * or a request refused while it runs would be logged as an unhandled error.
 */
public class ReplacedSessionFilterMappingTest {

    /** The filters that may come first: none of them starts a session. */
    private static final Set<String> BEFORE =
            Set.of(
                    "CharacterEncodingFilter",
                    "corsFilter",
                    "webSecurityFilter",
                    "requestParametersFilter",
                    "CAS Authentication Filter",
                    "ExceptionLoggingFilter");

    @Test
    public void runsRightAfterExceptionLoggingAndBeforeTheRest() throws Exception {
        final List<String> order = filterMappingOrder();

        final int at = order.indexOf("replacedSessionFilter");
        assertTrue(at > 0, "replacedSessionFilter is mapped");
        assertEquals("ExceptionLoggingFilter", order.get(at - 1));
        assertTrue(order.indexOf("corsFilter") < at, "corsFilter comes first");
        for (String earlier : order.subList(0, at)) {
            assertTrue(BEFORE.contains(earlier), earlier + " runs before replacedSessionFilter");
        }
    }

    /**
     * SignOutDuringRenderFilter must run directly before urlCanonicalizingFilter, so it wraps both
     * the canonicalization and the render of a portal page, and after ExceptionLoggingFilter, so a
     * sign-out it handles isn't logged as an error and a real failure still is (MOD-I553).
     */
    @Test
    public void signOutDuringRenderRunsJustBeforeUrlCanonicalizing() throws Exception {
        final List<String> order = filterMappingOrder();

        final int at = order.indexOf("signOutDuringRenderFilter");
        assertTrue(at > 0, "signOutDuringRenderFilter is mapped");
        assertEquals(
                "urlCanonicalizingFilter",
                order.get(at + 1),
                "runs directly before urlCanonicalizingFilter");
        assertTrue(
                order.indexOf("ExceptionLoggingFilter") < at, "runs inside ExceptionLoggingFilter");
    }

    /**
     * RequestParametersFilter must run after the encoding is set, because it reads the parameters,
     * and before CAS, ExceptionLoggingFilter and all others, which would log or change its answer.
     */
    @Test
    public void theParametersAreReadFirst() throws Exception {
        assertEquals(
                List.of(
                        "CharacterEncodingFilter",
                        "corsFilter",
                        "webSecurityFilter",
                        "requestParametersFilter"),
                filterMappingOrder().subList(0, 4));
    }

    private static List<String> filterMappingOrder() throws Exception {
        final DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        final Document webXml =
                factory.newDocumentBuilder().parse(new File("src/main/webapp/WEB-INF/web.xml"));
        final NodeList mappings = webXml.getElementsByTagName("filter-mapping");
        final List<String> order = new ArrayList<>();
        for (int i = 0; i < mappings.getLength(); i++) {
            final Element mapping = (Element) mappings.item(i);
            order.add(mapping.getElementsByTagName("filter-name").item(0).getTextContent().trim());
        }
        return order;
    }
}
