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
package org.apereo.portal.portlet.container.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.portlet.CacheControl;
import org.apereo.portal.portlet.rendering.PortletResourceOutputHandler;
import org.apereo.portal.portlet.rendering.ResourcePortletOutputHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletResponse;

/** */
@ExtendWith(MockitoExtension.class)
public class HeaderSettingCacheControlTest {
    private HeaderSettingCacheControl headerSettingCacheControl;
    @Mock private CacheControl cacheControl;
    @Mock private PortletResourceOutputHandler portletResourceOutputHandler;

    @BeforeEach
    public void setup() {
        headerSettingCacheControl =
                new HeaderSettingCacheControl(this.cacheControl, this.portletResourceOutputHandler);
    }

    @Test
    public void testSetEtagWithResponse() {
        headerSettingCacheControl.setETag("123456");

        verify(cacheControl).setETag("123456");
        verify(portletResourceOutputHandler).setHeader("ETag", "123456");

        verifyNoMoreInteractions(cacheControl);
        verifyNoMoreInteractions(portletResourceOutputHandler);
    }

    @Test
    public void testSetEtagNullWithResponse() {
        headerSettingCacheControl.setETag(null);

        verify(cacheControl).setETag(null);
        verify(portletResourceOutputHandler).setHeader("ETag", null);

        verifyNoMoreInteractions(cacheControl);
        verifyNoMoreInteractions(portletResourceOutputHandler);
    }

    @Test
    public void testSetZeroExpirationTime() {
        // 0 value for expiration time should not trigger header set
        headerSettingCacheControl.setExpirationTime(0);

        verify(cacheControl).setExpirationTime(0);
        verify(cacheControl).isPublicScope();

        verifyNoMoreInteractions(cacheControl);
        verifyNoMoreInteractions(portletResourceOutputHandler);
    }

    @Test
    public void zeroTakesBackTheHeadersOfAnEarlierExpirationTime() {
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final CachingPortletResourceOutputHandler handler =
                new CachingPortletResourceOutputHandler(
                        new ResourcePortletOutputHandler(response), 1024);
        final HeaderSettingCacheControl control =
                new HeaderSettingCacheControl(new CacheControlImpl(), handler);
        control.setExpirationTime(600);
        assertEquals(List.of("private", "max-age=600"), response.getHeaders("Cache-Control"));

        control.setExpirationTime(0);
        control.setPublicScope(true);

        assertEquals(Set.of(), Set.copyOf(response.getHeaderNames()));
        assertEquals(Map.of(), handler.getHeaders());
        control.setExpirationTime(60);
        assertEquals(List.of("public", "max-age=60"), response.getHeaders("Cache-Control"));
    }

    @Test
    public void testSetNeverExpirationTime() {
        headerSettingCacheControl.setExpirationTime(-1);

        verify(cacheControl).setExpirationTime(-1);
        verify(cacheControl).isPublicScope();

        verify(portletResourceOutputHandler).setDateHeader(eq("Last-Modified"), anyLong());
        verify(portletResourceOutputHandler).setHeader("Cache-Control", "private");
        verify(portletResourceOutputHandler).setDateHeader(eq("Expires"), anyLong());
        verify(portletResourceOutputHandler).addHeader("Cache-Control", "max-age=31536000");

        verifyNoMoreInteractions(cacheControl);
        verifyNoMoreInteractions(portletResourceOutputHandler);
    }

    @Test
    public void testSetNeverExpirationTimeThenScope() {
        when(cacheControl.getExpirationTime()).thenReturn(-1);

        headerSettingCacheControl.setPublicScope(true);

        verify(cacheControl).setPublicScope(true);
        verify(cacheControl).getExpirationTime();

        verify(portletResourceOutputHandler).setDateHeader(eq("Last-Modified"), anyLong());
        verify(portletResourceOutputHandler).setHeader("Cache-Control", "public");
        verify(portletResourceOutputHandler).setDateHeader(eq("Expires"), anyLong());
        verify(portletResourceOutputHandler).addHeader("Cache-Control", "max-age=31536000");

        verifyNoMoreInteractions(cacheControl);
        verifyNoMoreInteractions(portletResourceOutputHandler);
    }

    @Test
    public void testSetMinuteExpirationTime() {
        when(cacheControl.isPublicScope()).thenReturn(true);

        headerSettingCacheControl.setExpirationTime(60);

        verify(cacheControl).setExpirationTime(60);
        verify(cacheControl).isPublicScope();

        verify(portletResourceOutputHandler).setDateHeader(eq("Last-Modified"), anyLong());
        verify(portletResourceOutputHandler).setHeader("Cache-Control", "public");
        verify(portletResourceOutputHandler).setDateHeader(eq("Expires"), anyLong());
        verify(portletResourceOutputHandler).addHeader("Cache-Control", "max-age=60");

        verifyNoMoreInteractions(cacheControl);
        verifyNoMoreInteractions(portletResourceOutputHandler);
    }
}
