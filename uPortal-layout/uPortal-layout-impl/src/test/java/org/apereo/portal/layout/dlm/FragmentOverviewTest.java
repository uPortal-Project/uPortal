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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.StringReader;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apereo.portal.layout.IUserLayoutStore;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.xml.xpath.XPathPoolImpl;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.xml.sax.InputSource;

public class FragmentOverviewTest {

    private final ConfigurationLoader loader = mock(ConfigurationLoader.class);
    private final IUserLayoutStore store = mock(IUserLayoutStore.class);
    private final IPortletDefinitionRegistry registry = mock(IPortletDefinitionRegistry.class);
    private final FragmentOverview overview =
            new FragmentOverview(loader, store, registry, new XPathPoolImpl());

    @Test
    public void listsTheFragmentsByPrecedence() throws Exception {
        final Evaluator evaluator = mock(Evaluator.class);
        when(evaluator.getSummary()).thenReturn("(MEMBER OF 'Staff')");
        final List<FragmentDefinition> fragments =
                List.of(
                        fragment("Low", "low-lo", 5.5, List.of()),
                        fragment("High", "high-lo", 80, List.of(evaluator)));
        when(loader.getFragments()).thenReturn(fragments);
        final Document layout =
                DocumentBuilderFactory.newInstance()
                        .newDocumentBuilder()
                        .parse(
                                new InputSource(
                                        new StringReader(
                                                "<layout><folder><channel fname='news'/>"
                                                        + "<channel fname='deleted'/></folder></layout>")));
        when(store.getFragmentLayoutCopies()).thenReturn(Map.of("high-lo", layout));
        final IPortletDefinition news = mock(IPortletDefinition.class);
        when(news.getTitle()).thenReturn("News & More");
        when(registry.getPortletDefinitionByFname("news")).thenReturn(news);

        final List<FragmentSummary> result = overview.getFragments();

        assertEquals(
                List.of("High", "Low"),
                result.stream().map(FragmentSummary::getName).collect(Collectors.toList()));
        assertEquals("high-lo", result.get(0).getOwnerId());
        assertEquals(80, result.get(0).getPrecedence(), 0);
        assertEquals(List.of("(MEMBER OF 'Staff')"), result.get(0).getAudience());
        assertEquals(List.of("News & More"), result.get(0).getPortlets());
        // Its layout couldn't be loaded
        assertEquals(List.of(), result.get(1).getPortlets());
    }

    private static FragmentDefinition fragment(
            String name, String owner, double precedence, List<Evaluator> evaluators) {
        final FragmentDefinition fragment = mock(FragmentDefinition.class);
        when(fragment.getName()).thenReturn(name);
        when(fragment.getOwnerId()).thenReturn(owner);
        when(fragment.getPrecedence()).thenReturn(precedence);
        when(fragment.getEvaluators()).thenReturn(evaluators);
        return fragment;
    }
}
