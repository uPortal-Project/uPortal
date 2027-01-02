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
package org.apereo.portal.portlet.container.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.*;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.apereo.portal.portlet.dao.IPortletCookieDao;
import org.apereo.portal.portlet.om.IPortalCookie;
import org.apereo.portal.portlet.om.IPortletCookie;
import org.apereo.portal.portlet.om.IPortletWindowId;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Tests for {@link PortletCookieServiceImpl}. */
public class PortletCookieServiceImplTest {

    @Mock private HttpServletRequest request;
    @Mock private HttpSession session;
    @Mock private IPortletCookie portletCookie;
    @Mock private SessionOnlyPortletCookieImpl sessionOnlyCookie;

    @BeforeEach
    public void setUp() {
        MockitoAnnotations.initMocks(this);
    }

    /**
     * validates the GetAllPortletCookies by verifying the cookie size generated
     *
     * @author snehit
     */
    @Test
    public void testGetAllPortletCookies() {
        // Arrange
        IPortletWindowId portletWindowId = mock(IPortletWindowId.class);
        Cookie[] servletCookies = {
            new Cookie("cookie1", "value1"), new Cookie("cookie2", "value2")
        };
        when(request.getCookies()).thenReturn(servletCookies);

        IPortalCookie portalCookie = mock(IPortalCookie.class);

        PortletCookieServiceImpl portletCookieService = new PortletCookieServiceImpl();
        PortletCookieServiceImpl portletCookieServiceMock = mock(PortletCookieServiceImpl.class);

        when(request.getSession()).thenReturn(session);
        when(portletCookieServiceMock.getPortalCookie(request)).thenReturn(portalCookie);

        Cookie convertedCookie = new Cookie("convertedCookie", "convertedValue");

        when(portletCookieServiceMock.convertToCookie(any(IPortalCookie.class), anyBoolean()))
                .thenReturn(convertedCookie);

        when(portletCookie.getExpires()).thenReturn(Instant.now().plus(1, ChronoUnit.HOURS));

        Set<IPortletCookie> portletCookies =
                new HashSet<>(Collections.singletonList(portletCookie));
        when(portalCookie.getPortletCookies()).thenReturn(portletCookies);

        Map<String, SessionOnlyPortletCookieImpl> sessionOnlyPortletCookieMap = mock(Map.class);

        when(portletCookieServiceMock.getSessionOnlyPortletCookieMap(request))
                .thenReturn(sessionOnlyPortletCookieMap);

        when(sessionOnlyCookie.getExpires()).thenReturn(Instant.now().plus(1, ChronoUnit.HOURS));
        when(sessionOnlyCookie.toCookie()).thenReturn(new Cookie("sessionCookie", "sessionValue"));
        when(sessionOnlyPortletCookieMap.values())
                .thenReturn(Collections.singletonList(sessionOnlyCookie));

        // Act
        Cookie[] result = portletCookieService.getAllPortletCookies(request, portletWindowId);
        int actualCookieSize = result.length;

        // Assert
        assertNotNull(result);

        Cookie[] expectedCookies = {convertedCookie, sessionOnlyCookie.toCookie()};
        int expectedCookieSize = expectedCookies.length;

        // assert
        assertEquals(expectedCookieSize, actualCookieSize);
    }

    /**
     * Control test invocation of {@link
     * PortletCookieServiceImpl#updatePortalCookie(jakarta.servlet.http.HttpServletRequest,
     * jakarta.servlet.http.HttpServletResponse)}.
     */
    @Test
    public void testUpdatePortletCookieControl() {
        IPortletCookieDao portletCookieDao = mock(IPortletCookieDao.class);

        MockPortalCookie portalCookie = new MockPortalCookie();
        portalCookie.setValue("ABCDEF");
        when(portletCookieDao.createPortalCookie(PortletCookieServiceImpl.DEFAULT_MAX_AGE))
                .thenReturn(portalCookie);
        when(portletCookieDao.updatePortalCookieExpiration(
                        portalCookie, PortletCookieServiceImpl.DEFAULT_MAX_AGE))
                .thenReturn(portalCookie);
        PortletCookieServiceImpl cookieService = new PortletCookieServiceImpl();
        cookieService.setPortletCookieDao(portletCookieDao);

        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        cookieService.updatePortalCookie(request, response);

        Cookie[] cookies = response.getCookies();
        Assertions.assertNotNull(cookies);
        Assertions.assertEquals(1, cookies.length);
        verify(portletCookieDao).createPortalCookie(PortletCookieServiceImpl.DEFAULT_MAX_AGE);
        verify(portletCookieDao)
                .updatePortalCookieExpiration(
                        portalCookie, PortletCookieServiceImpl.DEFAULT_MAX_AGE);
        verifyNoMoreInteractions(portletCookieDao);
    }

    /**
     * Test {@link
     * PortletCookieServiceImpl#getOrCreatePortalCookie(jakarta.servlet.http.HttpServletRequest)}.
     * that results in creating a new PortalCookie.
     */
    @Test
    public void testGetOrCreatePortalCookieCreate() {
        IPortletCookieDao portletCookieDao = mock(IPortletCookieDao.class);

        MockPortalCookie portalCookie = new MockPortalCookie();
        portalCookie.setValue("ABCDEF");
        when(portletCookieDao.createPortalCookie(PortletCookieServiceImpl.DEFAULT_MAX_AGE))
                .thenReturn(portalCookie);
        PortletCookieServiceImpl cookieService = new PortletCookieServiceImpl();
        cookieService.setPortletCookieDao(portletCookieDao);

        MockHttpServletRequest request = new MockHttpServletRequest();
        cookieService.getOrCreatePortalCookie(request);

        verify(portletCookieDao).createPortalCookie(PortletCookieServiceImpl.DEFAULT_MAX_AGE);
        verifyNoMoreInteractions(portletCookieDao);
    }

    /**
     * Test {@link
     * PortletCookieServiceImpl#getOrCreatePortalCookie(jakarta.servlet.http.HttpServletRequest)}.
     * that results in returning an existing portalcookie from the request cookies
     */
    @Test
    public void testGetOrCreatePortalCookieGetExistingFromRequestCookies() {
        IPortletCookieDao portletCookieDao = mock(IPortletCookieDao.class);
        MockPortalCookie portalCookie = new MockPortalCookie();
        portalCookie.setValue("ABCDEF");

        when(portletCookieDao.getPortalCookie("ABCDEF")).thenReturn(portalCookie);
        PortletCookieServiceImpl cookieService = new PortletCookieServiceImpl();
        cookieService.setPortletCookieDao(portletCookieDao);

        MockHttpServletRequest request = new MockHttpServletRequest();
        Cookie[] cookies = new Cookie[1];
        Cookie cookie = new Cookie(IPortletCookieService.DEFAULT_PORTAL_COOKIE_NAME, "ABCDEF");
        cookies[0] = cookie;
        request.setCookies(cookies);

        IPortalCookie result = cookieService.getOrCreatePortalCookie(request);
        Assertions.assertEquals(portalCookie, result);
        verify(portletCookieDao).getPortalCookie("ABCDEF");
        verifyNoMoreInteractions(portletCookieDao);
    }

    /**
     * Test {@link
     * PortletCookieServiceImpl#getOrCreatePortalCookie(jakarta.servlet.http.HttpServletRequest)}.
     * that results in returning an existing portalcookie from the id stored in the session.
     */
    @Test
    public void testGetOrCreatePortalCookieGetExistingFromSession() {
        IPortletCookieDao portletCookieDao = mock(IPortletCookieDao.class);
        MockPortalCookie portalCookie = new MockPortalCookie();
        portalCookie.setValue("ABCDEF");

        when(portletCookieDao.getPortalCookie("ABCDEF")).thenReturn(portalCookie);
        PortletCookieServiceImpl cookieService = new PortletCookieServiceImpl();
        cookieService.setPortletCookieDao(portletCookieDao);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession()
                .setAttribute(
                        PortletCookieServiceImpl.SESSION_ATTRIBUTE__PORTAL_COOKIE_ID, "ABCDEF");

        IPortalCookie result = cookieService.getOrCreatePortalCookie(request);
        Assertions.assertEquals(portalCookie, result);
        verify(portletCookieDao).getPortalCookie("ABCDEF");
        verifyNoMoreInteractions(portletCookieDao);
    }

    /**
     * Control test for adding a portlet cookie: no existing portalCookie, portlet cookie requires
     * persistence.
     */
    @Test
    public void testAddCookieControl() {
        Cookie portletCookie = new Cookie("somePortletCookieName", "somePortletCookieValue");
        // max age will trigger persistence
        portletCookie.setMaxAge(360);

        IPortletCookieDao portletCookieDao = mock(IPortletCookieDao.class);

        MockPortalCookie portalCookie = new MockPortalCookie();
        portalCookie.setValue("ABCDEF");

        when(portletCookieDao.createPortalCookie(PortletCookieServiceImpl.DEFAULT_MAX_AGE))
                .thenReturn(portalCookie);
        when(portletCookieDao.addOrUpdatePortletCookie(portalCookie, portletCookie))
                .thenReturn(portalCookie);

        PortletCookieServiceImpl cookieService = new PortletCookieServiceImpl();
        cookieService.setPortletCookieDao(portletCookieDao);

        IPortletWindowId mockWindowId = mock(IPortletWindowId.class);
        MockHttpServletRequest request = new MockHttpServletRequest();
        cookieService.addCookie(request, mockWindowId, portletCookie);

        verify(portletCookieDao).createPortalCookie(PortletCookieServiceImpl.DEFAULT_MAX_AGE);
        verify(portletCookieDao).addOrUpdatePortletCookie(portalCookie, portletCookie);
        verifyNoMoreInteractions(portletCookieDao, mockWindowId);
    }

    /**
     * Control test for removing a portlet cookie. Logic is nearly identical to create, as both
     * {@link IPortletCookieDao#addOrUpdatePortletCookie(IPortalCookie, Cookie)} is used in both
     * scenarios.
     */
    @Test
    public void testAddCookieRemove() {
        Cookie portletCookie = new Cookie("somePortletCookieName", "somePortletCookieValue");
        // max age will trigger persistence removal
        portletCookie.setMaxAge(0);

        IPortletCookieDao portletCookieDao = mock(IPortletCookieDao.class);

        MockPortalCookie portalCookie = new MockPortalCookie();
        portalCookie.setValue("ABCDEF");

        when(portletCookieDao.createPortalCookie(PortletCookieServiceImpl.DEFAULT_MAX_AGE))
                .thenReturn(portalCookie);
        when(portletCookieDao.addOrUpdatePortletCookie(portalCookie, portletCookie))
                .thenReturn(portalCookie);

        PortletCookieServiceImpl cookieService = new PortletCookieServiceImpl();
        cookieService.setPortletCookieDao(portletCookieDao);

        IPortletWindowId mockWindowId = mock(IPortletWindowId.class);
        MockHttpServletRequest request = new MockHttpServletRequest();
        cookieService.addCookie(request, mockWindowId, portletCookie);

        verify(portletCookieDao).createPortalCookie(PortletCookieServiceImpl.DEFAULT_MAX_AGE);
        verify(portletCookieDao).addOrUpdatePortletCookie(portalCookie, portletCookie);
        verifyNoMoreInteractions(portletCookieDao, mockWindowId);
    }

    /**
     * Control test for adding a portlet cookie with maxAge == -1, which results in a session-only
     * cookie.
     */
    @Test
    public void testAddCookieSessionOnly() {
        Cookie portletCookie = new Cookie("somePortletCookieName", "somePortletCookieValue");
        // max age will trigger persistence
        portletCookie.setMaxAge(-1);

        IPortletCookieDao portletCookieDao = mock(IPortletCookieDao.class);

        MockPortalCookie portalCookie = new MockPortalCookie();
        portalCookie.setValue("ABCDEF");

        when(portletCookieDao.createPortalCookie(PortletCookieServiceImpl.DEFAULT_MAX_AGE))
                .thenReturn(portalCookie);

        PortletCookieServiceImpl cookieService = new PortletCookieServiceImpl();
        cookieService.setPortletCookieDao(portletCookieDao);

        IPortletWindowId mockWindowId = mock(IPortletWindowId.class);
        MockHttpServletRequest request = new MockHttpServletRequest();
        cookieService.addCookie(request, mockWindowId, portletCookie);

        Map<String, SessionOnlyPortletCookieImpl> sessionOnlyMap =
                cookieService.getSessionOnlyPortletCookieMap(request);
        SessionOnlyPortletCookieImpl sessionOnlyCookie =
                sessionOnlyMap.get("somePortletCookieName");
        Assertions.assertNotNull(sessionOnlyCookie);
        Assertions.assertEquals(-1, sessionOnlyCookie.getMaxAge());
        Assertions.assertEquals("somePortletCookieValue", sessionOnlyCookie.getValue());

        verify(portletCookieDao).createPortalCookie(PortletCookieServiceImpl.DEFAULT_MAX_AGE);
        verifyNoMoreInteractions(portletCookieDao, mockWindowId);
    }

    /** Mock {@link IPortalCookie} used in these tests. */
    class MockPortalCookie implements IPortalCookie {

        private Instant created = Instant.now();
        private Instant expires = Instant.now().plus(1, ChronoUnit.HOURS);
        private Set<IPortletCookie> portletCookies = new HashSet<IPortletCookie>();
        private String value;

        @Override
        public Instant getCreated() {
            return this.created;
        }

        @Override
        public Instant getExpires() {
            return this.expires;
        }

        @Override
        public Set<IPortletCookie> getPortletCookies() {
            return this.portletCookies;
        }

        @Override
        public String getValue() {
            return this.value;
        }

        @Override
        public void setExpires(Instant expires) {
            this.expires = expires;
        }

        public void setCreated(Instant created) {
            this.created = created;
        }

        public void setPortletCookies(Set<IPortletCookie> portletCookies) {
            this.portletCookies = portletCookies;
        }

        public void setValue(String value) {
            this.value = value;
        }
    }

    /** Only the portlet cookies that haven't expired reach the portlet */
    @Test
    public void getAllPortletCookiesDropsExpiredPortletCookies() {
        final PortletCookieServiceImpl service = spy(new PortletCookieServiceImpl());
        final IPortalCookie portalCookie = mock(IPortalCookie.class);
        doReturn(portalCookie).when(service).getPortalCookie(request);
        doReturn(new java.util.HashMap<String, SessionOnlyPortletCookieImpl>())
                .when(service)
                .getSessionOnlyPortletCookieMap(request);
        when(request.getCookies()).thenReturn(null);

        final IPortletCookie live = mock(IPortletCookie.class);
        when(live.getExpires()).thenReturn(Instant.now().plus(1, ChronoUnit.HOURS));
        when(live.toCookie()).thenReturn(new Cookie("live", "1"));
        final IPortletCookie expired = mock(IPortletCookie.class);
        when(expired.getExpires()).thenReturn(Instant.now().minus(1, ChronoUnit.HOURS));
        when(expired.toCookie()).thenReturn(new Cookie("expired", "1"));
        when(portalCookie.getPortletCookies())
                .thenReturn(new HashSet<>(java.util.Arrays.asList(live, expired)));

        final Cookie[] result = service.getAllPortletCookies(request, mock(IPortletWindowId.class));

        assertEquals(1, result.length);
        assertEquals("live", result[0].getName());
    }
}
