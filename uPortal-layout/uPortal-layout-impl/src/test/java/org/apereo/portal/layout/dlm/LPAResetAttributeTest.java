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
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/**
 * A reset removes the user's value from their own layout (the PLF), and puts the fragment's value
 * into the merged layout (the ILF) that the session keeps and the layout API reads.
 */
public class LPAResetAttributeTest {

    @Test
    public void nameResetReachesTheMergedLayout() throws Exception {
        final DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);

        // A fragment node id; the PLF holds no override, so the directive removal is a no-op.
        final String nodeId = Constants.FRAGMENT_ID_USER_PREFIX + "19l1s7";
        final IPerson person = mock(IPerson.class);
        when(person.getAttribute(Constants.PLF))
                .thenReturn(factory.newDocumentBuilder().newDocument());

        final Document doc = factory.newDocumentBuilder().newDocument();
        final Element ilfNode = doc.createElement("folder");
        ilfNode.setAttribute("name", "Edited");

        new LPAResetAttribute(nodeId, Constants.ATT_NAME, "Welcome", person, ilfNode).perform();

        assertEquals(
                "Welcome",
                ilfNode.getAttribute("name"),
                "the merged layout shows the fragment's name again");
    }
}
