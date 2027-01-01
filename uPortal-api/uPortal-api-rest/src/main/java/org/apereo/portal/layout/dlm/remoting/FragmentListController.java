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
package org.apereo.portal.layout.dlm.remoting;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.apereo.portal.InvalidInputException;
import org.apereo.portal.layout.dlm.FragmentOverview;
import org.apereo.portal.layout.dlm.FragmentSummary;
import org.apereo.portal.security.AdminEvaluator;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.RuntimeAuthorizationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;

/**
 * Spring controller that returns a JSON representation of DLM fragments in response to requests by
 * portal administrators.
 *
 * <p>Optional Request parameter:
 *
 * <ul>
 *   <li>sort : PRECEDENCE or NAME. Defaults to PRECEDENCE. Sort by precedence or name of fragment.
 * </ul>
 */
@Controller
@RequestMapping("/fragmentList")
public class FragmentListController {

    private static final Sort DEFAULT_SORT = Sort.PRECEDENCE;

    private final Log log = LogFactory.getLog(getClass());

    private FragmentOverview fragmentOverview;
    private IPersonManager personManager;

    @Autowired
    public void setFragmentOverview(FragmentOverview fragmentOverview) {
        this.fragmentOverview = fragmentOverview;
    }

    @Autowired
    public void setPersonManager(IPersonManager personManager) {
        this.personManager = personManager;
    }

    /**
     * Returns a model of fragments --> List<FragmentSummary> , sorted by precedence (default) or by
     * fragment name depending on sort parameter, to be rendered by the jsonView.
     *
     * @param req the servlet request, bound via SpringWebMVC to GET method invocations of this
     *     controller.
     * @param sortParam PRECEDENCE, NAME, or null.
     * @return ModelAndView with a List of FragmentSummaries to be rendered by the jsonView.
     * @throws ServletException on Exception in underlying attempt to get at the fragments
     * @throws RuntimeAuthorizationException if the user is not a Portal Administrator.
     * @throws IllegalArgumentException if sort parameter has an unrecognized value
     */
    @RequestMapping(method = RequestMethod.GET)
    public ModelAndView listFragments(
            HttpServletRequest req,
            @RequestParam(value = "sort", required = false) String sortParam)
            throws ServletException {

        // Verify that the user is allowed to use this service
        IPerson user = personManager.getPerson(req);
        if (!AdminEvaluator.isAdmin(user)) {
            throw new RuntimeAuthorizationException(
                    user.getUserName(), "view the fragment list", "all fragments");
        }

        final List<FragmentSummary> fragments;
        try {
            fragments = new ArrayList<>(fragmentOverview.getFragments());
        } catch (RuntimeException e) {
            String msg = "Failed to access fragment layouts";
            log.error(msg, e);
            throw new ServletException(msg, e);
        }

        // Determine & follow sorting preference...
        Sort sort = DEFAULT_SORT;
        if (sortParam != null) {
            try {
                sort = Sort.valueOf(sortParam);
            } catch (IllegalArgumentException e) {
                throw new InvalidInputException("Unknown sort '" + sortParam + "'");
            }
        }
        fragments.sort(sort.getComparator());

        return new ModelAndView("jsonView", "fragments", fragments);
    }

    /*
     * Nested Types
     */

    private enum Sort {
        // By precedence, use reverse order to match the order in which the portal will sort them as
        // tabs.
        PRECEDENCE(Comparator.comparingDouble(FragmentSummary::getPrecedence).reversed()),

        NAME(Comparator.comparing(FragmentSummary::getName));

        private final Comparator<FragmentSummary> comparator;

        Sort(Comparator<FragmentSummary> comparator) {
            this.comparator = comparator;
        }

        Comparator<FragmentSummary> getComparator() {
            return comparator;
        }
    }
}
