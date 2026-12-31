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
package org.apereo.portal.security.provider;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.apereo.portal.RDBMUserIdentityStore;
import org.apereo.portal.RemovalOfAUserTest;
import org.apereo.portal.io.xml.crn.AbstractDom4jImporter;
import org.apereo.portal.layout.dao.IStylesheetUserPreferencesDao;
import org.apereo.portal.permission.IPermissionActivity;
import org.apereo.portal.permission.IPermissionOwner;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.permission.target.IPermissionTarget;
import org.apereo.portal.permission.target.IPermissionTargetProvider;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.apereo.portal.persondir.ILocalAccountDao;
import org.apereo.portal.portlet.dao.IPortletEntityDao;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPermissionPolicy;
import org.apereo.portal.security.IPermissionSet;
import org.apereo.portal.security.IPermissionStore;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.PersonFactory;
import org.apereo.portal.utils.Tuple;
import org.dom4j.DocumentException;
import org.dom4j.DocumentHelper;
import org.dom4j.Element;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Writes to UP_PERMISSION that don't go through {@link AuthorizationImpl}: the permission imports
 * of importExportContext.xml, with their real scripts, and the removal of a user. Each test caches
 * a decision and the permission set it comes from, makes the write and checks again. In every write
 * another request checks between the last statement and the commit. It still reads the old
 * permissions, and its answer must not stay either.
 */
public class PermissionWritesOutsideTheServiceTest {

    private static final String OWNER = "UP_SYSTEM";
    private static final String ACTIVITY = "VIEW";
    private static final String TARGET = "target1";
    private static final String STUDENT = "student";
    private static final int STUDENT_ID = 7;

    private EmbeddedDatabase dataSource;
    private JdbcTemplate jdbc;
    private CommitHook transactionManager;
    private DefaultListableBeanFactory beanFactory;
    private AuthorizationImpl authorization;
    private RDBMUserIdentityStore identityStore;
    private IAuthorizationPrincipal student;
    private final AtomicInteger reads = new AtomicInteger();

    /** Stops before the real commit, and can lose the database's answer to it. */
    private static final class CommitHook extends DataSourceTransactionManager {
        private Runnable beforeCommit = () -> {};
        private boolean loseAnswer;
        private int commits;

        CommitHook(EmbeddedDatabase dataSource) {
            super(dataSource);
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            beforeCommit.run();
            super.doCommit(status);
            commits++;
            if (loseAnswer) {
                throw new TransactionSystemException("the answer to the commit is lost");
            }
        }
    }

    @BeforeEach
    public void setUp() {
        dataSource =
                new EmbeddedDatabaseBuilder()
                        .generateUniqueName(true)
                        .setType(EmbeddedDatabaseType.HSQL)
                        .build();
        jdbc = new JdbcTemplate(dataSource);
        // Another connection reads the committed rows while a transaction is open
        jdbc.execute("SET DATABASE TRANSACTION CONTROL MVCC");
        jdbc.execute(
                "CREATE TABLE UP_ENTITY_TYPE (ENTITY_TYPE_ID INTEGER, ENTITY_TYPE_NAME VARCHAR(255))");
        jdbc.execute(
                "CREATE TABLE UP_PERMISSION (OWNER VARCHAR(255), PRINCIPAL_TYPE INTEGER,"
                        + " PRINCIPAL_KEY VARCHAR(255), ACTIVITY VARCHAR(255), TARGET VARCHAR(255),"
                        + " PERMISSION_TYPE VARCHAR(255))");
        jdbc.execute(RemovalOfAUserTest.PERMISSION_OWNER_TABLE);
        jdbc.execute(RemovalOfAUserTest.PERMISSION_ACTIVITY_TABLE);
        jdbc.execute("CREATE TABLE UP_USER (USER_ID INTEGER, USER_NAME VARCHAR(100))");
        jdbc.execute("CREATE TABLE UP_GROUP (GROUP_ID INTEGER, ENTITY_TYPE_ID INTEGER)");
        jdbc.execute(
                "CREATE TABLE UP_GROUP_MEMBERSHIP (GROUP_ID INTEGER, MEMBER_KEY VARCHAR(255),"
                        + " MEMBER_IS_GROUP CHAR(1))");
        for (String table :
                new String[] {
                    "UP_USER_LAYOUT",
                    "UP_USER_PROFILE",
                    "UP_LAYOUT_PARAM",
                    "UP_LAYOUT_STRUCT",
                    "UP_USER_LOCALE"
                }) {
            jdbc.execute("CREATE TABLE " + table + " (USER_ID INTEGER)");
        }
        jdbc.update("INSERT INTO UP_ENTITY_TYPE VALUES (2, ?)", IPerson.class.getName());
        jdbc.update("INSERT INTO UP_USER VALUES (?, ?)", STUDENT_ID, STUDENT);
        transactionManager = new CommitHook(dataSource);

        student = mock(IAuthorizationPrincipal.class);
        when(student.getKey()).thenReturn(STUDENT);
        when(student.getType()).thenReturn((Class) IPerson.class);
        when(student.getPrincipalString()).thenReturn("2." + STUDENT);
        authorization = authorization();

        beanFactory = new DefaultListableBeanFactory();
        beanFactory.registerSingleton("PortalDb", dataSource);
        beanFactory.registerSingleton("transactionManager", transactionManager);
        beanFactory.registerSingleton("authorizationService", authorization);
        new XmlBeanDefinitionReader(beanFactory)
                .loadBeanDefinitions("classpath:/properties/contexts/importExportContext.xml");

        new PersonFactory().init();
        final IPortletEntityDao portletEntityDao = mock(IPortletEntityDao.class);
        when(portletEntityDao.getPortletEntitiesForUser(anyInt()))
                .thenReturn(Collections.emptySet());
        identityStore = new RDBMUserIdentityStore();
        identityStore.setDataSource(dataSource);
        identityStore.setPlatformTransactionManager(transactionManager);
        identityStore.setPortletEntityDao(portletEntityDao);
        identityStore.setStylesheetUserPreferencesDao(mock(IStylesheetUserPreferencesDao.class));
        identityStore.setLocalAccountDao(mock(ILocalAccountDao.class));
        identityStore.setAuthorizationService(authorization);
    }

    @AfterEach
    public void tearDown() {
        beanFactory.destroySingletons();
        dataSource.shutdown();
    }

    /** The real service over UP_PERMISSION, with the caches it has in the portal. */
    private AuthorizationImpl authorization() {
        final Map<String, IPermissionSet> permissionSets = new ConcurrentHashMap<>();
        final AuthorizationImpl service =
                new AuthorizationImpl() {
                    // The portal looks these up through static locators

                    @Override
                    public String getPrincipalString(IAuthorizationPrincipal principal) {
                        return principal.getPrincipalString();
                    }

                    @Override
                    protected IPermissionSet cacheGet(IAuthorizationPrincipal principal) {
                        return permissionSets.get(principal.getPrincipalString());
                    }

                    @Override
                    protected void cacheAdd(IPermissionSet permissionSet) {
                        permissionSets.put(student.getPrincipalString(), permissionSet);
                    }
                };
        service.setCacheManager(new ConcurrentMapCacheManager());
        service.setCachePermissions(true);

        final IPermissionStore store = mock(IPermissionStore.class);
        when(store.select(any(), any(), any(), any(), any())).thenAnswer(call -> readPermissions());
        service.setPermissionStore(store);

        final IPermissionOwnerDao owners = mock(IPermissionOwnerDao.class);
        final IPermissionActivity activity = mock(IPermissionActivity.class);
        when(activity.getTargetProviderKey()).thenReturn("targets");
        when(owners.getPermissionOwner(anyString())).thenReturn(mock(IPermissionOwner.class));
        when(owners.getPermissionActivity(anyString(), anyString())).thenReturn(activity);
        final IPermissionTargetProvider provider = mock(IPermissionTargetProvider.class);
        when(provider.getTarget(anyString())).thenReturn(mock(IPermissionTarget.class));
        final IPermissionTargetProviderRegistry registry =
                mock(IPermissionTargetProviderRegistry.class);
        when(registry.getTargetProvider("targets")).thenReturn(provider);
        service.setPermissionOwner(owners);
        service.setNonEntityPermissionTargetProviders(Collections.singleton("targets"));
        ReflectionTestUtils.setField(service, "permissionOwnerDao", owners);
        ReflectionTestUtils.setField(service, "targetProviderRegistry", registry);

        final IPermissionPolicy policy = mock(IPermissionPolicy.class);
        when(policy.doesPrincipalHavePermission(any(), any(), any(), any(), any()))
                .thenAnswer(call -> permissionsFrom(call.getArgument(0)).length > 0);
        service.setDefaultPermissionPolicy(policy);
        return service;
    }

    private IPermission[] readPermissions() {
        reads.incrementAndGet();
        return jdbc.query(
                        "SELECT * FROM UP_PERMISSION WHERE PRINCIPAL_KEY = ?",
                        (row, number) -> {
                            final IPermission permission =
                                    new PermissionImpl(row.getString("OWNER"));
                            permission.setPrincipal("2." + row.getString("PRINCIPAL_KEY"));
                            permission.setActivity(row.getString("ACTIVITY"));
                            permission.setTarget(row.getString("TARGET"));
                            permission.setType(row.getString("PERMISSION_TYPE"));
                            return permission;
                        },
                        STUDENT)
                .toArray(new IPermission[0]);
    }

    private IPermission[] permissionsFrom(IAuthorizationService service) {
        return service.getPermissionsForPrincipal(student, OWNER, ACTIVITY, TARGET);
    }

    private boolean check() {
        return authorization.doesPrincipalHavePermission(student, OWNER, ACTIVITY, TARGET);
    }

    /**
     * Caches the decision and the permission set. Another request caches them again just before the
     * outermost commit, when it still reads the old permissions.
     */
    private void cacheNowAndBeforeTheCommit(boolean before) {
        cache(before);
        transactionManager.beforeCommit =
                () -> CompletableFuture.runAsync(() -> cache(before)).join();
    }

    private void cache(boolean expected) {
        assertEquals(expected, check());
        final int readBefore = reads.get();
        assertEquals(expected, check());
        assertEquals(expected ? 1 : 0, permissionsFrom(authorization).length);
        assertEquals(readBefore, reads.get(), "the permission set is cached");
    }

    private void assertAnswers(boolean expected) {
        assertEquals(1, transactionManager.commits, "the write was one transaction");
        assertEquals(expected ? 1 : 0, permissionsFrom(authorization).length, "the permission set");
        assertEquals(expected, check(), "the decision");
    }

    private void grant() {
        jdbc.update(
                "INSERT INTO UP_PERMISSION (OWNER, PRINCIPAL_TYPE, PRINCIPAL_KEY, ACTIVITY, TARGET,"
                        + " PERMISSION_TYPE) VALUES (?, 2, ?, ?, ?, 'GRANT')",
                OWNER,
                STUDENT,
                ACTIVITY,
                TARGET);
    }

    private void importSet(String importer) {
        importData(
                importer,
                "<permission-set><owner>UP_SYSTEM</owner>"
                        + "<principal-type>org.apereo.portal.security.IPerson</principal-type>"
                        + "<principal><literal>student</literal></principal>"
                        + "<activity>VIEW</activity>"
                        + "<target permission-type=\"GRANT\"><literal>target1</literal></target>"
                        + "</permission-set>");
    }

    private void importData(String importer, String xml) {
        final Element element;
        try {
            element = DocumentHelper.parseText(xml).getRootElement();
        } catch (DocumentException e) {
            throw new AssertionError(e);
        }
        beanFactory
                .getBean(importer, AbstractDom4jImporter.class)
                .importData(new Tuple<>("test.xml", element));
    }

    private void inTransaction(Runnable write) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> write.run());
    }

    @Test
    public void theNextCheckSeesAnImportedPermissionSet() {
        cacheNowAndBeforeTheCommit(false);

        importSet("permissionSet50Importer");

        assertAnswers(true);
    }

    @Test
    public void theNextCheckSeesAPermissionSetImportedInTheOlderFormat() {
        cacheNowAndBeforeTheCommit(false);

        importSet("permissionSet31Importer");

        assertAnswers(true);
    }

    @Test
    public void theNextCheckSeesAnImportedSinglePermission() {
        cacheNowAndBeforeTheCommit(false);

        importData(
                "permission26Importer",
                "<permission><owner>UP_SYSTEM</owner>"
                        + "<principal-type>org.apereo.portal.security.IPerson</principal-type>"
                        + "<principal><literal>student</literal></principal>"
                        + "<activity>VIEW</activity><target><literal>target1</literal></target>"
                        + "<permission-type>GRANT</permission-type></permission>");

        assertAnswers(true);
    }

    @Test
    public void theNextCheckSeesAnImportWithinACallersTransaction() {
        cacheNowAndBeforeTheCommit(false);

        inTransaction(() -> importSet("permissionSet50Importer"));

        assertAnswers(true);
    }

    @Test
    public void theNextCheckSeesAnImportWhoseCommitIsUncertain() {
        cacheNowAndBeforeTheCommit(false);
        transactionManager.loseAnswer = true;

        assertThrows(RuntimeException.class, () -> importSet("permissionSet50Importer"));

        assertAnswers(true);
    }

    @Test
    public void theNextCheckDoesNotSeeAnImportThatWasRolledBack() {
        cache(false);

        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status -> {
                            importSet("permissionSet50Importer");
                            assertTrue(check(), "the transaction sees its own write");
                            status.setRollbackOnly();
                        });

        assertEquals(0, permissionsFrom(authorization).length);
        assertEquals(false, check());
    }

    @Test
    public void theNextCheckSeesTheRemovalOfAUserByName() {
        grant();
        cacheNowAndBeforeTheCommit(true);

        identityStore.removePortalUID(STUDENT);

        assertAnswers(false);
    }

    /** The removal by id runs the one by name within its own transaction. */
    @Test
    public void theNextCheckSeesTheRemovalOfAUserById() {
        grant();
        cacheNowAndBeforeTheCommit(true);

        identityStore.removePortalUID(STUDENT_ID);

        assertAnswers(false);
    }

    @Test
    public void theNextCheckSeesTheRemovalOfAUserWithinACallersTransaction() {
        grant();
        cacheNowAndBeforeTheCommit(true);

        inTransaction(() -> identityStore.removePortalUID(STUDENT));

        assertAnswers(false);
    }

    @Test
    public void theNextCheckSeesTheRemovalOfAUserWhoseCommitIsUncertain() {
        grant();
        cacheNowAndBeforeTheCommit(true);
        transactionManager.loseAnswer = true;

        assertThrows(
                TransactionSystemException.class, () -> identityStore.removePortalUID(STUDENT_ID));

        assertAnswers(false);
    }
}
