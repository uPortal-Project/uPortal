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
package org.apereo.portal.io.xml.pags;

import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupTestGroupDefinition;
import org.apereo.portal.io.xml.crn.AbstractDom4jImporter;
import org.apereo.portal.utils.Tuple;
import org.dom4j.Element;
import org.dom4j.Node;

/**
 * Creates or changes a PAGS group with its tests, without its members. {@link
 * PagsGroupMembersImporter} adds them when all groups exist.
 */
public class PagsGroupImporter extends AbstractDom4jImporter {

    private final PersonAttributesGroupImportHelper helper;

    public PagsGroupImporter(PersonAttributesGroupImportHelper helper) {
        this.helper = helper;
    }

    @Override
    protected void importDataElement(Tuple<String, Element> data) {
        final String name = data.second.valueOf("name");
        helper.addGroup(name, data.second.valueOf("description"));
        helper.dropTestGroupsAndTests(name);
        for (final Node testGroup : data.second.selectNodes("selection-test/test-group")) {
            final IPersonAttributesGroupTestGroupDefinition stored = helper.addTestGroup(name);
            for (final Node test : testGroup.selectNodes("test")) {
                helper.addTest(
                        stored,
                        test.valueOf("attribute-name"),
                        test.valueOf("tester-class"),
                        test.valueOf("test-value"));
            }
        }
    }
}
