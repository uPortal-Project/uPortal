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
package org.apereo.portal.portlets.permissionsadmin;

import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.stream.Collectors;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class AssignmentTest {

    private Assignment assignment;

    private JsonEntityBean buildJsonGroupEntityBean() {
        JsonEntityBean groupBean = new JsonEntityBean();
        groupBean.setEntityType(EntityEnum.GROUP.toString());
        groupBean.setId("group101");
        groupBean.setName("test");
        groupBean.setDescription("Testing group bean");

        return groupBean;
    }

    @BeforeEach
    public void setup() {
        String principal = "principal";
        JsonEntityBean principalBean = buildJsonGroupEntityBean();
        assignment = new Assignment(principal, principalBean);
    }

    @Test
    public void testAddChild() {
        String principal = "principal1";
        JsonEntityBean principalBean = buildJsonGroupEntityBean();
        Assignment newAssignment = assignment.addChild(new Assignment(principal, principalBean));
        Assertions.assertEquals(1L, newAssignment.getChildren().size());
    }

    @Test
    public void keepsChildrenWithTheSameName() {
        for (final String id : Arrays.asList("group2", "group1")) {
            final JsonEntityBean bean = buildJsonGroupEntityBean();
            bean.setId(id);
            assignment.addChild(new Assignment("3." + id, bean));
        }
        Assertions.assertEquals(
                Arrays.asList("3.group1", "3.group2"),
                assignment.getChildren().stream()
                        .map(Assignment::getPrincipalId)
                        .collect(Collectors.toList()));
    }

    @Test
    public void testAddChildNull() {
        assertThrows(IllegalArgumentException.class, () -> assignment.addChild(null));
    }

    @Test
    public void testFindDescendantOrSelfIfExistsForNull() {
        assertThrows(
                IllegalArgumentException.class,
                () -> this.assignment.findDescendantOrSelfIfExists(null));
    }

    @Test
    public void testFindDescendantOrSelfIfExists() {
        JsonEntityBean bean = buildJsonGroupEntityBean();
        Assignment newAssignment = this.assignment.findDescendantOrSelfIfExists(bean);
        Assertions.assertNotNull(newAssignment);
    }
}
