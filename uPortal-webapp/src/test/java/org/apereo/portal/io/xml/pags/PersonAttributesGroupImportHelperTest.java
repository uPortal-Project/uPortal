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

import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupDefinition;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupDefinitionDao;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupTestDefinition;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupTestDefinitionDao;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupTestGroupDefinition;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupTestGroupDefinitionDao;
import org.apereo.portal.groups.pags.dao.jpa.JpaPersonAttributesGroupDefinitionDao;
import org.apereo.portal.groups.pags.dao.jpa.JpaPersonAttributesGroupTestDefinitionDao;
import org.apereo.portal.groups.pags.dao.jpa.JpaPersonAttributesGroupTestGroupDefinitionDao;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.apereo.portal.test.CacheRace;
import org.apereo.portal.utils.Tuple;
import org.dom4j.DocumentHelper;
import org.dom4j.Element;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * Imports a PAGS group as {@code PagsGroupImporter} does: each call of the helper has an entity
 * manager of its own. The caches start empty, because each import has a JVM of its own.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaPortalCacheRaceTestContext.xml")
public class PersonAttributesGroupImportHelperTest extends BasePortalJpaDaoTest {

    private static final String GROUP = "imported-group";
    private static final String TESTER =
            "org.apereo.portal.groups.pags.testers.StringEqualsIgnoreCaseTester";

    @Autowired private ApplicationContext applicationContext;

    private IPersonAttributesGroupDefinitionDao groupDao;
    private PersonAttributesGroupImportHelper helper;

    @BeforeEach
    public void createHelper() {
        final AutowireCapableBeanFactory beans = applicationContext.getAutowireCapableBeanFactory();
        groupDao =
                (IPersonAttributesGroupDefinitionDao)
                        beans.createBean(JpaPersonAttributesGroupDefinitionDao.class);
        helper =
                new PersonAttributesGroupImportHelper(
                        groupDao,
                        (IPersonAttributesGroupTestDefinitionDao)
                                beans.createBean(JpaPersonAttributesGroupTestDefinitionDao.class),
                        (IPersonAttributesGroupTestGroupDefinitionDao)
                                beans.createBean(
                                        JpaPersonAttributesGroupTestGroupDefinitionDao.class));
    }

    @Test
    public void aSecondImportReplacesTheTests() {
        importGroup("staff", "faculty");
        assertEquals(Set.of("staff", "faculty"), storedTestValues());

        importGroup("student");
        assertEquals(Set.of("student"), storedTestValues());
        assertEquals(1L, count("PersonAttributesGroupTestGroupDefinitionImpl"), "test groups");
        assertEquals(1L, count("PersonAttributesGroupTestDefinitionImpl"), "tests");
    }

    @Test
    public void aChangedFileReplacesTheTestsAndMembers() throws Exception {
        importFile("first-member", "x", "");
        importFile("second-member", "x", "");
        importFile(GROUP, "old", "first-member");
        assertEquals(Set.of("old"), storedTestValues());
        assertEquals(Set.of("first-member"), storedMembers());

        importFile(GROUP, "new", "second-member");
        assertEquals(Set.of("new"), storedTestValues());
        assertEquals(Set.of("second-member"), storedMembers());
    }

    private void importFile(String name, String testValue, String member) throws Exception {
        final Element file =
                DocumentHelper.parseText(
                                "<pags-group><name>"
                                        + name
                                        + "</name><description>a group from a file</description>"
                                        + "<selection-test><test-group><test>"
                                        + "<attribute-name>affiliation</attribute-name><tester-class>"
                                        + TESTER
                                        + "</tester-class><test-value>"
                                        + testValue
                                        + "</test-value></test></test-group></selection-test><members>"
                                        + (member.isEmpty()
                                                ? ""
                                                : "<member-name>" + member + "</member-name>")
                                        + "</members></pags-group>")
                        .getRootElement();
        final Tuple<String, Element> data = new Tuple<>("test.xml", file);
        evictCaches();
        new PagsGroupImporter(helper).importDataElement(data);
        evictCaches();
        new PagsGroupMembersImporter(helper).importDataElement(data);
    }

    private Set<String> storedMembers() {
        evictCaches();
        return execute(
                () ->
                        groupDao
                                .getPersonAttributesGroupDefinitionByName(GROUP)
                                .iterator()
                                .next()
                                .getMembers()
                                .stream()
                                .map(IPersonAttributesGroupDefinition::getName)
                                .collect(Collectors.toSet()));
    }

    private void importGroup(String... testValues) {
        evictCaches();
        helper.addGroup(GROUP, "a group from a file");
        helper.dropTestGroupsAndTests(GROUP);
        for (String testValue : testValues) {
            helper.addTest(helper.addTestGroup(GROUP), "affiliation", TESTER, testValue);
        }
    }

    /** Also before the base class deletes every entity. */
    @AfterEach
    public void evictCaches() {
        CacheRace.evictAll(getEntityManager().getEntityManagerFactory());
    }

    private Set<String> storedTestValues() {
        evictCaches();
        return execute(
                () -> {
                    final Set<String> values = new TreeSet<>();
                    final IPersonAttributesGroupDefinition group =
                            groupDao.getPersonAttributesGroupDefinitionByName(GROUP)
                                    .iterator()
                                    .next();
                    for (IPersonAttributesGroupTestGroupDefinition testGroup :
                            group.getTestGroups()) {
                        for (IPersonAttributesGroupTestDefinition test : testGroup.getTests()) {
                            values.add(test.getTestValue());
                        }
                    }
                    return values;
                });
    }

    private long count(String entity) {
        return execute(
                () ->
                        getEntityManager()
                                .createQuery("select count(e) from " + entity + " e", Long.class)
                                .getSingleResult());
    }
}
