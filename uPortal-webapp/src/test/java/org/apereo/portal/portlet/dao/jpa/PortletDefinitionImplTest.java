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
package org.apereo.portal.portlet.dao.jpa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.MockitoAnnotations.initMocks;

import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.security.provider.PersonImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;

/** Unit tests for PortletDefinitionImpl. */
public class PortletDefinitionImplTest {

    @Mock IPortletType mockType;

    @BeforeEach
    public void setUp() {
        initMocks(this);
    }

    /**
     * Test that when the relevant parameter is present with a valid value, parses alternative
     * maximized URL.
     */
    @Test
    public void testAlternativeMaximizedLinkParsing() {

        final PortletDefinitionImpl portletDefinition =
                new PortletDefinitionImpl(
                        mockType,
                        "fname",
                        "name",
                        "title",
                        "applicationId",
                        "portletName",
                        false /* isFramework */);

        portletDefinition.addParameter("alternativeMaximizedLink", "http://www.google.com");

        assertEquals("http://www.google.com", portletDefinition.getAlternativeMaximizedLink());

        portletDefinition.addParameter("alternativeMaximizedLinkTarget", "_self");

        assertEquals("_self", portletDefinition.getAlternativeMaximizedLinkTarget());

        portletDefinition.removeParameter("alternativeMaximizedLink");

        assertNull(portletDefinition.getAlternativeMaximizedLink());

        portletDefinition.removeParameter("alternativeMaximizedLinkTarget");

        assertNull(portletDefinition.getAlternativeMaximizedLinkTarget());

        portletDefinition.addParameter("alternativeMaximizedLink", "  \t  ");

        assertNull(
                portletDefinition.getAlternativeMaximizedLink(),
                "Whitespace value should have been interpreted as no parameter value.");

        portletDefinition.addParameter("alternativeMaximizedLinkTarget", "  \t  ");

        assertNull(
                portletDefinition.getAlternativeMaximizedLinkTarget(),
                "Whitespace value should have been interpreted as no parameter value.");
    }

    /** MySQL rounds a fraction of a second up, and the portlet would be published in the future. */
    @Test
    public void aStateThatBeginsNowHasNoFractionOfASecond() throws Exception {
        final PortletDefinitionImpl portletDefinition =
                new PortletDefinitionImpl(
                        mockType, "fname", "name", "title", "applicationId", "portletName", false);
        if (System.currentTimeMillis() % 1000 == 0) {
            Thread.sleep(1);
        }

        portletDefinition.updateLifecycleState(PortletLifecycleState.PUBLISHED, new PersonImpl());

        assertEquals(0, portletDefinition.getLifecycle().get(0).getDate().getTime() % 1000);
        assertEquals(PortletLifecycleState.PUBLISHED, portletDefinition.getLifecycleState());
    }
}
