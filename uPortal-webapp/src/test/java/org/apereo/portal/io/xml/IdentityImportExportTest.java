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
package org.apereo.portal.io.xml;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.google.common.base.Function;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.apereo.portal.ICounterStore;
import org.apereo.portal.io.xml.permission.ExternalPermissionOwner;
import org.apereo.portal.io.xml.ssd.ExternalStylesheetDescriptor;
import org.apereo.portal.io.xml.user.Attribute;
import org.apereo.portal.io.xml.user.UserType;
import org.apereo.portal.persondir.ILocalAccountDao;
import org.apereo.portal.persondir.ILocalAccountPerson;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.apereo.portal.test.TimeZoneTestUtils;
import org.apereo.portal.utils.Tuple;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.w3c.dom.Element;

@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:/org/apereo/portal/io/xml/importExportTestContext.xml")
public class IdentityImportExportTest extends BasePortalJpaDaoTest {
    private static final TimeZoneTestUtils TIME_ZONE_TEST_UTILS = new TimeZoneTestUtils();

    @BeforeAll
    public static void setupTZ() {
        TIME_ZONE_TEST_UTILS.beforeTest();
    }

    @AfterAll
    public static void cleanupTZ() {
        TIME_ZONE_TEST_UTILS.afterTest();
    }

    @Autowired private DataSource dataSource;

    @jakarta.annotation.Resource(name = "stylesheetDescriptorImporterExporter")
    private IDataImporter<ExternalStylesheetDescriptor> stylesheetDescriptorImporter;

    @jakarta.annotation.Resource(name = "stylesheetDescriptorImporterExporter")
    private IDataExporter<ExternalStylesheetDescriptor> stylesheetDescriptorExporter;

    @jakarta.annotation.Resource(name = "userImporterExporter")
    private IDataImporter<UserType> userImporter;

    @jakarta.annotation.Resource(name = "userImporterExporter")
    private IDataExporter<UserType> userExporter;

    @jakarta.annotation.Resource(name = "permissionOwnerImporterExporter")
    private IDataImporter<ExternalPermissionOwner> permissionOwnerImporter;

    @jakarta.annotation.Resource(name = "permissionOwnerImporterExporter")
    private IDataExporter<ExternalPermissionOwner> permissionOwnerExporter;

    @jakarta.annotation.Resource(name = "fragmentDefinitionImporter")
    private IDataImporter<Tuple<String, Element>> fragmentDefinitionImporter;

    @jakarta.annotation.Resource(name = "fragmentDefinitionExporter")
    private IDataExporter<Tuple<String, org.dom4j.Element>> fragmentDefinitionExporter;

    @Autowired private ILocalAccountDao localAccountDao;
    @Autowired private ICounterStore counterStore;
    private int counter = 0;

    protected void runSql(final String sql) {
        // ResourceDatabasePopulator exists in Spring 4.3 and 5.3; JdbcTestUtils.executeSqlScript
        // does not exist in 5
        new ResourceDatabasePopulator(new ByteArrayResource(sql.getBytes())).execute(dataSource);
    }

    @BeforeEach
    public void setup() {
        counter = 0;
        when(counterStore.getNextId(anyString()))
                .thenAnswer(
                        new Answer<Integer>() {
                            @Override
                            public Integer answer(InvocationOnMock invocation) throws Throwable {
                                return counter++;
                            }
                        });

        // Needed for user import/export test
        runSql(
                "CREATE TABLE UP_USER\n"
                        + "(\n"
                        + "   USER_ID integer,\n"
                        + "   USER_NAME varchar(1000),\n"
                        + "   USER_DFLT_LAY_ID integer,\n"
                        + "   NEXT_STRUCT_ID integer,\n"
                        + "   LST_CHAN_UPDT_DT timestamp,\n"
                        + "   CONSTRAINT SYS_IDX_01 PRIMARY KEY (USER_ID)\n"
                        + ");");
        runSql(
                "CREATE TABLE UP_LAYOUT_STRUCT\n"
                        + "(\n"
                        + "   USER_ID integer NOT NULL,\n"
                        + "   LAYOUT_ID integer NOT NULL,\n"
                        + "   STRUCT_ID integer NOT NULL,\n"
                        + "   NEXT_STRUCT_ID integer,\n"
                        + "   CHLD_STRUCT_ID integer,\n"
                        + "   EXTERNAL_ID varchar(1000),\n"
                        + "   CHAN_ID integer,\n"
                        + "   NAME varchar(1000),\n"
                        + "   TYPE varchar(1000),\n"
                        + "   HIDDEN varchar(1000),\n"
                        + "   IMMUTABLE varchar(1000),\n"
                        + "   UNREMOVABLE varchar(1000),\n"
                        + "   CONSTRAINT SYS_IDX_03 PRIMARY KEY (LAYOUT_ID,USER_ID,STRUCT_ID)\n"
                        + ");");
    }

    @AfterEach
    public void cleanup() {
        runSql("DROP TABLE UP_USER");
        runSql("DROP TABLE UP_LAYOUT_STRUCT");
    }

    @Test
    public void testStylesheetDescriptor40ImportExport() throws Exception {
        final ClassPathResource stylesheetDescriptorResource =
                new ClassPathResource(
                        "/org/apereo/portal/io/xml/ssd/test_4-0.stylesheet-descriptor.xml");

        IdentityImportExportTestUtilities.testIdentityImportExport(
                this.transactionOperations,
                this.stylesheetDescriptorImporter,
                this.stylesheetDescriptorExporter,
                stylesheetDescriptorResource,
                new Function<ExternalStylesheetDescriptor, String>() {

                    @Override
                    public String apply(ExternalStylesheetDescriptor input) {
                        return input.getName();
                    }
                });
    }

    @Test
    public void testPermissionOwner40ImportExport() throws Exception {
        final ClassPathResource permissionOwnerResource =
                new ClassPathResource(
                        "/org/apereo/portal/io/xml/permission-owner/test_4-0.permission-owner.xml");

        IdentityImportExportTestUtilities.testIdentityImportExport(
                this.transactionOperations,
                this.permissionOwnerImporter,
                this.permissionOwnerExporter,
                permissionOwnerResource,
                new Function<ExternalPermissionOwner, String>() {

                    @Override
                    public String apply(ExternalPermissionOwner input) {
                        return input.getFname();
                    }
                });
    }

    @Test
    public void testUser40ImportExport() throws Exception {
        final ClassPathResource dataResource =
                new ClassPathResource("/org/apereo/portal/io/xml/user/test_4-0.user.xml");

        IdentityImportExportTestUtilities.<UserType>testIdentityImportExport(
                this.transactionOperations,
                this.userImporter,
                this.userExporter,
                dataResource,
                new Function<UserType, String>() {
                    @Override
                    public String apply(UserType input) {
                        return input.getUsername();
                    }
                });
    }

    /** An attribute that the file doesn't have goes, whoever set it. */
    @Test
    public void theFileOfAnExistingUserReplacesTheAttributes() {
        importUser(
                attribute("givenName", "Several"),
                attribute("mail", "a@example.org", "b@example.org"),
                attribute("department", "Physics", "Math"));
        // As on the user's own account page
        this.executeInTransaction(
                () -> {
                    final ILocalAccountPerson account = localAccountDao.getPerson("several");
                    account.setAttribute("telephoneNumber", "1", "2", "3");
                    return localAccountDao.updateAccount(account);
                });

        importUser(
                attribute("title", "Dr"),
                attribute("mail", "c@example.org", "d@example.org", "e@example.org"),
                attribute("givenName", "Several"));

        final Map<String, List<String>> expected = new HashMap<>();
        expected.put("title", Arrays.asList("Dr"));
        expected.put("mail", Arrays.asList("c@example.org", "d@example.org", "e@example.org"));
        expected.put("givenName", Arrays.asList("Several"));
        assertEquals(expected, exportedAttributes());

        importUser();
        assertEquals(new HashMap<>(), exportedAttributes());
    }

    /** The names of attributes are compared with their case. */
    @Test
    public void anAttributeWhoseNameHasAnotherCaseIsReplacedToo() {
        importUser(attribute("telephoneNumber", "1"));

        importUser(attribute("telephonenumber", "2"));

        assertEquals(
                Collections.singletonMap("telephonenumber", Arrays.asList("2")),
                exportedAttributes());
    }

    @Test
    public void aFileWithoutPasswordAndAttributesRemovesTheAccount() {
        importUser(attribute("givenName", "Several"));
        assertNotNull(this.execute(() -> localAccountDao.getPerson("several")));

        importUserWithPassword(null);

        assertNull(this.execute(() -> localAccountDao.getPerson("several")));
    }

    @Test
    public void theImportOfAnExportRemovesADateThatTheExportDoesNotHave() {
        importUser(attribute("givenName", "Several"));
        final UserType exported = this.execute(() -> userExporter.exportData("several"));
        this.executeInTransaction(
                () -> {
                    final ILocalAccountPerson account = localAccountDao.getPerson("several");
                    account.setLastPasswordChange(new Date());
                    return localAccountDao.updateAccount(account);
                });

        this.executeInTransaction(
                () -> {
                    userImporter.importData(exported);
                    return null;
                });

        assertNull(this.execute(() -> userExporter.exportData("several").getLastPasswordChange()));
    }

    private void importUser(Attribute... attributes) {
        importUserWithPassword("(MD5)hash", attributes);
    }

    private void importUserWithPassword(String password, Attribute... attributes) {
        final UserType user = new UserType();
        user.setUsername("several");
        user.setPassword(password);
        user.getAttributes().addAll(Arrays.asList(attributes));
        this.executeInTransaction(
                () -> {
                    userImporter.importData(user);
                    return null;
                });
    }

    private static Attribute attribute(String name, String... values) {
        final Attribute attribute = new Attribute();
        attribute.setName(name);
        attribute.getValues().addAll(Arrays.asList(values));
        return attribute;
    }

    private Map<String, List<String>> exportedAttributes() {
        return this.execute(
                () -> {
                    final Map<String, List<String>> attributes = new HashMap<>();
                    for (Attribute attribute : userExporter.exportData("several").getAttributes()) {
                        attributes.put(attribute.getName(), attribute.getValues());
                    }
                    return attributes;
                });
    }

    @Test
    public void testFragmentDefinition31ImportExport() throws Exception {
        final ClassPathResource dataResource =
                new ClassPathResource(
                        "/org/apereo/portal/io/xml/fragment-definition/academic-tab_5-0.fragment-definition.xml");

        IdentityImportExportTestUtilities.testIdentityImportExport(
                this.transactionOperations,
                this.fragmentDefinitionImporter,
                this.fragmentDefinitionExporter,
                dataResource,
                input -> "Academics Tab");
    }
}
