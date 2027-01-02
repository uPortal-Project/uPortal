/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
// Changed by uPortal (see uPortal-pluto/README.md)
package org.apache.pluto.driver.container;

import java.util.ListResourceBundle;
import java.util.Locale;
import java.util.ResourceBundle;

import org.apache.pluto.container.om.portlet.PortletDefinition;
import org.apache.pluto.container.om.portlet.PortletInfo;
import org.apache.pluto.container.om.portlet.impl.PortletType;
import org.apache.pluto.driver.container.ResourceBundleFactory;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Unit test for the resource bundle factory.
 * @since Jul 30, 2005
 */
public class ResourceBundleFactoryTest extends PlutoTestCase {

    private PortletDefinition validDD;

    @BeforeEach
    public void setUp() throws Exception {
        super.setUp();

        validDD = new PortletType();

        PortletInfo info = validDD.getPortletInfo();
        info.setTitle("Info Title");
        info.setShortTitle("Info Short Title");
        info.setKeywords("Info Keywords");
        validDD.setResourceBundle(TestResourceBundle.class.getName());
    }

    @AfterEach
    public void tearDown() throws Exception {
        super.setUp();
        validDD = null;
    }

    @Test
    public void testGetBundleAllSpecified() {
        ResourceBundleFactory factory = new ResourceBundleFactory(validDD, validDD.getPortletInfo());
        ResourceBundle bundle = factory.getResourceBundle(Locale.getDefault());

        assertEquals("Bundle Title", bundle.getString("javax.portlet.title"));
        assertEquals("Bundle Short Title", bundle.getString("javax.portlet.short-title"));
        assertEquals("Bundle Keywords", bundle.getString("javax.portlet.keywords"));
    }

    @Test
    public void testGetResourceBundleNoBundle() {
        validDD.setResourceBundle(null);
        ResourceBundleFactory factory = new ResourceBundleFactory(validDD, validDD.getPortletInfo());
        ResourceBundle bundle = factory.getResourceBundle(Locale.getDefault());

        assertEquals("Info Title", bundle.getString("javax.portlet.title"));
        assertEquals("Info Short Title", bundle.getString("javax.portlet.short-title"));
        assertEquals("Info Keywords", bundle.getString("javax.portlet.keywords"));
    }

    @Test
    public void testGetResourceBundleNoInfo() {
        ResourceBundleFactory factory = new ResourceBundleFactory(validDD, validDD.getPortletInfo());
        ResourceBundle bundle = factory.getResourceBundle(Locale.getDefault());

        assertEquals("Bundle Title", bundle.getString("javax.portlet.title"));
        assertEquals("Bundle Short Title", bundle.getString("javax.portlet.short-title"));
        assertEquals("Bundle Keywords", bundle.getString("javax.portlet.keywords"));
    }

    @Test
    public void testGetResourceBundleNoBundleNullValues() {
        validDD.setResourceBundle(null);
        validDD.getPortletInfo().setTitle(null);
        validDD.getPortletInfo().setShortTitle(null);
        validDD.getPortletInfo().setKeywords(null);
        ResourceBundleFactory factory = new ResourceBundleFactory(validDD, validDD.getPortletInfo());
        ResourceBundle bundle = factory.getResourceBundle(Locale.getDefault());

        try {
            assertEquals(null, bundle.getString("javax.portlet.title"));
            fail("Exception should have been thrown.");
        }
        catch(Throwable t) {

        }

        try {
            assertEquals(null, bundle.getString("javax.portlet.short-title"));
            fail("Exception should have been throw.");
        }
        catch(Throwable t) {

        }

        try {
            assertEquals(null, bundle.getString("javax.portlet.keywords"));
            fail("Exception should have been thrown.");
        }
        catch(Throwable t) {

        }
    }


    public static class TestResourceBundle extends ListResourceBundle {

        private Object[][] contents = {
            {"javax.portlet.title", "Bundle Title"},
            {"javax.portlet.short-title", "Bundle Short Title"},
            {"javax.portlet.keywords", "Bundle Keywords"}
        };

        protected Object[][] getContents() {
            return contents;
        }
    }



}
