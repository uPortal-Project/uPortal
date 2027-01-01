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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupDefinitionDao;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupTestGroupDefinition;
import org.apereo.portal.groups.pags.dao.jpa.JpaPersonAttributesGroupDefinitionDao;
import org.apereo.portal.groups.pags.dao.jpa.JpaPersonAttributesGroupTestDefinitionDao;
import org.apereo.portal.groups.pags.dao.jpa.JpaPersonAttributesGroupTestGroupDefinitionDao;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.AnnotationConfigUtils;
import org.springframework.context.support.GenericXmlApplicationContext;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/** Two exports of the same PAGS group must be the same file: sites keep them in version control. */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = PagsExportOrderTest.CONTEXT)
public class PagsExportOrderTest extends BasePortalJpaDaoTest {

    static final String CONTEXT = "classpath:jpaPortalCacheRaceTestContext.xml";
    private static final String GROUP = "Ordered";

    @Autowired private ApplicationContext context;

    private static <T> T bean(ApplicationContext context, Class<T> type) {
        return context.getAutowireCapableBeanFactory().createBean(type);
    }

    @Test
    public void twoStartsExportTheSameFile() {
        importGroup();
        final String first = exportAfterAStart();
        assertEquals(first, exportAfterAStart());
    }

    private void importGroup() {
        final IPersonAttributesGroupDefinitionDao groups =
                bean(context, JpaPersonAttributesGroupDefinitionDao.class);
        final PersonAttributesGroupImportHelper helper =
                new PersonAttributesGroupImportHelper(
                        groups,
                        bean(context, JpaPersonAttributesGroupTestDefinitionDao.class),
                        bean(context, JpaPersonAttributesGroupTestGroupDefinitionDao.class));
        executeInTransaction(() -> helper.addGroup(GROUP, "Ordered"));
        // The last two test groups are the same
        for (List<String> values :
                Arrays.asList(
                        Arrays.asList("student4", "faculty4", "staff4", "x4"),
                        Arrays.asList("value0"),
                        Arrays.asList("value2"),
                        Arrays.asList("value3"),
                        Arrays.asList("value5"),
                        Arrays.asList("value6"),
                        Arrays.asList("value8"),
                        Arrays.asList("value8"))) {
            executeInTransaction(
                    () -> {
                        final IPersonAttributesGroupTestGroupDefinition testGroup =
                                helper.addTestGroup(GROUP);
                        for (String value : values) {
                            helper.addTest(
                                    testGroup,
                                    "username",
                                    "org.apereo.portal.groups.pags.testers.StringEqualsTester",
                                    value);
                        }
                        return null;
                    });
        }
        for (String member : Arrays.asList("Students", "Faculty", "Staff", "Guests")) {
            executeInTransaction(() -> helper.addGroup(member, member));
            executeInTransaction(
                    () -> {
                        helper.addGroupMember(GROUP, member);
                        return null;
                    });
        }
    }

    /** Exports with empty caches, and again from the caches. */
    private String exportAfterAStart() {
        try (GenericXmlApplicationContext started = new GenericXmlApplicationContext()) {
            AnnotationConfigUtils.registerAnnotationConfigProcessors(started);
            started.load(CONTEXT);
            started.refresh();
            final PersonAttributesGroupStoreExporter exporter =
                    new PersonAttributesGroupStoreExporter();
            exporter.setpersonAttributesGroupDefinitionDao(
                    bean(started, JpaPersonAttributesGroupDefinitionDao.class));
            final PagsExportOrderTest test = bean(started, PagsExportOrderTest.class);
            final String fromTheDatabase =
                    test.execute(() -> exporter.exportDataElement(GROUP).asXML());
            assertEquals(
                    fromTheDatabase,
                    test.execute(() -> exporter.exportDataElement(GROUP).asXML()),
                    "read from the cache");
            return fromTheDatabase;
        }
    }
}
