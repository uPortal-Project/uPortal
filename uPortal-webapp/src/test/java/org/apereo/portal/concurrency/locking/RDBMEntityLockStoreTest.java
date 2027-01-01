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
package org.apereo.portal.concurrency.locking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.IBasicEntity;
import org.apereo.portal.concurrency.IEntityLock;
import org.apereo.portal.jdbc.RDBMServices;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.apereo.portal.test.golden.DatabaseVendor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/**
 * What the store finds and deletes, on HSQLDB or on the database of the uportal.test.db.*
 * properties, with the types of the columns that the portal has there.
 */
public class RDBMEntityLockStoreTest {

    private interface Page extends IBasicEntity {}

    private interface Note extends IBasicEntity {}

    private interface Unknown extends IBasicEntity {}

    private static final Date PAST = new Date(1_000_000_000_123L);
    private static final Date NOW = new Date(1_500_000_000_000L);
    private static final Date FUTURE = new Date(2_000_000_000_456L);

    private SingleConnectionDataSource database;
    private JdbcTemplate jdbc;
    private MockedStatic<RDBMServices> services;
    private MockedStatic<EntityTypesLocator> locator;
    private RDBMEntityLockStore store;

    @BeforeEach
    public void setUp() throws Exception {
        // Oracle refuses connections (ORA-12516) if each statement opens one of its own
        database =
                new SingleConnectionDataSource(
                        System.getProperty("uportal.test.db.url", "jdbc:hsqldb:mem:lockStoreTest"),
                        System.getProperty("uportal.test.db.username", "sa"),
                        System.getProperty("uportal.test.db.password", ""),
                        true);
        jdbc = new JdbcTemplate(database);
        dropTable();
        jdbc.execute(createTable());
        final EntityTypes types = mock(EntityTypes.class);
        when(types.getEntityIDFromType(Page.class)).thenReturn(1);
        when(types.getEntityIDFromType(Note.class)).thenReturn(2);
        when(types.getEntityTypeFromID(1)).thenAnswer(call -> Page.class);
        when(types.getEntityTypeFromID(2)).thenAnswer(call -> Note.class);
        locator = mockStatic(EntityTypesLocator.class);
        locator.when(EntityTypesLocator::getEntityTypes).thenReturn(types);
        services = mockStatic(RDBMServices.class);
        services.when(RDBMServices::getConnection).thenAnswer(call -> database.getConnection());
        services.when(() -> RDBMServices.releaseConnection(any()))
                .thenAnswer(
                        call -> {
                            call.<Connection>getArgument(0).close();
                            return null;
                        });

        store = new RDBMEntityLockStore();
        insert(1, "a", 0, FUTURE, "amy");
        insert(1, "b", 1, FUTURE, "O'Brien");
        insert(1, "c", 1, PAST, "amy");
        insert(2, "a", 1, PAST, "bob");
    }

    @AfterEach
    public void tearDown() {
        services.close();
        locator.close();
        dropTable();
        database.destroy();
    }

    private void dropTable() {
        jdbc.execute("DROP TABLE IF EXISTS UP_ENTITY_LOCK");
    }

    private String createTable() throws IOException {
        final String file =
                switch (DatabaseVendor.of(database)) {
                    case HSQLDB -> "hsqldb";
                    case POSTGRESQL -> "postgres-18";
                    case MYSQL -> "mysql-9.7";
                    case MARIADB -> "mariadb-12.3";
                    case SQLSERVER -> "sqlserver-2025";
                    case ORACLE -> "oracle-23";
                };
        try (InputStream ddl =
                getClass()
                        .getResourceAsStream("/org/apereo/portal/hibernate/ddl/" + file + ".sql")) {
            return new String(ddl.readAllBytes(), StandardCharsets.UTF_8)
                    .lines()
                    .filter(line -> line.startsWith("create table UP_ENTITY_LOCK "))
                    .findFirst()
                    .orElseThrow()
                    .replaceFirst(";\\s*$", "");
        }
    }

    private void insert(int type, String key, int lockType, Date expiration, String owner) {
        jdbc.update(
                "INSERT INTO UP_ENTITY_LOCK VALUES (?, ?, ?, ?, ?)",
                type,
                key,
                lockType,
                new Timestamp(expiration.getTime()),
                owner);
    }

    private static List<String> describe(IEntityLock[] locks) {
        return Arrays.stream(locks)
                .map(lock -> lock.getEntityType().getSimpleName() + " " + lock.getEntityKey())
                .sorted()
                .collect(Collectors.toList());
    }

    private List<String> all() throws Exception {
        return describe(store.find(null, null, null, null, null));
    }

    @Test
    public void findsByEachCondition() throws Exception {
        assertEquals(List.of("Note a", "Page a", "Page b", "Page c"), all());
        assertEquals(List.of("Note a"), describe(store.find(Note.class, null, null, null, null)));
        assertEquals(
                List.of("Note a", "Page a"), describe(store.find(null, "a", null, null, null)));
        assertEquals(List.of("Page a"), describe(store.find(null, null, 0, null, null)));
        assertEquals(
                List.of("Note a", "Page c"), describe(store.find(null, null, null, PAST, null)));
        assertEquals(List.of("Page c"), describe(store.find(Page.class, "c", 1, PAST, "amy")));
        assertEquals(List.of("Page b"), describe(store.find(null, null, null, null, "O'Brien")));
    }

    @Test
    public void findsUnexpiredLocks() throws Exception {
        assertEquals(
                List.of("Page a", "Page b"),
                describe(store.findUnexpired(NOW, null, null, null, null)));
        assertEquals(
                List.of("Page b"),
                describe(store.findUnexpired(NOW, Page.class, "b", 1, "O'Brien")));
        assertEquals(List.of(), describe(store.findUnexpired(NOW, Note.class, null, null, null)));
    }

    @Test
    public void deletesExpiredLocks() throws Exception {
        store.deleteExpired(NOW, Page.class, "a");
        assertEquals(4, all().size());
        store.deleteExpired(NOW, Page.class, "c");
        assertEquals(List.of("Note a", "Page a", "Page b"), all());
        store.deleteExpired(NOW);
        assertEquals(List.of("Page a", "Page b"), all());
    }

    /** A class that isn't in UP_ENTITY_TYPE. */
    @Test
    public void anUnknownTypeHasNoLocks() throws Exception {
        assertEquals(List.of(), describe(store.find(Unknown.class, null, null, null, null)));
        assertEquals(
                List.of(), describe(store.findUnexpired(NOW, Unknown.class, null, null, null)));
        store.deleteExpired(NOW, Unknown.class, null);
        assertEquals(4, all().size());
    }

    @Test
    public void findsChangesAndDeletesALockByItsTime() throws Exception {
        for (final int millis : new int[] {0, 123, 124, 999}) {
            final Date first = new Date(2_100_000_000_000L + millis);
            final Date second = new Date(2_200_000_000_000L + millis);
            final IEntityLock lock = new EntityLockImpl(Page.class, "timed", 0, first, "amy");
            store.add(lock);
            assertEquals(1, store.find(Page.class, "timed", 0, first, "amy").length);

            store.update(lock, second, 1);

            assertEquals(0, store.find(Page.class, "timed", null, first, null).length);
            assertEquals(1, store.find(Page.class, "timed", 1, second, "amy").length);
            store.delete(new EntityLockImpl(Page.class, "timed", 1, first, "amy"));
            assertEquals(1, store.find(Page.class, "timed", null, null, null).length);
            store.delete(new EntityLockImpl(Page.class, "timed", 1, second, "amy"));
            assertEquals(0, store.find(Page.class, "timed", null, null, null).length);
        }
    }

    @Test
    public void changesAndDeletesNoOtherLockOfTheSameTime() throws Exception {
        final Date time = new Date(2_100_000_000_000L);
        final Date later = new Date(2_200_000_000_000L);
        store.add(new EntityLockImpl(Page.class, "timed", 0, time, "bob"));
        store.add(new EntityLockImpl(Page.class, "other", 0, time, "amy"));
        store.add(new EntityLockImpl(Note.class, "timed", 0, time, "amy"));
        final IEntityLock lock = new EntityLockImpl(Page.class, "timed", 0, time, "amy");
        store.add(lock);

        store.update(lock, later, 1);
        assertEquals(3, store.find(null, null, 0, time, null).length);

        store.delete(new EntityLockImpl(Page.class, "timed", 1, later, "amy"));
        assertEquals(0, store.find(null, null, null, later, null).length);
        assertEquals(3, store.find(null, null, 0, time, null).length);
    }
}
