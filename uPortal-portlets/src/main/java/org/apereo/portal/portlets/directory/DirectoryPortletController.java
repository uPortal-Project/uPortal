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
package org.apereo.portal.portlets.directory;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.portlet.ActionRequest;
import javax.portlet.ActionResponse;
import javax.portlet.PortletPreferences;
import javax.portlet.PortletRequest;
import javax.portlet.RenderRequest;
import javax.portlet.WindowState;
import javax.portlet.WindowStateException;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.portlet.rendering.IPortletRenderer;
import org.apereo.portal.portlets.lookup.IPersonLookupHelper.PeopleShown;
import org.apereo.portal.portlets.lookup.PersonLookupHelperImpl;
import org.apereo.portal.portlets.search.DirectoryAttributeType;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.spring.web.portlet.ModelAndView;
import org.apereo.portal.spring.web.portlet.bind.annotation.ActionMapping;
import org.apereo.portal.spring.web.portlet.bind.annotation.RenderMapping;
import org.apereo.portal.url.IPortalRequestUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@RequestMapping("VIEW")
public class DirectoryPortletController {

    private static final String MAXIMIZE_ON_SEARCH_PREFERENCE =
            "DirectoryPortletController.maximizeOnSearch";

    protected final Log log = LogFactory.getLog(getClass());

    private IPortalRequestUtils portalRequestUtils;

    @Autowired(required = true)
    public void setPortalRequestUtils(IPortalRequestUtils portalRequestUtils) {
        this.portalRequestUtils = portalRequestUtils;
    }

    private IPersonManager personManager;

    @Autowired(required = true)
    public void setPersonManager(IPersonManager personManager) {
        this.personManager = personManager;
    }

    private PersonLookupHelperImpl lookupHelper;

    @Autowired(required = true)
    public void setPersonLookupHelper(PersonLookupHelperImpl lookupHelper) {
        this.lookupHelper = lookupHelper;
    }

    private Map<String, DirectoryAttributeType> displayAttributes;

    @Resource(name = "directoryDisplayAttributes")
    public void setDirectoryDisplayAttributes(Map<String, DirectoryAttributeType> attributes) {
        this.displayAttributes = attributes;
    }

    private List<String> directoryQueryAttributes;

    @Resource(name = "directoryQueryAttributes")
    public void setDirectoryQueryAttributes(List<String> attributes) {
        this.directoryQueryAttributes = attributes;
    }

    @RenderMapping
    public ModelAndView search(
            RenderRequest request, @RequestParam(value = "query", required = false) String query) {

        final Map<String, Object> model = new HashMap<String, Object>();

        // if the query is non-null, perform a search request
        if (query != null) {
            final PeopleShown found = searchDirectory(query, request);
            model.put("query", query);
            model.put("people", found.people());
            model.put("morePeople", found.more());
            model.put("attributeNames", this.displayAttributes);
        }

        final boolean isMobile = isMobile(request);
        String viewName = isMobile ? "/jsp/Directory/mobileDirectory" : "/jsp/Directory/directory";

        return new ModelAndView(viewName, model);
    }

    @RenderMapping(params = "action=findByUsername")
    public ModelAndView findPersonByUsername(RenderRequest request, @RequestParam String username) {
        // get an authorization principal for the current requesting user
        HttpServletRequest servletRequest = portalRequestUtils.getPortletHttpRequest(request);
        IPerson currentUser = personManager.getPerson(servletRequest);

        // get the set of people matching the search query
        final PersonAttributes person = this.lookupHelper.findPerson(currentUser, username);

        final boolean isMobile = isMobile(request);
        String viewName = isMobile ? "/jsp/Directory/mobileDirectory" : "/jsp/Directory/directory";

        final Map<String, Object> model = new HashMap<String, Object>();
        model.put("query", username);
        model.put("people", Collections.singletonList(person));
        model.put("attributeNames", this.displayAttributes);

        return new ModelAndView(viewName, model);
    }

    @ActionMapping
    public void submitSearch(
            ActionRequest request,
            ActionResponse response,
            @RequestParam(value = "query", required = false) String query) {

        // Should we request to maximize?
        PortletPreferences prefs = request.getPreferences();
        boolean maximize =
                Boolean.parseBoolean(
                        prefs.getValue(MAXIMIZE_ON_SEARCH_PREFERENCE, "true")); // default is true
        if (maximize) {
            try {
                response.setWindowState(WindowState.MAXIMIZED);
            } catch (WindowStateException e) {
                log.warn("Failed to set the window state to MAXIMIZED", e);
            }
        }

        // Forward the query parameter...
        if (query != null) {
            response.setRenderParameter("query", query);
        }
    }

    @ModelAttribute("maxResults")
    public int getMaxResults() {
        return lookupHelper.getMaxResults();
    }

    /**
     * Search the directory for people matching the search query. Search results will be scoped to
     * the permissions of the user performing the search.
     *
     * @param query
     * @param request
     * @return
     */
    protected PeopleShown searchDirectory(String query, PortletRequest request) {
        final Map<String, Object> queryAttributes = new HashMap<>();
        for (String attr : directoryQueryAttributes) {
            queryAttributes.put(attr, query);
        }

        final PeopleShown people;

        // get an authorization principal for the current requesting user
        HttpServletRequest servletRequest = portalRequestUtils.getPortletHttpRequest(request);
        IPerson currentUser = personManager.getPerson(servletRequest);

        // get the set of people matching the search query
        people = this.lookupHelper.findPeople(currentUser, queryAttributes);

        log.debug(
                "Directory portlet search outcome:\n\tqueryAttributes="
                        + queryAttributes
                        + "\n\tsearchResult="
                        + people);

        return people;
    }

    /**
     * Determine if this should be a mobile view.
     *
     * @param request
     * @return
     */
    protected boolean isMobile(PortletRequest request) {
        final String themeName = request.getProperty(IPortletRenderer.THEME_NAME_PROPERTY);
        return "UniversalityMobile".equals(themeName);
    }
}
