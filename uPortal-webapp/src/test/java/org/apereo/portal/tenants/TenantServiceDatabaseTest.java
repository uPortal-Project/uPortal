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
package org.apereo.portal.tenants;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.apereo.portal.events.IPortalTenantEventFactory;
import org.apereo.portal.i18n.ILocaleStore;
import org.apereo.portal.i18n.LocaleManager;
import org.apereo.portal.i18n.LocaleManagerFactory;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.tenants.TenantOperationResponse.Result;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.apereo.portal.url.IPortalRequestUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionStatus;

/**
 * What {@link TenantService} stores. A step before the one that stores the tenant does its own
 * transactions, as the import of the template data does. Each operation runs in one persistence
 * context, as a request does.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaPortalTestApplicationContext.xml")
public class TenantServiceDatabaseTest extends BasePortalJpaDaoTest {

    private static final String FNAME = "physics";
    private static final String ORG = "tenantOrg";

    @Autowired private ITenantDao tenantDao;

    private final TenantService service = new TenantService();
    private final List<TenantOperationResponse> responses = new ArrayList<>();
    private Result importResult = Result.SUCCESS;
    private boolean rollBack;

    @BeforeEach
    public void setUp() {
        final IPortalRequestUtils requestUtils = mock(IPortalRequestUtils.class);
        final LocaleManager localeManager = mock(LocaleManager.class);
        when(localeManager.getLocales()).thenReturn(List.of(Locale.ENGLISH));
        final LocaleManagerFactory localeManagerFactory = mock(LocaleManagerFactory.class);
        when(localeManagerFactory.createLocaleManager(any(), any())).thenReturn(localeManager);
        final ILocaleStore localeStore = mock(ILocaleStore.class);
        when(localeStore.getUserLocales(any())).thenReturn(new Locale[0]);

        final JpaPersistenceTenantOperationsListener persistence =
                new JpaPersistenceTenantOperationsListener();
        set(persistence, "tenantDao", tenantDao);
        set(persistence, "portalRequestUtils", requestUtils);
        set(persistence, "personManager", mock(IPersonManager.class));
        set(persistence, "localeStore", localeStore);
        set(persistence, "localeManagerFactory", localeManagerFactory);
        set(persistence, "messageSource", mock(MessageSource.class));

        set(service, "tenantDao", tenantDao);
        set(service, "tenantOperationsListeners", List.of(new ImportListener(), persistence));
        set(service, "portalRequestUtils", requestUtils);
        set(service, "tenantEventFactory", mock(IPortalTenantEventFactory.class));
        service.init();
    }

    @Test
    public void storesWhatEveryStepAccepted() {
        create();
        assertEquals("first", storedOrg());

        update("second");
        assertEquals("second", storedOrg());
        assertEquals("amy", stored().getAttribute("adminContactUsername"));

        execute(
                () -> {
                    service.deleteTenantByFName(FNAME, responses);
                    return null;
                });
        assertTrue(tenants().isEmpty());
        assertTrue(responses.stream().allMatch(r -> r.getResult() == Result.SUCCESS));
    }

    /** The rollback takes the tenant out of the persistence context. */
    @Test
    public void removesTheTenantAfterAStepRolledBack() {
        create();
        rollBack = true;
        execute(
                () -> {
                    service.deleteTenantByFName(FNAME, responses);
                    return null;
                });
        assertTrue(tenants().isEmpty());
    }

    @Test
    public void storesNoTenantWhenAStepAborts() {
        importResult = Result.ABORT;
        create();
        assertAborted();
        assertTrue(tenants().isEmpty());
    }

    @Test
    public void keepsTheAttributesWhenAStepAborts() {
        create();
        importResult = Result.ABORT;
        update("second");
        assertAborted();
        assertEquals("first", storedOrg());
    }

    @Test
    public void keepsTheTenantWhenAStepAborts() {
        create();
        importResult = Result.ABORT;
        execute(
                () -> {
                    assertThrows(
                            RuntimeException.class,
                            () -> service.deleteTenantByFName(FNAME, responses));
                    return null;
                });
        assertAborted();
        assertEquals("first", storedOrg());
    }

    private void create() {
        execute(
                () ->
                        service.createTenant(
                                "Physics",
                                FNAME,
                                Map.of(ORG, "first", "adminContactUsername", "amy"),
                                Set.of(),
                                responses));
    }

    private void update(String org) {
        execute(
                () ->
                        service.updateTenant(
                                service.getTenantByFName(FNAME), Map.of(ORG, org), responses));
    }

    private void assertAborted() {
        assertEquals(Result.ABORT, responses.get(responses.size() - 1).getResult());
    }

    private String storedOrg() {
        return stored().getAttribute(ORG);
    }

    private ITenant stored() {
        return tenants().get(0);
    }

    /** Read in a persistence context of its own, so from the database. */
    private List<ITenant> tenants() {
        return execute(service::getTenantsList);
    }

    private static void set(Object target, String field, Object value) {
        ReflectionTestUtils.setField(target, field, value);
    }

    /** Commits a transaction and then has the result that the test wants. */
    private final class ImportListener extends AbstractTenantOperationsListener {

        private ImportListener() {
            super("import");
        }

        @Override
        public TenantOperationResponse onCreate(ITenant tenant) {
            return importData();
        }

        @Override
        public TenantOperationResponse onUpdate(ITenant tenant) {
            return importData();
        }

        @Override
        public TenantOperationResponse onDelete(ITenant tenant) {
            return importData();
        }

        private TenantOperationResponse importData() {
            executeInTransaction(
                    () ->
                            getEntityManager()
                                    .createQuery("SELECT t FROM JpaTenant t")
                                    .getResultList());
            if (rollBack) {
                transactionOperations.executeWithoutResult(TransactionStatus::setRollbackOnly);
            }
            return new TenantOperationResponse(this, importResult);
        }
    }
}
