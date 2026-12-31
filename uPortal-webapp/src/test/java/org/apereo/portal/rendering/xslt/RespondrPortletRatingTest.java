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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import java.io.StringReader;
import java.io.StringWriter;
import javax.xml.transform.Transformer;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import org.apereo.portal.portlet.registry.IPortletWindowRegistry;
import org.apereo.portal.security.xslt.IXalanAuthorizationHelper;
import org.apereo.portal.security.xslt.IXalanMessageHelper;
import org.apereo.portal.security.xslt.XalanAuthorizationHelper;
import org.apereo.portal.security.xslt.XalanMessageHelper;
import org.apereo.portal.url.IPortalUrlBuilder;
import org.apereo.portal.url.IPortalUrlProvider;
import org.apereo.portal.url.UrlType;
import org.apereo.portal.url.xml.XsltPortalUrlProvider;
import org.apereo.portal.utils.cache.resource.TemplatesBuilder;
import org.apereo.portal.web.skin.ResourcesElementsXsltcHelper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.ClassRelativeResourceLoader;
import org.springframework.mock.web.MockHttpServletRequest;

/** The rating of a portlet on a Respondr page, for users with and without the Marketplace. */
public class RespondrPortletRatingTest {

    private final IXalanAuthorizationHelper authorization = mock(IXalanAuthorizationHelper.class);
    private final IPortletWindowRegistry windows =
            mock(IPortletWindowRegistry.class, RETURNS_DEEP_STUBS);

    @BeforeEach
    public void setUp() {
        new XalanAuthorizationHelper().setAuthorizationHelper(authorization);
        new XalanMessageHelper().setMessageHelper(mock(IXalanMessageHelper.class));
    }

    @AfterEach
    public void tearDown() {
        new XalanAuthorizationHelper().setAuthorizationHelper(null);
        new XalanMessageHelper().setMessageHelper(null);
    }

    @Test
    public void aUserWithTheMarketplaceCanRateAPortlet() throws Exception {
        when(authorization.canRender("student", "portletmarketplace")).thenReturn(true);
        final String page = render();
        assertTrue(page.contains("id=\"ratePortletModaln1\""), page);
        assertTrue(page.contains("data-bs-target=\"#ratePortletModaln1\""), page);
    }

    @Test
    public void aUserWithoutTheMarketplaceGetsThePageWithoutTheRating() throws Exception {
        when(windows.getOrCreateDefaultPortletWindowByFname(any(), eq("portletmarketplace")))
                .thenReturn(null);
        final String page = render();
        assertTrue(page.contains("id=\"portlet_n1\""), page);
        assertFalse(page.contains("ratePortlet"), page);
    }

    private String render() throws Exception {
        final TemplatesBuilder builder = new TemplatesBuilder();
        builder.setResourceLoader(new ClassRelativeResourceLoader(getClass()));
        final Transformer theme =
                builder.loadResource(new ClassPathResource("/layout/theme/respondr/respondr.xsl"))
                        .getLoadedResource()
                        .newTransformer();
        final IPortalUrlBuilder url = mock(IPortalUrlBuilder.class, RETURNS_DEEP_STUBS);
        when(url.getUrlString()).thenReturn("/uPortal/url");
        final IPortalUrlProvider urls = mock(IPortalUrlProvider.class);
        when(urls.getDefaultUrl(any())).thenReturn(url);
        when(urls.getPortalUrlBuilderByPortletFName(
                        any(HttpServletRequest.class), anyString(), any(UrlType.class)))
                .thenReturn(url);
        when(urls.getPortalUrlBuilderByLayoutNode(
                        any(HttpServletRequest.class), anyString(), any(UrlType.class)))
                .thenReturn(url);
        final XsltPortalUrlProvider urlProvider = new XsltPortalUrlProvider();
        urlProvider.setPortalUrlProvider(urls);
        urlProvider.setPortletWindowRegistry(windows);
        theme.setParameter(XsltPortalUrlProvider.XSLT_PORTAL_URL_PROVIDER, urlProvider);
        theme.setParameter(
                ResourcesElementsXsltcHelper.RESOURCES_ELEMENTS_HELPER,
                mock(ResourcesElementsXsltcHelper.class, RETURNS_DEEP_STUBS));
        theme.setParameter("CURRENT_REQUEST", new MockHttpServletRequest());
        theme.setParameter("USER_ID", "student");
        theme.setParameter("AUTHENTICATED", "true");
        final StringWriter page = new StringWriter();
        theme.transform(
                new StreamSource(
                        new StringReader(
                                "<layout><content><focused in-user-layout='yes'>"
                                        + "<channel ID='n1' chanID='1' fname='one' name='One' title='One'/>"
                                        + "</focused></content></layout>")),
                new StreamResult(page));
        return page.toString();
    }
}
