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
package org.apereo.portal.rest;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apereo.portal.portlet.dao.IMarketplaceRatingDao;
import org.apereo.portal.portlet.marketplace.IMarketplaceRating;
import org.apereo.portal.portlet.marketplace.IMarketplaceService;
import org.apereo.portal.portlet.marketplace.MarketplacePortletDefinition;
import org.apereo.portal.portlet.om.PortletCategory;
import org.apereo.portal.rest.layout.MarketplaceEntry;
import org.apereo.portal.rest.layout.MarketplaceEntryRating;
import org.apereo.portal.rest.utils.JsonAnswer;
import org.apereo.portal.security.AuthorizationPrincipalHelper;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class MarketplaceRESTController {

    protected final Logger logger = LoggerFactory.getLogger(getClass());

    private IMarketplaceService marketplaceService;
    private IMarketplaceRatingDao marketplaceRatingDAO;
    private IPersonManager personManager;

    @Autowired
    public void setMarketplaceService(IMarketplaceService marketplaceService) {
        this.marketplaceService = marketplaceService;
    }

    @Autowired
    public void setPersonManager(IPersonManager personManager) {
        this.personManager = personManager;
    }

    @Autowired
    public void setMarketplaceRatingDAO(IMarketplaceRatingDao marketplaceRatingDAO) {
        this.marketplaceRatingDAO = marketplaceRatingDAO;
    }

    @RequestMapping(value = "/marketplace/entries.json", method = RequestMethod.GET)
    public ResponseEntity<Map<String, ?>> marketplaceEntriesFeed(HttpServletRequest request) {
        final IPerson user = personManager.getPerson(request);

        final Set<PortletCategory> empty =
                Collections.emptySet(); // Produces an complete/unfiltered collection
        final Set<MarketplaceEntry> marketplaceEntries =
                marketplaceService.browseableMarketplaceEntriesFor(user, empty);

        return JsonAnswer.of("portlets", marketplaceEntries);
    }

    @RequestMapping(value = "/marketplace/entry/{fname}.json", method = RequestMethod.GET)
    public ResponseEntity<Map<String, ?>> marketplaceEntryFeed(
            HttpServletRequest request, HttpServletResponse response, @PathVariable String fname) {
        final IPerson user = personManager.getPerson(request);
        final IAuthorizationPrincipal principal =
                AuthorizationPrincipalHelper.principalFromUser(user);

        final MarketplacePortletDefinition marketplacePortletDefinition =
                marketplaceService.getOrCreateMarketplacePortletDefinitionIfTheFnameExists(fname);
        if (marketplacePortletDefinition != null
                && marketplaceService.mayBrowsePortlet(principal, marketplacePortletDefinition)) {
            MarketplaceEntry entry = new MarketplaceEntry(marketplacePortletDefinition, true, user);
            entry.setCanAdd(marketplaceService.mayAddPortlet(user, marketplacePortletDefinition));

            return JsonAnswer.of("entry", entry);
        }

        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        return null;
    }

    /**
     * @since 5.0
     */
    @RequestMapping(value = "/v5-0/marketplace/{fname}/ratings", method = RequestMethod.GET)
    public ResponseEntity<Map<String, ?>> getPortletRatings(
            HttpServletRequest request, HttpServletResponse response, @PathVariable String fname) {
        final MarketplacePortletDefinition portletDefinition = findPortlet(request, fname);
        if (portletDefinition == null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }

        if (principalOf(request)
                .canManage(portletDefinition.getPortletDefinitionId().getStringId())) {
            Set<IMarketplaceRating> portletRatings = marketplaceRatingDAO.getRatingsByFname(fname);

            if (portletRatings != null) {
                List<MarketplaceEntryRating> ratingResults = new ArrayList<>();
                for (IMarketplaceRating imr : portletRatings) {
                    ratingResults.add(new MarketplaceEntryRating(imr.getRating(), imr.getReview()));
                }

                return JsonAnswer.of("ratings", ratingResults);
            }
        }

        return JsonAnswer.of("ratings", null);
    }

    @RequestMapping(value = "/marketplace/{fname}/getRating", method = RequestMethod.GET)
    public ResponseEntity<Map<String, ?>> getUserRating(
            HttpServletRequest request, HttpServletResponse response, @PathVariable String fname) {
        final MarketplacePortletDefinition portletDefinition = findPortlet(request, fname);
        if (portletDefinition == null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }

        // All guests have the same few user names, so a rating under one isn't this guest's own
        final IMarketplaceRating tempRating =
                isGuest(request)
                        ? null
                        : marketplaceRatingDAO.getRating(
                                request.getRemoteUser(), portletDefinition);
        if (tempRating != null) {
            return JsonAnswer.of(
                    "rating",
                    new MarketplaceEntryRating(tempRating.getRating(), tempRating.getReview()));
        }
        return JsonAnswer.of("rating", null);
    }

    @RequestMapping(value = "/marketplace/{fname}/rating/{rating}", method = RequestMethod.POST)
    public ResponseEntity<Map<String, ?>> saveUserRating(
            HttpServletRequest request,
            HttpServletResponse response,
            @PathVariable String fname,
            @PathVariable int rating,
            @RequestParam(required = false) String review) {
        final MarketplacePortletDefinition portletDefinition = findPortlet(request, fname);
        if (portletDefinition == null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }

        if (isGuest(request)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return null;
        }

        marketplaceRatingDAO.createOrUpdateRating(
                rating, request.getRemoteUser(), review, portletDefinition);
        return JsonAnswer.of("rating", new MarketplaceEntryRating(rating, review));
    }

    /**
     * The portlet with this fname, or null when it doesn't exist or the user may not see it. A user
     * may rate a portlet that they may use, also when they may not browse to it.
     */
    private MarketplacePortletDefinition findPortlet(HttpServletRequest request, String fname) {
        final MarketplacePortletDefinition portletDefinition =
                marketplaceService.getOrCreateMarketplacePortletDefinitionIfTheFnameExists(fname);
        if (portletDefinition == null) {
            return null;
        }
        final IAuthorizationPrincipal principal = principalOf(request);
        final String id = portletDefinition.getPortletDefinitionId().getStringId();
        return marketplaceService.mayBrowsePortlet(principal, portletDefinition)
                        || principal.canRender(id)
                        || principal.canManage(id)
                ? portletDefinition
                : null;
    }

    private boolean isGuest(HttpServletRequest request) {
        final IPerson person = personManager.getPerson(request);
        return person == null || person.isGuest();
    }

    private IAuthorizationPrincipal principalOf(HttpServletRequest request) {
        return AuthorizationPrincipalHelper.principalFromUser(personManager.getPerson(request));
    }
}
