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
package org.apereo.portal.hibernate;

import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apereo.portal.hibernate.StaleCollectionReloadIntegrator.StaleCollectionReloader;
import org.hibernate.collection.spi.PersistentCollection;
import org.hibernate.engine.spi.CollectionEntry;
import org.hibernate.engine.spi.PersistenceContext;
import org.hibernate.event.spi.EventSource;
import org.hibernate.event.spi.InitializeCollectionEvent;
import org.junit.jupiter.api.Test;

/** {@code PortletLifecycleCacheTest} in uPortal-webapp tests the reload itself. */
public class StaleCollectionReloaderTest {

    /** Hibernate keeps an entry without a persister for a collection that no entity owns. */
    @Test
    public void leavesCollectionWithoutPersisterToHibernate() {
        final PersistentCollection<?> collection = mock(PersistentCollection.class);
        when(collection.wasInitialized()).thenReturn(true);
        final PersistenceContext context = mock(PersistenceContext.class);
        when(context.getCollectionEntry(collection)).thenReturn(mock(CollectionEntry.class));
        final EventSource session = mock(EventSource.class);
        when(session.getPersistenceContextInternal()).thenReturn(context);
        // The constructor of a real event reads more of the session than this test needs
        final InitializeCollectionEvent event = mock(InitializeCollectionEvent.class);
        doReturn(collection).when(event).getCollection();
        when(event.getSession()).thenReturn(session);

        new StaleCollectionReloader().onInitializeCollection(event);

        // Only Hibernate's own listener asks this here
        verify(collection).wasInitialized();
    }
}
