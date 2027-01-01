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

import javax.xml.parsers.DocumentBuilderFactory;
import org.apereo.portal.security.IPerson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/**
 * A changed attribute goes into the user's own layout (the PLF), and into the merged layout (the
 * ILF) that the session keeps and the layout API reads.
 */
public class LPAChangeAttributeTest {

    private static final String NODE_ID = "s3";

    private IPerson person;
    private Document plf;
    private Element ilfNode;

    @BeforeEach
    public void setUp() throws Exception {
        final DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        final Document doc = factory.newDocumentBuilder().newDocument();

        // The person's PLF holds the user-owned folder the change is written to.
        plf = factory.newDocumentBuilder().newDocument();
        final Element plfNode = plf.createElement("folder");
        plfNode.setAttribute("ID", NODE_ID);
        plfNode.setIdAttribute("ID", true);
        plfNode.setAttribute("name", "Old");
        plf.appendChild(plfNode);

        person = mock(IPerson.class);
        when(person.getAttribute(Constants.PLF)).thenReturn(plf);

        // The node in the merged layout the portal caches and renders from.
        ilfNode = doc.createElement("folder");
        ilfNode.setAttribute("ID", NODE_ID);
        ilfNode.setAttribute("name", "Old");
    }

    @Test
    public void nameChangeReachesTheMergedLayout() throws Exception {
        new LPAChangeAttribute(NODE_ID, Constants.ATT_NAME, "New", person, ilfNode).perform();

        assertEquals("New", plfValue("name"), "the PLF keeps the new name");
        assertEquals("New", ilfNode.getAttribute("name"), "the merged layout keeps the new name");
    }

    @Test
    public void otherAttributeChangeReachesTheMergedLayout() throws Exception {
        new LPAChangeAttribute(NODE_ID, "dlm:moveAllowed", "false", person, ilfNode).perform();

        assertEquals("false", plfValue("dlm:moveAllowed"), "the PLF keeps the new value");
        assertEquals(
                "false",
                ilfNode.getAttribute("dlm:moveAllowed"),
                "the merged layout keeps the new value");
    }

    private String plfValue(String name) {
        return plf.getElementById(NODE_ID).getAttribute(name);
    }
}
