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
package org.apereo.portal.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;

import jakarta.persistence.EntityManagerFactory;
import java.util.ArrayList;
import java.util.List;
import org.apereo.portal.jpa.BaseAggrEventsJpaDao;
import org.apereo.portal.jpa.BaseAggrEventsJpaDao.AggrEventsTransactional;
import org.apereo.portal.jpa.BasePortalJpaDao;
import org.apereo.portal.jpa.BasePortalJpaDao.PortalTransactional;
import org.apereo.portal.jpa.BaseRawEventsJpaDao;
import org.apereo.portal.jpa.BaseRawEventsJpaDao.RawEventsTransactional;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericXmlApplicationContext;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Checks that the transaction annotation of each persistence unit starts a transaction on that unit
 * and on no other. The context has the three units and uPortal's transaction interceptor, wired as
 * in persistenceContext.xml and eventPersistenceContext.xml.
 */
public class PersistenceUnitTransactionManagerTest {

    private static final List<String> UNITS =
            List.of(
                    BasePortalJpaDao.PERSISTENCE_UNIT_NAME,
                    BaseRawEventsJpaDao.PERSISTENCE_UNIT_NAME,
                    BaseAggrEventsJpaDao.PERSISTENCE_UNIT_NAME);

    private static GenericXmlApplicationContext context;
    private static Probe probe;

    /** Each method returns the units that have a transaction while it runs */
    public static class Probe {
        @PortalTransactional
        public List<String> portal() {
            return unitsInTransaction();
        }

        @RawEventsTransactional
        public List<String> rawEvents() {
            return unitsInTransaction();
        }

        @AggrEventsTransactional
        public List<String> aggrEvents() {
            return unitsInTransaction();
        }
    }

    private static List<String> unitsInTransaction() {
        final List<String> units = new ArrayList<>();
        for (final String unit : UNITS) {
            final EntityManagerFactory factory =
                    context.getBean(unit + "EntityManagerFactory", EntityManagerFactory.class);
            if (TransactionSynchronizationManager.hasResource(factory)) {
                units.add(unit);
            }
        }
        return units;
    }

    @BeforeAll
    public static void createContext() {
        context = new GenericXmlApplicationContext("classpath:goldenPersistenceTestContext.xml");
        probe =
                (Probe)
                        context.getAutowireCapableBeanFactory()
                                .initializeBean(new Probe(), "transactionProbe");
    }

    @AfterAll
    public static void closeContext() {
        context.close();
    }

    @Test
    public void portalDb() {
        assertEquals(List.of(BasePortalJpaDao.PERSISTENCE_UNIT_NAME), probe.portal());
    }

    @Test
    public void rawEventsDb() {
        assertEquals(List.of(BaseRawEventsJpaDao.PERSISTENCE_UNIT_NAME), probe.rawEvents());
    }

    @Test
    public void aggrEventsDb() {
        assertEquals(List.of(BaseAggrEventsJpaDao.PERSISTENCE_UNIT_NAME), probe.aggrEvents());
    }
}
