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
package org.apereo.portal.jpa;

import com.google.common.base.Function;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.ParameterExpression;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.metamodel.Attribute;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import org.hibernate.KeyType;
import org.hibernate.ReadOnlyMode;
import org.hibernate.Session;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionCallbackWithoutResult;
import org.springframework.transaction.support.TransactionOperations;

/** Base class for JPA DAOs in the portal that contains common functions. */
public abstract class BaseJpaDao implements InitializingBean, ApplicationContextAware {
    private static final String QUERY_SUFFIX = ".Query";

    private final Logger logger = LoggerFactory.getLogger(getClass());

    private ApplicationContext applicationContext;

    protected abstract EntityManager getEntityManager();

    protected abstract TransactionOperations getTransactionOperations();

    public ApplicationContext getApplicationContext() {
        return applicationContext;
    }

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) {
        this.applicationContext = applicationContext;
    }

    @Override
    public void afterPropertiesSet() throws Exception {}

    protected final <T> ParameterExpression<T> createParameterExpression(
            Class<T> paramClass, String name) {
        final EntityManager entityManager = this.getEntityManager();
        final EntityManagerFactory entityManagerFactory = entityManager.getEntityManagerFactory();
        final CriteriaBuilder criteriaBuilder = entityManagerFactory.getCriteriaBuilder();

        return criteriaBuilder.parameter(paramClass, name);
    }

    /**
     * Factory method for creating a {@link CriteriaQuery} employing standards and best practices in
     * general use within the portal. Query objects returned from this method should normally be
     * passed to createCachedQuery; this step is important for the sake of scalability.
     */
    protected final <T> CriteriaQuery<T> createCriteriaQuery(
            Function<CriteriaBuilder, CriteriaQuery<T>> builder) {
        final EntityManager entityManager = this.getEntityManager();
        final EntityManagerFactory entityManagerFactory = entityManager.getEntityManagerFactory();
        final CriteriaBuilder criteriaBuilder = entityManagerFactory.getCriteriaBuilder();

        final CriteriaQuery<T> criteriaQuery = builder.apply(criteriaBuilder);

        // Do in TX so the EM gets closed correctly
        final TransactionOperations transactionOperations = this.getTransactionOperations();
        transactionOperations.execute(
                new TransactionCallbackWithoutResult() {
                    @Override
                    protected void doInTransactionWithoutResult(TransactionStatus status) {
                        entityManager.createQuery(
                                criteriaQuery); // pre-compile critera query to avoid race
                        // conditions when setting aliases
                    }
                });

        return criteriaQuery;
    }

    /**
     * Common logic for creating and configuring JPA queries
     *
     * @param criteriaQuery The criteria to create the query from
     */
    protected final <T> TypedQuery<T> createQuery(CriteriaQuery<T> criteriaQuery) {
        return this.getEntityManager().createQuery(criteriaQuery);
    }

    /**
     * Important common logic for creating and configuring cached JPA queries. This step is
     * important for the sake of scalability.
     *
     * @param criteriaQuery The criteria to create a cached query from
     */
    protected final <T> TypedQuery<T> createCachedQuery(CriteriaQuery<T> criteriaQuery) {
        final TypedQuery<T> query = this.getEntityManager().createQuery(criteriaQuery);
        final String cacheRegion = getCacheRegionName(criteriaQuery);
        query.setHint("org.hibernate.cacheable", true);
        query.setHint("org.hibernate.cacheRegion", cacheRegion);
        return query;
    }

    /**
     * Utility for creating queries based on naturalId. The caller MUST be annotated with {@link
     * org.apereo.portal.jpa.OpenEntityManager} or {@link Transactional} so that the Hibernate
     * specific extensions are available.
     */
    protected final <T> NaturalIdQuery<T> createNaturalIdQuery(Class<T> entityType) {
        final EntityManager entityManager = this.getEntityManager();
        final Session session;
        try {
            session = entityManager.unwrap(Session.class);
        } catch (IllegalStateException e) {
            throw new IllegalStateException(
                    "The DAO Method that calls createNaturalIdQuery must be annotated with @OpenEntityManager or @Transactional",
                    e);
        }
        return new NaturalIdQuery<>(entityType, session);
    }

    /**
     * Runs a load and then lets the session give its connection back, unless a transaction is open.
     * Hibernate does that by itself after {@link Session#find} by id, {@link Session#findMultiple}
     * and a query, but not after a find with {@link KeyType#NATURAL}. The session of a request
     * would keep the connection while the portlets render, and JDBC code would need another one.
     */
    protected static <R> R loadAndRelease(Session session, Supplier<R> load) {
        boolean loaded = false;
        try {
            final R result = load.get();
            loaded = true;
            return result;
        } finally {
            // Not a cast: this can be the proxy of a shared EntityManager
            session.unwrap(SharedSessionContractImplementor.class).afterOperation(loaded);
        }
    }

    /**
     * Creates the cache region name for the criteria query
     *
     * @param criteriaQuery The criteria to create the cache name for
     */
    private <T> String getCacheRegionName(CriteriaQuery<T> criteriaQuery) {
        final Set<Root<?>> roots = criteriaQuery.getRoots();
        final Class<?> cacheRegionType = roots.iterator().next().getJavaType();
        final String cacheRegion = cacheRegionType.getName() + QUERY_SUFFIX;

        if (roots.size() > 1) {
            logger.warn(
                    "Query "
                            + criteriaQuery
                            + " in "
                            + this.getClass()
                            + " has "
                            + roots.size()
                            + " roots. The first will be used to generated the cache region name: "
                            + cacheRegion);
        }
        return cacheRegion;
    }

    /**
     * Build a query for an entity using its naturalId
     *
     * @param <T> The entity type to return
     */
    public static final class NaturalIdQuery<T> {
        private final Class<T> type;
        private final Session session;
        private final Map<String, Object> naturalId = new HashMap<>();

        public NaturalIdQuery(Class<T> type, Session session) {
            this.type = type;
            this.session = session;
        }

        /** Set a naturalId parameter using the JPA2 MetaModel API */
        public <P> NaturalIdQuery<T> using(Attribute<? super T, P> attribute, P value) {
            naturalId.put(attribute.getName(), value);
            return this;
        }

        /**
         * Without a mode, Hibernate would ignore the default of the session, which Spring sets to
         * read-only in a read-only transaction.
         *
         * @return the entity, or null if there is none
         * @see KeyType#NATURAL
         */
        public T load() {
            return loadAndRelease(
                    session,
                    () ->
                            session.find(
                                    type,
                                    naturalId,
                                    KeyType.NATURAL,
                                    session.isDefaultReadOnly()
                                            ? ReadOnlyMode.READ_ONLY
                                            : ReadOnlyMode.READ_WRITE));
        }
    }
}
