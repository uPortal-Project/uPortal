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
package org.apereo.portal.portlets.marketplace;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import javax.portlet.PortletPreferences;
import javax.portlet.RenderRequest;
import javax.portlet.RenderResponse;
import javax.portlet.ResourceRequest;
import javax.portlet.ResourceResponse;
import org.apereo.portal.portlet.dao.IMarketplaceRatingDao;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.marketplace.IMarketplaceRating;
import org.apereo.portal.portlet.marketplace.IMarketplaceService;
import org.apereo.portal.portlet.marketplace.MarketplacePortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.security.AuthorizationPrincipalHelper;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.url.IPortalRequestUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.ui.ExtendedModelMap;

public class PortletMarketplaceControllerTest {

    private static final String USER = "jdoe";
    private static final String FNAME = "weather";
    private static final String PORTLET_ID = "42";

    @InjectMocks private PortletMarketplaceController controller;

    @Mock private IMarketplaceService marketplaceService;
    @Mock private IMarketplaceRatingDao marketplaceRatingDAO;
    @Mock private IPortletDefinitionDao portletDefinitionDao;
    @Mock private IPersonManager personManager;
    @Mock private IPortalRequestUtils portalRequestUtils;
    @Mock private IAuthorizationPrincipal principal;
    @Mock private IPerson person;
    @Mock private IPortletDefinitionRegistry portletDefinitionRegistry;
    @Mock private ResourceRequest request;
    @Mock private ResourceResponse response;
    @Mock private PortletPreferences preferences;

    private final ExtendedModelMap model = new ExtendedModelMap();

    private MockedStatic<AuthorizationPrincipalHelper> principals;

    @BeforeEach
    public void setUp() {
        MockitoAnnotations.initMocks(this);
        principals = mockStatic(AuthorizationPrincipalHelper.class);
        principals
                .when(() -> AuthorizationPrincipalHelper.principalFromUser(any()))
                .thenReturn(principal);
        when(personManager.getPerson(any())).thenReturn(person);
        when(request.getRemoteUser()).thenReturn(USER);
        when(request.getPreferences()).thenReturn(preferences);
        when(preferences.getValue(any(), any())).thenReturn("true");
    }

    @AfterEach
    public void closePrincipals() {
        principals.close();
    }

    /** The portlet, which the user may do nothing with. */
    private IPortletDefinition portlet() {
        final IPortletDefinition portlet = mock(IPortletDefinition.class);
        final IPortletDefinitionId id = mock(IPortletDefinitionId.class);
        when(id.getStringId()).thenReturn(PORTLET_ID);
        when(portlet.getPortletDefinitionId()).thenReturn(id);
        when(portletDefinitionDao.getPortletDefinitionByFname(FNAME)).thenReturn(portlet);
        return portlet;
    }

    @Test
    public void userRatesAPortletThatTheyMayBrowse() {
        final IPortletDefinition portlet = portlet();
        when(marketplaceService.mayBrowsePortlet(principal, portlet)).thenReturn(true);

        assertUserRates(portlet);
    }

    /** Such as a portlet on a fragment's tab that isn't in the marketplace for the user. */
    @Test
    public void userRatesAPortletThatTheyMayUseButNotBrowse() {
        final IPortletDefinition portlet = portlet();
        when(principal.canRender(PORTLET_ID)).thenReturn(true);

        assertUserRates(portlet);
    }

    @Test
    public void userRatesAPortletThatTheyMayOnlyManage() {
        final IPortletDefinition portlet = portlet();
        when(principal.canManage(PORTLET_ID)).thenReturn(true);

        assertUserRates(portlet);
    }

    private void assertUserRates(IPortletDefinition portlet) {
        final IMarketplaceRating rating = mock(IMarketplaceRating.class);
        when(rating.getRating()).thenReturn(4);
        when(marketplaceRatingDAO.getRating(USER, portlet)).thenReturn(rating);

        controller.saveRating(request, response, request, FNAME, "3", "Good job");
        final String view = controller.getRating(request, response, FNAME, request, model);

        verify(marketplaceRatingDAO).createOrUpdateRating(3, USER, "Good job", portlet);
        assertEquals("json", view);
        assertEquals(4, model.get("rating"));
        verifyNoInteractions(response);
    }

    @Test
    public void portletThatTheUserMayNotSeeIsNotFoundWhenRated() {
        portlet();

        assertSaveIsNotFound();
    }

    @Test
    public void unknownPortletIsNotFoundWhenRated() {
        assertSaveIsNotFound();
    }

    private void assertSaveIsNotFound() {
        controller.saveRating(request, response, request, FNAME, "3", null);

        verifyNoInteractions(marketplaceRatingDAO);
        verify(response).setProperty(ResourceResponse.HTTP_STATUS_CODE, "404");
    }

    @Test
    public void guestMayNotRateAPortlet() {
        final IPortletDefinition portlet = portlet();
        when(marketplaceService.mayBrowsePortlet(principal, portlet)).thenReturn(true);
        when(person.isGuest()).thenReturn(true);

        controller.saveRating(request, response, request, FNAME, "3", null);

        verifyNoInteractions(marketplaceRatingDAO);
        verify(response).setProperty(ResourceResponse.HTTP_STATUS_CODE, "401");
    }

    /** The answer doesn't show the guest that the portlet exists. */
    @Test
    public void portletThatAGuestMayNotSeeIsNotFoundWhenRated() {
        portlet();
        when(person.isGuest()).thenReturn(true);

        assertSaveIsNotFound();
    }

    @Test
    public void guestHasNoRatingOfTheirOwn() {
        final IPortletDefinition portlet = portlet();
        when(marketplaceService.mayBrowsePortlet(principal, portlet)).thenReturn(true);
        when(person.isGuest()).thenReturn(true);

        assertEquals("json", controller.getRating(request, response, FNAME, request, model));

        assertNull(model.get("rating"));
        verifyNoInteractions(marketplaceRatingDAO, response);
    }

    @Test
    public void onlyASignedInUserGetsTheFormToRate() {
        final IPortletDefinition portlet = portlet();
        when(portlet.getFName()).thenReturn(FNAME);
        when(portletDefinitionRegistry.getPortletDefinitionByFname(FNAME)).thenReturn(portlet);
        when(marketplaceService.mayBrowsePortlet(principal, portlet)).thenReturn(true);
        final MarketplacePortletDefinition definition = mock(MarketplacePortletDefinition.class);
        final IPortletDefinitionId id = portlet.getPortletDefinitionId();
        when(definition.getPortletDefinitionId()).thenReturn(id);
        when(marketplaceService.getOrCreateMarketplacePortletDefinition(portlet))
                .thenReturn(definition);

        assertTrue((Boolean) entryOf().get("canRate"));
        verify(marketplaceRatingDAO).getRating(USER, portlet);

        when(person.isGuest()).thenReturn(true);
        final ExtendedModelMap entry = entryOf();
        assertFalse((Boolean) entry.get("canRate"));
        assertNull(entry.get("marketplaceRating"));
        verifyNoMoreInteractions(marketplaceRatingDAO);
    }

    private ExtendedModelMap entryOf() {
        final RenderRequest render = mock(RenderRequest.class);
        when(render.getParameter("fName")).thenReturn(FNAME);
        when(render.getRemoteUser()).thenReturn(USER);
        when(render.getPreferences()).thenReturn(preferences);
        final ExtendedModelMap entry = new ExtendedModelMap();
        assertEquals(
                "jsp/Marketplace/portlet/entry",
                controller.entryView(render, mock(RenderResponse.class), null, render, entry));
        return entry;
    }

    @Test
    public void ratingOfAPortletThatTheUserMayNotSeeIsNotFound() {
        portlet();

        assertRatingIsNotFound();
    }

    @Test
    public void ratingOfAnUnknownPortletIsNotFound() {
        assertRatingIsNotFound();
    }

    private void assertRatingIsNotFound() {
        assertNull(controller.getRating(request, response, FNAME, request, model));

        assertTrue(model.isEmpty());
        verifyNoInteractions(marketplaceRatingDAO);
        verify(response).setProperty(ResourceResponse.HTTP_STATUS_CODE, "404");
    }
}
