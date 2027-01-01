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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.io.StringReader;
import java.lang.reflect.Method;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apereo.portal.layout.IUserLayoutStore;
import org.apereo.portal.spring.locator.UserLayoutStoreLocator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;

/** When a node of a layout has to stay with its siblings. */
public class PositionManagerReparentTest {

    private MockedStatic<UserLayoutStoreLocator> layoutStore;

    /** Gives every fragment the same precedence. */
    @BeforeEach
    public void setUp() {
        layoutStore = mockStatic(UserLayoutStoreLocator.class);
        layoutStore
                .when(UserLayoutStoreLocator::getUserLayoutStore)
                .thenReturn(mock(IUserLayoutStore.class));
    }

    @AfterEach
    public void tearDown() {
        layoutStore.close();
    }

    private static final String NAMESPACE = " xmlns:dlm='" + Constants.NS_URI + "'";

    private static Element parse(String xml) throws Exception {
        final DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        return factory.newDocumentBuilder()
                .parse(new InputSource(new StringReader(xml)))
                .getDocumentElement();
    }

    private static String folder(String id, String fragment, boolean mayMove) {
        return "<folder ID='"
                + id
                + "' dlm:fragment='"
                + fragment
                + "' dlm:precedence='80' dlm:moveAllowed='"
                + mayMove
                + "'/>";
    }

    private static boolean mustStay(String node, String view, String... positions)
            throws Exception {
        final StringBuilder set = new StringBuilder("<dlm:positionSet" + NAMESPACE + ">");
        for (final String position : positions) {
            set.append("<dlm:position name='").append(position).append("'/>");
        }
        final Element parent = parse("<folder" + NAMESPACE + ">" + node + "</folder>");
        final Method method =
                PositionManager.class.getDeclaredMethod(
                        "isNotReparentable", NodeInfo.class, Element.class, Element.class);
        method.setAccessible(true);
        return (Boolean)
                method.invoke(
                        null,
                        new NodeInfo((Element) parent.getFirstChild()),
                        parse("<folder" + NAMESPACE + ">" + view + "</folder>"),
                        parse(set + "</dlm:positionSet>"));
    }

    @Test
    public void aLockedNodeStays() throws Exception {
        assertTrue(mustStay(folder("u1l1s2", "1", false), "", "u1l1s2"));
    }

    @Test
    public void aNodeWithoutOnePositionStays() throws Exception {
        final String node = folder("u1l1s2", "1", true);
        assertTrue(mustStay(node, "", "u1l1s3"));
        assertTrue(mustStay(node, "", "u1l1s2", "u1l1s2"));
    }

    @Test
    public void aNodeBeforeALockedSiblingOfItsFragmentStays() throws Exception {
        final String node = folder("u1l1s2", "1", true);
        final String view = folder("u1l1s3", "1", true) + folder("u1l1s4", "1", false);
        assertTrue(mustStay(node, view, "u1l1s2", "u1l1s3", "u1l1s4"));
        // The locked node comes first
        assertFalse(mustStay(node, view, "u1l1s4", "u1l1s2", "u1l1s3"));
    }

    @Test
    public void anIdMayHaveAnApostrophe() throws Exception {
        final String node = folder("amy&apos;s", "1", true);
        final String view = folder("bob&apos;s", "1", false);
        assertTrue(mustStay(node, view, "amy&apos;s", "bob&apos;s"));
        assertFalse(mustStay(node, view, "bob&apos;s", "amy&apos;s"));
    }

    @Test
    public void otherNodesMayMove() throws Exception {
        final String node = folder("u1l1s2", "1", true);
        assertFalse(mustStay(node, folder("u1l1s3", "1", true), "u1l1s2", "u1l1s3"));
        // Not in this part of the view any more
        assertFalse(mustStay(node, "", "u1l1s2", "u1l1s3"));
    }
}
