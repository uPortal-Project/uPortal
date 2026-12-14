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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.servlet.http.Cookie;
import org.apereo.services.persondir.IPersonAttributeDaoFilter;
import org.apereo.services.persondir.IPersonAttributes;
import org.apereo.services.persondir.support.SimpleUsernameAttributeProvider;
import org.junit.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * The classes copied from person-directory 1.8.16 behave as the originals. Each test runs the same
 * steps on the copy and on the original from the person-directory jar and compares the results. The
 * originals go away when uPortal stops depending on person-directory 1.8.x; delete the comparison
 * then and keep the expected values.
 */
public class CopiedPersonDirectoryClassesTest {

    private static final IPersonAttributeDaoFilter ALL = IPersonAttributeDaoFilter.alwaysChoose();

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

    private static void configure(
            org.apereo.services.persondir.support.web.RequestAttributeSourceFilter filter,
            org.apereo.services.persondir.support.IAdditionalDescriptors d) {
        filter.setAdditionalDescriptors(d);
        filter.setUsernameAttribute("remoteUser");
        filter.setRemoteUserAttribute("remoteUser");
        filter.setServerNameAttribute("serverName");
        filter.setProcessingPosition(
                org.apereo.services.persondir.support.web.RequestAttributeSourceFilter
                        .ProcessingPosition.BOTH);
        filter.setHeaderAttributeMapping(
                mapping("user-agent", "agentDevice", "eppn", "eppn", "affiliation", "affiliation"));
        filter.setHeadersToIgnoreSemicolons(Collections.singleton("user-agent"));
        filter.setCookieAttributeMapping(mapping("campus", "campus"));
        filter.setParameterAttributeMapping(mapping("lang", "locale"));
        filter.setRequestAttributeMapping(mapping("Shib-Identity-Provider", "idp"));
    }

    @Test
    public void filterSetsTheSameAttributesAsTheOriginal() throws Exception {
        final AdditionalDescriptors copy = new AdditionalDescriptors();
        final RequestAttributeSourceFilter copyFilter = new RequestAttributeSourceFilter();
        configure(copyFilter, copy);
        copyFilter.doFilter(request(), new MockHttpServletResponse(), new MockFilterChain());

        final org.apereo.services.persondir.support.AdditionalDescriptors original =
                new org.apereo.services.persondir.support.AdditionalDescriptors();
        final org.apereo.services.persondir.support.web.RequestAttributeSourceFilter
                originalFilter =
                        new org.apereo.services.persondir.support.web
                                .RequestAttributeSourceFilter();
        configure(originalFilter, original);
        originalFilter.doFilter(request(), new MockHttpServletResponse(), new MockFilterChain());

        assertEquals("student", copy.getName());
        assertEquals(
                Arrays.asList("student@example.edu", "sam@example.edu"),
                copy.getAttributeValues("eppn"));
        assertEquals(
                Collections.singletonList("Mozilla/5.0 (X11; Linux x86_64)"),
                copy.getAttributeValues("agentDevice"));
        assertEquals("portal.example.edu", copy.getAttributeValue("serverName"));
        assertEquals("north", copy.getAttributeValue("campus"));
        assertEquals("fr", copy.getAttributeValue("locale"));
        assertEquals("https://idp.example.edu/idp", copy.getAttributeValue("idp"));

        assertEquals(original.getName(), copy.getName());
        assertEquals(original.getAttributes(), copy.getAttributes());
    }

    /** With clearExistingAttributes, the filter replaces what the descriptors held. */
    @Test
    public void filterClearsExistingAttributesLikeTheOriginal() throws Exception {
        final Map<String, List<Object>> old =
                Collections.singletonMap("stale", Collections.<Object>singletonList("x"));

        final AdditionalDescriptors copy = new AdditionalDescriptors();
        copy.addAttributes(old);
        final RequestAttributeSourceFilter copyFilter = new RequestAttributeSourceFilter();
        configure(copyFilter, copy);
        copyFilter.setClearExistingAttributes(true);
        copyFilter.doFilter(request(), new MockHttpServletResponse(), new MockFilterChain());

        final org.apereo.services.persondir.support.AdditionalDescriptors original =
                new org.apereo.services.persondir.support.AdditionalDescriptors();
        original.addAttributes(old);
        final org.apereo.services.persondir.support.web.RequestAttributeSourceFilter
                originalFilter =
                        new org.apereo.services.persondir.support.web
                                .RequestAttributeSourceFilter();
        configure(originalFilter, original);
        originalFilter.setClearExistingAttributes(true);
        originalFilter.doFilter(request(), new MockHttpServletResponse(), new MockFilterChain());

        assertNull(copy.getAttributeValues("stale"));
        assertEquals("north", copy.getAttributeValue("campus"));
        assertEquals(original.getAttributes(), copy.getAttributes());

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
     * one, read by the DAO for the current user only.
     */
    @Test
    public void daoReturnsTheSameAttributesAsTheOriginal() {
        final MediatingAdditionalDescriptors copy = new MediatingAdditionalDescriptors();
        final AdditionalDescriptors copySession = new AdditionalDescriptors();
        final AdditionalDescriptors copyRequest = new AdditionalDescriptors();
        copy.setDelegateDescriptors(
                Arrays.<IAdditionalDescriptors>asList(copySession, copyRequest));
        final AdditionalDescriptorsPersonAttributeDao copyDao =
                new AdditionalDescriptorsPersonAttributeDao();
        copyDao.setDescriptors(copy);
        copyDao.setUsernameAttributeProvider(new SimpleUsernameAttributeProvider("username"));
        copyDao.setCurrentUserProvider(() -> "student");

        final org.apereo.services.persondir.support.MediatingAdditionalDescriptors original =
                new org.apereo.services.persondir.support.MediatingAdditionalDescriptors();
        final org.apereo.services.persondir.support.AdditionalDescriptors originalSession =
                new org.apereo.services.persondir.support.AdditionalDescriptors();
        original.setDelegateDescriptors(
                Arrays.<org.apereo.services.persondir.support.IAdditionalDescriptors>asList(
                        originalSession,
                        new org.apereo.services.persondir.support.AdditionalDescriptors()));
        final org.apereo.services.persondir.support.AdditionalDescriptorsPersonAttributeDao
                originalDao =
                        new org.apereo.services.persondir.support
                                .AdditionalDescriptorsPersonAttributeDao();
        originalDao.setDescriptors(original);
        originalDao.setUsernameAttributeProvider(new SimpleUsernameAttributeProvider("username"));
        originalDao.setCurrentUserProvider(() -> "student");

        final Map<String, List<Object>> attributes = new HashMap<>();
        attributes.put("agentDevice", Collections.<Object>singletonList("Mozilla/5.0"));
        attributes.put("affiliation", Arrays.<Object>asList("member", "student"));
        copy.addAttributes(attributes);
        original.addAttributes(attributes);

        // No name set: the DAO falls back to the current user.
        final IPersonAttributes person = copyDao.getPerson("student", ALL);
        assertEquals("student", person.getName());
        assertEquals("Mozilla/5.0", person.getAttributeValue("agentDevice"));
        assertEquals(originalDao.getPerson("student", ALL), person);
        assertEquals(originalDao.getPerson("student", ALL).getAttributes(), person.getAttributes());

        // Another user gets nothing from this session.
        assertNull(copyDao.getPerson("staff", ALL));
        assertNull(originalDao.getPerson("staff", ALL));

        // Clearing the request-scoped bean keeps what the session-scoped one holds.
        copyRequest.setAttributes(new HashMap<>());
        assertEquals(
                "Mozilla/5.0", copyDao.getPerson("student", ALL).getAttributeValue("agentDevice"));
        assertEquals(originalSession.getAttributes(), copySession.getAttributes());

        assertEquals(
                originalDao.getAvailableQueryAttributes(ALL),
                copyDao.getAvailableQueryAttributes(ALL));
        assertEquals(
                new HashSet<>(Collections.singleton("username")),
                copyDao.getAvailableQueryAttributes(ALL));
    }

    @Test
    public void descriptorsEditLikeTheOriginal() {
        final AdditionalDescriptors copy = new AdditionalDescriptors();
        final org.apereo.services.persondir.support.AdditionalDescriptors original =
                new org.apereo.services.persondir.support.AdditionalDescriptors();
        final List<Object> values = Arrays.<Object>asList("a", "b");

        assertSame(null, copy.setAttributeValues("x", values));
        original.setAttributeValues("x", values);
        assertEquals(values, copy.setAttributeValues("x", Collections.<Object>singletonList("c")));
        original.setAttributeValues("x", Collections.<Object>singletonList("c"));
        copy.setName("n");
        original.setName("n");
        assertEquals(original.getAttributes(), copy.getAttributes());
        assertEquals(original.removeAttribute("x"), copy.removeAttribute("x"));
        assertEquals(original.getAttributes(), copy.getAttributes());
        assertEquals(
                original.toString().replace("org.apereo.services.persondir.support.", ""),
                copy.toString().replace("org.apereo.portal.persondir.support.", ""));
    }

    /**
     * The one intended difference: a null list of values removes the attribute. The original put
     * the null into a ConcurrentHashMap and threw.
     */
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

        final org.apereo.services.persondir.support.AdditionalDescriptors original =
                new org.apereo.services.persondir.support.AdditionalDescriptors();
        assertThrows(NullPointerException.class, () -> original.setAttributeValues("x", null));
    }
}
