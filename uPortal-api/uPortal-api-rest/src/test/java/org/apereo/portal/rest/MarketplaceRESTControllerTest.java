/**
 * Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright ownership. Apereo
 * licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
 * this file except in compliance with the License. You may obtain a copy of the License at the
 * following location:
 *
 * <p>
 *
 * <p>http://www.apache.org/licenses/LICENSE-2.0
 *
 * <p>
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apereo.portal.rest;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.common.collect.ImmutableSet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.apereo.portal.portlet.dao.IMarketplaceRatingDao;
import org.apereo.portal.portlet.marketplace.IMarketplaceRating;
import org.apereo.portal.portlet.marketplace.IMarketplaceService;
import org.apereo.portal.portlet.marketplace.MarketplacePortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.rest.layout.MarketplaceEntry;
import org.apereo.portal.security.AuthorizationPrincipalHelper;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.ISecurityContext;
import org.apereo.portal.security.PersonFactory;
import org.apereo.portal.security.provider.PersonImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.MockitoAnnotations;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

public class MarketplaceRESTControllerTest {
    public static final String USER_NAME = "jdoe";
    public static final String F_NAME = "john";
    private static final String PORTLET_ID = "42";
    @InjectMocks private MarketplaceRESTController marketplaceRESTController;

    @Mock private IPersonManager personManager;

    @Mock private HttpServletRequest req;

    @Mock private IMarketplaceService marketplaceService;

    @Mock private IMarketplaceRatingDao marketplaceRatingDAO;

    @Mock private HttpServletResponse res;

    @Mock private IAuthorizationPrincipal principal;

    private MockedStatic<AuthorizationPrincipalHelper> principals;

    private MockMvc mvc;

    @BeforeEach
    public void setup() throws Exception {
        marketplaceRESTController = new MarketplaceRESTController();
        req = new MockHttpServletRequest();
        res = new MockHttpServletResponse();
        MockitoAnnotations.initMocks(this);
        principals = mockStatic(AuthorizationPrincipalHelper.class);
        principals
                .when(() -> AuthorizationPrincipalHelper.principalFromUser(any()))
                .thenReturn(principal);
        guestUserNames("guest,library");
        signedIn(USER_NAME);
        mvc = MockMvcBuilders.standaloneSetup(marketplaceRESTController).build();
    }

    @AfterEach
    public void closePrincipals() {
        principals.close();
    }

    @AfterEach
    public void restoreTheGuestUserNames() {
        guestUserNames("guest");
    }

    private static void guestUserNames(String names) {
        final PersonFactory factory = new PersonFactory();
        factory.setGuestUsernamesProperty(names);
        factory.init();
    }

    private void signedIn(String userName) {
        final ISecurityContext securityContext = mock(ISecurityContext.class);
        when(securityContext.isAuthenticated()).thenReturn(true);
        final IPerson person = person(userName);
        person.setSecurityContext(securityContext);
        when(personManager.getPerson(any())).thenReturn(person);
    }

    private void notSignedIn(String userName) {
        final IPerson person = person(userName);
        when(personManager.getPerson(any())).thenReturn(person);
    }

    private static IPerson person(String userName) {
        final IPerson person = new PersonImpl();
        person.setUserName(userName);
        return person;
    }

    /** A portlet with the fname, which the user may do nothing with. */
    private MarketplacePortletDefinition portlet() {
        final MarketplacePortletDefinition portlet = mock(MarketplacePortletDefinition.class);
        final IPortletDefinitionId id = mock(IPortletDefinitionId.class);
        when(id.getStringId()).thenReturn(PORTLET_ID);
        when(portlet.getPortletDefinitionId()).thenReturn(id);
        when(marketplaceService.getOrCreateMarketplacePortletDefinitionIfTheFnameExists(F_NAME))
                .thenReturn(portlet);
        return portlet;
    }

    private MarketplacePortletDefinition visiblePortlet() {
        final MarketplacePortletDefinition portlet = portlet();
        when(marketplaceService.mayBrowsePortlet(principal, portlet)).thenReturn(true);
        return portlet;
    }

    @Test
    public void ratingOfAPortletWithoutOneIsNull() throws Exception {
        visiblePortlet();

        mvc.perform(get("/marketplace/john/getRating").with(remoteUser(USER_NAME)))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"rating\": null}"));
    }

    @Test
    public void userGetsTheRatingOfAPortlet() throws Exception {
        final MarketplacePortletDefinition portlet = visiblePortlet();
        final IMarketplaceRating rating = mock(IMarketplaceRating.class);
        when(rating.getRating()).thenReturn(4);
        when(marketplaceRatingDAO.getRating(USER_NAME, portlet)).thenReturn(rating);

        mvc.perform(get("/marketplace/john/getRating").with(remoteUser(USER_NAME)))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"rating\": {\"rating\": 4, \"review\": null}}"));
    }

    @Test
    public void userRatesAPortlet() throws Exception {
        final MarketplacePortletDefinition portlet = visiblePortlet();

        mvc.perform(
                        post("/marketplace/john/rating/3")
                                .param("review", "Good job")
                                .with(remoteUser(USER_NAME)))
                .andExpect(status().isOk())
                .andExpect(
                        content().json("{\"rating\": {\"rating\": 3, \"review\": \"Good job\"}}"));

        verify(marketplaceRatingDAO).createOrUpdateRating(3, USER_NAME, "Good job", portlet);
    }

    @Test
    public void ratingThatIsNotANumberIsABadRequest() throws Exception {
        visiblePortlet();

        mvc.perform(post("/marketplace/john/rating/abc").with(remoteUser(USER_NAME)))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(marketplaceRatingDAO);
    }

    /** Each guest user name of the portal, not only "guest". */
    @Test
    public void guestMayNotRateAPortlet() throws Exception {
        visiblePortlet();

        for (final String guest : new String[] {"guest", "library"}) {
            notSignedIn(guest);
            mvc.perform(post("/marketplace/john/rating/3").with(remoteUser(guest)))
                    .andExpect(status().isUnauthorized());
        }

        verifyNoInteractions(marketplaceRatingDAO);
    }

    @Test
    public void guestHasNoRatingOfTheirOwn() throws Exception {
        visiblePortlet();

        for (final String guest : new String[] {"guest", "library"}) {
            notSignedIn(guest);
            mvc.perform(get("/marketplace/john/getRating").with(remoteUser(guest)))
                    .andExpect(status().isOk())
                    .andExpect(content().json("{\"rating\": null}"));
        }

        verifyNoInteractions(marketplaceRatingDAO);
    }

    /** The answer doesn't show the guest that the portlet exists. */
    @Test
    public void portletThatAGuestMayNotSeeIsNotFound() throws Exception {
        portlet();
        notSignedIn("guest");

        assertRatingsAreNotFound();
    }

    /** The administrator's session has the person and the remote user of the other user. */
    @Test
    public void swappedIdentityRatesAsTheOtherUser() throws Exception {
        final MarketplacePortletDefinition portlet = visiblePortlet();
        signedIn("student");

        mvc.perform(post("/marketplace/john/rating/2").with(remoteUser("student")))
                .andExpect(status().isOk());

        verify(marketplaceRatingDAO).createOrUpdateRating(2, "student", null, portlet);
    }

    /** Such as a portlet on a fragment's tab that isn't in the marketplace for the user. */
    @Test
    public void userRatesAPortletThatTheyMayUseButNotBrowse() throws Exception {
        final MarketplacePortletDefinition portlet = portlet();
        when(principal.canRender(PORTLET_ID)).thenReturn(true);

        mvc.perform(post("/marketplace/john/rating/3").with(remoteUser(USER_NAME)))
                .andExpect(status().isOk());

        verify(marketplaceRatingDAO).createOrUpdateRating(3, USER_NAME, null, portlet);
    }

    @Test
    public void managerGetsAllRatingsOfAPortlet() throws Exception {
        portlet();
        when(principal.canManage(PORTLET_ID)).thenReturn(true);
        when(marketplaceRatingDAO.getRatingsByFname(F_NAME))
                .thenReturn(Collections.singleton(mock(IMarketplaceRating.class)));

        mvc.perform(get("/v5-0/marketplace/john/ratings"))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"ratings\": [{\"rating\": 0, \"review\": null}]}"));
    }

    @Test
    public void userWhoCanNotManageAPortletGetsNoRatings() throws Exception {
        visiblePortlet();

        mvc.perform(get("/v5-0/marketplace/john/ratings"))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"ratings\": null}"));
    }

    @Test
    public void unknownPortletIsNotFound() throws Exception {
        assertRatingsAreNotFound();
    }

    @Test
    public void portletThatTheUserMayNotSeeIsNotFound() throws Exception {
        portlet();

        assertRatingsAreNotFound();
    }

    private void assertRatingsAreNotFound() throws Exception {
        mvc.perform(post("/marketplace/john/rating/5")).andExpect(status().isNotFound());
        mvc.perform(get("/marketplace/john/getRating")).andExpect(status().isNotFound());
        mvc.perform(get("/v5-0/marketplace/john/ratings")).andExpect(status().isNotFound());
        verifyNoInteractions(marketplaceRatingDAO);
    }

    @Test
    public void testMarketplaceEntriesFeedNull() {
        IPerson person = new PersonImpl();
        person.setUserName(USER_NAME);
        person.setFullName("john doe");

        Mockito.when(personManager.getPerson(req)).thenReturn(person);
        Mockito.when(
                        marketplaceService.browseableMarketplaceEntriesFor(
                                person, Collections.emptySet()))
                .thenReturn(null);

        ResponseEntity<Map<String, ?>> answer =
                marketplaceRESTController.marketplaceEntriesFeed(req);
        Assertions.assertNull(answer.getBody().get("portlets"));
    }

    @Test
    public void testMarketplaceEntriesFeed() {
        IPerson person = new PersonImpl();
        person.setUserName(USER_NAME);
        person.setFullName("john doe");
        Mockito.when(personManager.getPerson(req)).thenReturn(person);
        MarketplaceEntry entry = new MarketplaceEntry(null, null, person);

        Set<MarketplaceEntry> marketplaceEntries = new HashSet<MarketplaceEntry>();
        marketplaceEntries.add(entry);
        ImmutableSet<MarketplaceEntry> entries = ImmutableSet.copyOf(marketplaceEntries);
        Mockito.when(
                        marketplaceService.browseableMarketplaceEntriesFor(
                                person, Collections.emptySet()))
                .thenReturn(entries);
        ResponseEntity<Map<String, ?>> answer =
                marketplaceRESTController.marketplaceEntriesFeed(req);

        Set<MarketplaceEntry> returnEntries =
                (Set<MarketplaceEntry>) answer.getBody().get("portlets");
        Assertions.assertEquals(1L, entries.size());
    }

    @Test
    public void testMarketplaceEntriesFeedNoContent() {
        IPerson person = new PersonImpl();
        person.setUserName(USER_NAME);
        person.setFullName("john doe");
        Mockito.when(personManager.getPerson(req)).thenReturn(person);

        Mockito.when(
                        marketplaceService.browseableMarketplaceEntriesFor(
                                person, Collections.emptySet()))
                .thenReturn(null);
        ResponseEntity<Map<String, ?>> answer =
                marketplaceRESTController.marketplaceEntriesFeed(req);

        Set<MarketplaceEntry> returnEntries =
                (Set<MarketplaceEntry>) answer.getBody().get("portlets");
        Assertions.assertNull(returnEntries);
    }

    private static RequestPostProcessor remoteUser(String name) {
        return request -> {
            request.setRemoteUser(name);
            return request;
        };
    }
}
