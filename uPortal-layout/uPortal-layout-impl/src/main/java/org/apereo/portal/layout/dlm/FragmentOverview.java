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
package org.apereo.portal.layout.dlm;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javax.xml.xpath.XPathConstants;
import org.apereo.portal.layout.IUserLayoutStore;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.xml.xpath.XPathOperations;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

/**
 * Lists the DLM fragments of the portal. It doesn't check who asks: the callers show the list to
 * administrators only.
 */
@Service
public class FragmentOverview {

    private static final String CHANNEL_FNAME_XPATH = "//channel/@fname";

    private final ConfigurationLoader configurationLoader;
    private final IUserLayoutStore userLayoutStore;
    private final IPortletDefinitionRegistry portletDefinitionRegistry;
    private final XPathOperations xpathOperations;

    public FragmentOverview(
            ConfigurationLoader configurationLoader,
            IUserLayoutStore userLayoutStore,
            IPortletDefinitionRegistry portletDefinitionRegistry,
            XPathOperations xpathOperations) {
        this.configurationLoader = configurationLoader;
        this.userLayoutStore = userLayoutStore;
        this.portletDefinitionRegistry = portletDefinitionRegistry;
        this.xpathOperations = xpathOperations;
    }

    /** Every fragment, the highest precedence first, as the portal sorts them into tabs. */
    public List<FragmentSummary> getFragments() {
        final Map<String, Document> layouts = userLayoutStore.getFragmentLayoutCopies();
        return configurationLoader.getFragments().stream()
                .map(
                        fragment ->
                                new FragmentSummary(
                                        fragment.getName(),
                                        fragment.getOwnerId(),
                                        fragment.getPrecedence(),
                                        fragment.getEvaluators().stream()
                                                .map(Evaluator::getSummary)
                                                .collect(Collectors.toList()),
                                        getPortlets(layouts.get(fragment.getOwnerId()))))
                .sorted(Comparator.comparingDouble(FragmentSummary::getPrecedence).reversed())
                .collect(Collectors.toList());
    }

    /**
     * @param layout {@code null} for a fragment whose layout the portal couldn't load
     */
    private List<String> getPortlets(Document layout) {
        final List<String> result = new ArrayList<>();
        if (layout == null) {
            return result;
        }
        final NodeList fnames =
                xpathOperations.evaluate(CHANNEL_FNAME_XPATH, layout, XPathConstants.NODESET);
        for (int i = 0; i < fnames.getLength(); i++) {
            final IPortletDefinition definition =
                    portletDefinitionRegistry.getPortletDefinitionByFname(
                            fnames.item(i).getTextContent());
            if (definition != null) {
                result.add(definition.getTitle());
            }
        }
        return result;
    }
}
