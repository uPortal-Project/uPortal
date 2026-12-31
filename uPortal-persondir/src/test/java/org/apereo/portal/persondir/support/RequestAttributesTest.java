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
package org.apereo.portal.persondir.support;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.Cookie;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * The attributes of the request, from the filter to the source that has them for the current user.
 */
public class RequestAttributesTest {

    /** What the filter makes of {@link #request()}. */
    private static final Map<String, List<Object>> ATTRIBUTES = new HashMap<>();

    static {
        ATTRIBUTES.put("remoteUser", Arrays.asList("student"));
        ATTRIBUTES.put("serverName", Arrays.asList("portal.example.edu"));
        ATTRIBUTES.put("agentDevice", Arrays.asList("Mozilla/5.0 (X11; Linux x86_64)"));
        ATTRIBUTES.put("eppn", Arrays.asList("student@example.edu", "sam@example.edu"));
        ATTRIBUTES.put("affiliation", Arrays.asList("member", "student"));
        ATTRIBUTES.put("campus", Arrays.asList("north"));
        ATTRIBUTES.put("locale", Arrays.asList("fr"));
        ATTRIBUTES.put("idp", Arrays.asList("https://idp.example.edu/idp"));
    }

    /** The request uPortal's requestAttributeSourceFilter sees after a Shibboleth or CAS login. */
    private static MockHttpServletRequest request() {
        final MockHttpServletRequest request =
                new MockHttpServletRequest("GET", "/uPortal/f/welcome");
        request.setRemoteUser("student");
        request.setServerName("portal.example.edu");
        request.addHeader("User-Agent", "Mozilla/5.0 (X11; Linux x86_64)");
        request.addHeader("eppn", "student@example.edu;sam@example.edu");
        request.addHeader("affiliation", "member;student");
        request.setCookies(new Cookie("campus", "north"));
        request.addParameter("lang", "fr");
        request.setAttribute("Shib-Identity-Provider", "https://idp.example.edu/idp");
        return request;
    }

    private static Map<String, Set<String>> mapping(String... pairs) {
        final Map<String, Set<String>> result = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            result.put(pairs[i], Collections.singleton(pairs[i + 1]));
        }
        return result;
    }

    /** Configures the copied filter as PersonDirectoryConfiguration does, plus every source. */
    private static void configure(RequestAttributeSourceFilter filter, IAdditionalDescriptors d) {
        filter.setAdditionalDescriptors(d);
        filter.setUsernameAttribute("remoteUser");
        filter.setRemoteUserAttribute("remoteUser");
        filter.setServerNameAttribute("serverName");
        filter.setProcessingPosition(RequestAttributeSourceFilter.ProcessingPosition.BOTH);
        filter.setHeaderAttributeMapping(
                mapping("user-agent", "agentDevice", "eppn", "eppn", "affiliation", "affiliation"));
        filter.setHeadersToIgnoreSemicolons(Collections.singleton("user-agent"));
        filter.setCookieAttributeMapping(mapping("campus", "campus"));
        filter.setParameterAttributeMapping(mapping("lang", "locale"));
        filter.setRequestAttributeMapping(mapping("Shib-Identity-Provider", "idp"));
    }

    @Test
    public void filterSetsTheAttributesOfTheRequest() throws Exception {
        final AdditionalDescriptors copy = new AdditionalDescriptors();
        final RequestAttributeSourceFilter copyFilter = new RequestAttributeSourceFilter();
        configure(copyFilter, copy);
        copyFilter.doFilter(request(), new MockHttpServletResponse(), new MockFilterChain());

        assertEquals("student", copy.getName());
        assertEquals(ATTRIBUTES, copy.getAttributes());
    }

    /** With clearExistingAttributes, the filter replaces what the descriptors held. */
    @Test
    public void filterClearsExistingAttributes() throws Exception {
        final Map<String, List<Object>> old =
                Collections.singletonMap("stale", Collections.<Object>singletonList("x"));

        final AdditionalDescriptors copy = new AdditionalDescriptors();
        copy.addAttributes(old);
        final RequestAttributeSourceFilter copyFilter = new RequestAttributeSourceFilter();
        configure(copyFilter, copy);
        copyFilter.setClearExistingAttributes(true);
        copyFilter.doFilter(request(), new MockHttpServletResponse(), new MockFilterChain());

        assertNull(copy.getAttributeValues("stale"));
        assertEquals(ATTRIBUTES, copy.getAttributes());

        // Without the flag, the filter adds to what was there.
        final AdditionalDescriptors kept = new AdditionalDescriptors();
        kept.addAttributes(old);
        final RequestAttributeSourceFilter keepFilter = new RequestAttributeSourceFilter();
        configure(keepFilter, kept);
        keepFilter.doFilter(request(), new MockHttpServletResponse(), new MockFilterChain());
        assertEquals("x", kept.getAttributeValue("stale"));
    }

    /**
     * The chain uPortal builds: a session-scoped and a request-scoped descriptor behind a mediating
     * one, read for the current user only.
     */
    @Test
    public void onlyTheCurrentUserHasTheAttributes() {
        final MediatingAdditionalDescriptors descriptors = new MediatingAdditionalDescriptors();
        final AdditionalDescriptors ofSession = new AdditionalDescriptors();
        final AdditionalDescriptors ofRequest = new AdditionalDescriptors();
        descriptors.setDelegateDescriptors(List.of(ofSession, ofRequest));
        final PersonManagerCurrentUserProvider currentUser =
                mock(PersonManagerCurrentUserProvider.class);
        when(currentUser.getCurrentUserName()).thenReturn("student");
        final AdditionalDescriptorsPersonAttributeDao source =
                new AdditionalDescriptorsPersonAttributeDao();
        source.setDescriptors(descriptors);
        source.setCurrentUserProvider(currentUser);
        final Map<String, List<Object>> attributes =
                Map.of(
                        "agentDevice", List.of("Mozilla/5.0"),
                        "affiliation", List.of("member", "student"));
        descriptors.addAttributes(attributes);

        // Without a name of their own, the attributes are those of the current user
        assertEquals("student", source.getPerson("student").getName());
        assertEquals(attributes, source.getPerson("student").getAttributes());
        assertNull(source.getPerson("staff"));

        // Clearing the request-scoped bean keeps what the session-scoped one holds
        ofRequest.setAttributes(new HashMap<>());
        assertEquals(attributes, source.getPerson("student").getAttributes());

        descriptors.setName("staff");
        assertNull(source.getPerson("student"));
    }

    @Test
    public void valuesCanBeReplacedAndRemoved() {
        final AdditionalDescriptors descriptors = new AdditionalDescriptors();
        assertNull(descriptors.setAttributeValues("x", List.of("a", "b")));
        assertEquals(List.of("a", "b"), descriptors.setAttributeValues("x", List.of("c")));
        assertEquals(Map.of("x", List.of("c")), descriptors.getAttributes());
        assertEquals(List.of("c"), descriptors.removeAttribute("x"));
        assertEquals(Map.of(), descriptors.getAttributes());
    }

    @Test
    public void nullValuesRemoveTheAttribute() {
        final AdditionalDescriptors copy = new AdditionalDescriptors();
        copy.setAttributeValues("x", Collections.<Object>singletonList("a"));
        copy.setAttributeValues("y", Collections.<Object>singletonList("b"));
        assertEquals(Collections.<Object>singletonList("a"), copy.setAttributeValues("x", null));
        copy.addAttributes(Collections.<String, List<Object>>singletonMap("y", null));
        assertEquals(Collections.emptyMap(), copy.getAttributes());
        copy.setAttributes(Collections.<String, List<Object>>singletonMap("z", null));
        assertEquals(Collections.emptyMap(), copy.getAttributes());
    }
}
