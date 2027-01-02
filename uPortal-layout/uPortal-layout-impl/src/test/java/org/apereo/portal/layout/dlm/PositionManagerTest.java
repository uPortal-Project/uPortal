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

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apereo.portal.layout.IUserLayoutStore;
import org.apereo.portal.spring.locator.UserLayoutStoreLocator;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

public class PositionManagerTest {

    private UserLayoutStoreLocator locator;
    private Document document;

    @Before
    public void setUp() throws Exception {
        final IUserLayoutStore store = mock(IUserLayoutStore.class);
        when(store.getFragmentPrecedence(anyLong()))
                .thenAnswer(i -> i.<Long>getArgument(0).doubleValue());
        locator = new UserLayoutStoreLocator(store);
        locator.afterPropertiesSet();
        document = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
    }

    @After
    public void tearDown() throws Exception {
        locator.destroy();
    }

    /** The user's own tabs go to the right of a fragment's locked tab, and keep their order */
    @Test
    public void allTabsWithLowerPrecedenceGoAfterALockedOne() {
        final List<NodeInfo> order =
                new ArrayList<>(
                        Arrays.asList(
                                tab("mine", "", false),
                                tab("new", "", false),
                                tab("locked", "50", true),
                                tab("last", "", false)));

        PositionManager.applyLowerPrecedence(order);
        assertEquals(Arrays.asList("locked", "mine", "new", "last"), ids(order));

        // As at the next sign-in
        PositionManager.applyLowerPrecedence(order);
        assertEquals(Arrays.asList("locked", "mine", "new", "last"), ids(order));
    }

    @Test
    public void tabsWithHigherPrecedenceStayBeforeALockedOne() {
        final List<NodeInfo> order =
                new ArrayList<>(
                        Arrays.asList(
                                tab("mine", "", false),
                                tab("higher", "80", false),
                                tab("low", "20", true),
                                tab("new", "", false),
                                tab("locked", "50", true)));

        PositionManager.applyLowerPrecedence(order);
        assertEquals(Arrays.asList("higher", "locked", "low", "mine", "new"), ids(order));
    }

    private NodeInfo tab(String id, String fragment, boolean locked) {
        final Element tab = document.createElement("folder");
        tab.setAttribute(Constants.ATT_ID, id);
        tab.setAttribute(Constants.ATT_FRAGMENT, fragment);
        tab.setAttribute(Constants.ATT_MOVE_ALLOWED, locked ? "false" : "true");
        return new NodeInfo(tab);
    }

    private static List<String> ids(List<NodeInfo> order) {
        return order.stream().map(NodeInfo::getId).collect(Collectors.toList());
    }
}
