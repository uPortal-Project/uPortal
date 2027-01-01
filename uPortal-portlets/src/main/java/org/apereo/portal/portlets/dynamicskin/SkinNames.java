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
package org.apereo.portal.portlets.dynamicskin;

import java.io.IOException;
import java.io.InputStream;
import java.util.SortedSet;
import java.util.TreeSet;
import javax.portlet.PortletContext;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/** The names of the skins in {@code skinList.xml} */
final class SkinNames {

    private static final Logger logger = LoggerFactory.getLogger(SkinNames.class);

    private static final String SKIN_LIST =
            DynamicRespondrSkinConstants.DEFAULT_RELATIVE_ROOT_FOLDER + "/skinList.xml";

    private SkinNames() {}

    /** No names if the file can't be read */
    static SortedSet<String> read(PortletContext context) {
        final SortedSet<String> names = new TreeSet<>();
        try (InputStream list = context.getResourceAsStream(SKIN_LIST)) {
            final DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            final NodeList keys =
                    factory.newDocumentBuilder().parse(list).getElementsByTagName("skin-key");
            for (int i = 0; i < keys.getLength(); i++) {
                names.add(keys.item(i).getTextContent());
            }
        } catch (SAXException
                | ParserConfigurationException
                | IOException
                | IllegalArgumentException e) {
            logger.error("Can't read the names of the skins from {}", SKIN_LIST, e);
        }
        return names;
    }
}
