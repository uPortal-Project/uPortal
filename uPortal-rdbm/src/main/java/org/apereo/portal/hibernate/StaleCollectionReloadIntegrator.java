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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.persistence.EntityNotFoundException;
import java.io.Serializable;
import java.util.Collection;
import org.hibernate.ObjectNotFoundException;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.spi.BootstrapContext;
import org.hibernate.cache.spi.CacheImplementor;
import org.hibernate.cache.spi.access.CollectionDataAccess;
import org.hibernate.cache.spi.entry.CollectionCacheEntry;
import org.hibernate.engine.spi.CollectionEntry;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.engine.spi.SessionImplementor;
import org.hibernate.event.internal.DefaultInitializeCollectionEventListener;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.InitializeCollectionEvent;
import org.hibernate.integrator.spi.Integrator;
import org.hibernate.persister.collection.CollectionPersister;
import org.hibernate.service.spi.SessionFactoryServiceRegistry;
import org.hibernate.type.EntityType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads the lifecycle of a portlet definition from the database when its second-level cache entry
 * has the id of a row that is gone (MOD-I568).
 *
 * <p>The cache keeps only the ids of a collection of entities. A server that missed the removal of
 * such an entry, such as during a network split, can't load the entity with the old id. Hibernate
 * then doesn't find the definition either, and <code>EntityManager.find</code> returns null without
 * a log message, until the cache entry expires. This listener evicts that one lifecycle, logs a
 * warning and reads it again, once. Every other collection fails as Hibernate's own listener does.
 *
 * <p>Configured via the {@link java.util.ServiceLoader} mechanism.
 */
public class StaleCollectionReloadIntegrator implements Integrator {

    @Override
    public void integrate(
            Metadata metadata,
            BootstrapContext bootstrapContext,
            SessionFactoryImplementor sessionFactory) {
        sessionFactory
                .getServiceRegistry()
                .requireService(EventListenerRegistry.class)
                .setListeners(EventType.INIT_COLLECTION, new StaleCollectionReloader());
    }

    @Override
    public void disintegrate(
            SessionFactoryImplementor sessionFactory,
            SessionFactoryServiceRegistry serviceRegistry) {
        // nothing to release
    }

    static final class StaleCollectionReloader extends DefaultInitializeCollectionEventListener {
        private static final long serialVersionUID = 1L;

        /**
         * The only collection this applies to. Its class is in a module that depends on this one.
         */
        private static final String LIFECYCLE_ROLE =
                "org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl.lifecycleEntries";

        private static final Logger LOGGER =
                LoggerFactory.getLogger(StaleCollectionReloadIntegrator.class);

        @Override
        public void onInitializeCollection(InitializeCollectionEvent event) {
            final CollectionEntry entry =
                    event.getSession()
                            .getPersistenceContextInternal()
                            .getCollectionEntry(event.getCollection());
            final CollectionPersister persister = loadedPersister(entry);
            if (persister == null || !LIFECYCLE_ROLE.equals(persister.getRole())) {
                super.onInitializeCollection(event);
                return;
            }
            final boolean evicted = evictStaleEntry(event, entry, persister);
            try {
                super.onInitializeCollection(event);
            } catch (ObjectNotFoundException | EntityNotFoundException e) {
                // The first comes from a plain SessionFactory, the second from JPA's
                if (!evicted) {
                    LOGGER.warn(
                            "Could not read the collection {} of {} from the database ({}).",
                            LIFECYCLE_ROLE,
                            entry.getLoadedKey(),
                            e.getMessage());
                }
                throw e;
            }
            if (evicted && ((Collection<?>) event.getCollection()).isEmpty()) {
                evictOwner(event, entry, persister);
                throw new ObjectNotFoundException(
                        entry.getLoadedKey(), persister.getOwnerEntityPersister().getEntityName());
            }
        }

        /**
         * Null for a collection that the session doesn't have, that is new or that no longer
         * belongs to an entity.
         */
        private static CollectionPersister loadedPersister(CollectionEntry entry) {
            return entry == null ? null : entry.getLoadedPersister();
        }

        /**
         * Evicts the lifecycle if its cache entry has the id of a row that is gone, and says
         * whether it did. This has to come before Hibernate fills the collection: Hibernate can't
         * read a collection again after that failed. The entries that it loads here are in the
         * session when Hibernate asks for them, so they are read once.
         */
        @SuppressFBWarnings(
                value = "RCN_REDUNDANT_NULLCHECK_OF_NONNULL_VALUE",
                justification =
                        "Hibernate declares the result of internalLoad non-null, but with nullable ="
                                + " true it returns null for an id without a row")
        private static boolean evictStaleEntry(
                InitializeCollectionEvent event,
                CollectionEntry entry,
                CollectionPersister persister) {
            final SessionImplementor session = event.getSession();
            if (event.getCollection().wasInitialized()
                    || !persister.hasCache()
                    || !session.getCacheMode().isGetEnabled()) {
                return false;
            }
            final Object ownerId = entry.getLoadedKey();
            final SessionFactoryImplementor factory = session.getFactory();
            final CollectionDataAccess cache = persister.getCacheAccessStrategy();
            final Object cached =
                    cache.get(
                            session,
                            cache.generateCacheKey(
                                    ownerId, persister, factory, session.getTenantIdentifier()));
            if (cached == null) {
                return false;
            }
            final CollectionCacheEntry lifecycle =
                    (CollectionCacheEntry)
                            persister.getCacheEntryStructure().destructure(cached, factory);
            final String entityName =
                    ((EntityType) persister.getElementType()).getAssociatedEntityName();
            for (final Serializable id : lifecycle.getState()) {
                if (session.internalLoad(entityName, id, true, true) == null) {
                    factory.getCache().evictCollectionData(LIFECYCLE_ROLE, ownerId);
                    LOGGER.warn(
                            "The cached collection {} of {} has the id {} without a row."
                                    + " Evicted it, and reading it from the database.",
                            LIFECYCLE_ROLE,
                            ownerId,
                            id);
                    return true;
                }
            }
            return false;
        }

        /**
         * Without any rows, the definition itself is probably gone, and only this node's cache
         * still has it. The next request then asks the database for both.
         */
        private static void evictOwner(
                InitializeCollectionEvent event,
                CollectionEntry entry,
                CollectionPersister persister) {
            final CacheImplementor cache = event.getSession().getFactory().getCache();
            cache.evictCollectionData(persister.getRole(), entry.getLoadedKey());
            cache.evictEntityData(
                    persister.getOwnerEntityPersister().getEntityName(), entry.getLoadedKey());
        }
    }
}
