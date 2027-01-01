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
package org.apereo.portal.events.aggr;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import java.util.Collections;
import org.apereo.portal.test.BaseAggrEventsJpaDaoTest;
import org.hibernate.Cache;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaAggrEventsTestContext.xml")
public class EvictAggregatesTest extends BaseAggrEventsJpaDaoTest {

    @Test
    public void evictsAnEntityAndItsCollections() {
        final SessionFactoryImplementor realFactory =
                getEntityManager()
                        .getEntityManagerFactory()
                        .unwrap(SessionFactoryImplementor.class);
        final Cache cache = mock(Cache.class);
        final SessionFactory sessionFactory = mock(SessionFactory.class);
        when(sessionFactory.unwrap(SessionFactoryImplementor.class)).thenReturn(realFactory);
        when(sessionFactory.getCache()).thenReturn(cache);
        final Session session = mock(Session.class);
        when(session.getSessionFactory()).thenReturn(sessionFactory);
        final EntityManager entityManager = mock(EntityManager.class);
        when(entityManager.unwrap(Session.class)).thenReturn(session);

        final PortalRawEventsAggregatorImpl aggregator = new PortalRawEventsAggregatorImpl();
        aggregator.setEntityManager(entityManager);
        aggregator.evictAggregates(
                Collections.singletonMap(UniqueStrings.class, Collections.singleton(7L)));

        verify(cache).evictEntityData(UniqueStrings.class, 7L);
        verify(cache)
                .evictCollectionData(UniqueStrings.class.getName() + ".uniqueStringSegments", 7L);
        verifyNoMoreInteractions(cache);
    }
}
