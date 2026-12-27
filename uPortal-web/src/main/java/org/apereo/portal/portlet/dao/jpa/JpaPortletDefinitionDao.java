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
package org.apereo.portal.portlet.dao.jpa;

import com.google.common.base.Function;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.ParameterExpression;
import jakarta.persistence.criteria.Root;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import org.apache.commons.lang.Validate;
import org.apereo.portal.dao.usertype.FunctionalNameType;
import org.apereo.portal.hibernate.DelegatingHibernateIntegrator.HibernateConfiguration;
import org.apereo.portal.hibernate.HibernateConfigurationAware;
import org.apereo.portal.jpa.BasePortalJpaDao;
import org.apereo.portal.jpa.OpenEntityManager;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.hibernate.BatchSize;
import org.hibernate.CacheMode;
import org.hibernate.Session;
import org.hibernate.SessionCheckMode;
import org.hibernate.dialect.AbstractTransactSQLDialect;
import org.hibernate.query.NativeQuery;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.support.DataAccessUtils;
import org.springframework.stereotype.Repository;

/** JPA implementation of the portlet definition DAO */
@Repository
public class JpaPortletDefinitionDao extends BasePortalJpaDao
        implements IPortletDefinitionDao, HibernateConfigurationAware {

    static final int DEFINITIONS_PER_STATEMENT = 100;

    private CriteriaQuery<Long> findAllPortletDefinitionIds;
    private CriteriaQuery<PortletDefinitionImpl> findDefinitionByNameQuery;
    private CriteriaQuery<PortletDefinitionImpl> findDefinitionByNameOrTitleQuery;
    private CriteriaQuery<PortletDefinitionImpl> searchDefinitionByNameOrTitleQuery;
    private ParameterExpression<String> nameParameter;
    private ParameterExpression<String> titleParameter;

    /**
     * The escape character of the partial searches. HSQLDB and Oracle reject an escape character
     * followed by anything but {@code %}, {@code _} or itself, so only those are escaped, and
     * {@code [} on SQL Server.
     */
    static final char LIKE_ESCAPE = '!';

    /** SQL Server reads {@code [} in a LIKE pattern as the start of a character class (MOD-I223) */
    private volatile boolean escapeBracket;

    private final Logger logger = LoggerFactory.getLogger(getClass());

    @Override
    public boolean supports(String persistenceUnit) {
        return PERSISTENCE_UNIT_NAME.equals(persistenceUnit);
    }

    @Override
    public void setConfiguration(
            String persistenceUnit, HibernateConfiguration hibernateConfiguration) {
        // The dialect for SQL Server that uPortal uses isn't a SQLServerDialect on Hibernate 6
        this.escapeBracket =
                hibernateConfiguration.getDialect() instanceof AbstractTransactSQLDialect;
    }

    /** The LIKE pattern for {@code term} on this persistence unit's database */
    String likePattern(String term, SearchMatch match) {
        return likePattern(term, match, escapeBracket);
    }

    /**
     * The LIKE pattern, escaped with {@link #LIKE_ESCAPE}, that finds {@code term} literally. On
     * SQL Server ({@code escapeBracket}) {@code [} is escaped too.
     */
    static String likePattern(String term, SearchMatch match, boolean escapeBracket) {
        final StringBuilder pattern = new StringBuilder(term.length() + 2);
        if (match == SearchMatch.ENDS_WITH || match == SearchMatch.CONTAINS) {
            pattern.append('%');
        }
        for (int i = 0; i < term.length(); i++) {
            final char c = term.charAt(i);
            if (c == '%' || c == '_' || c == LIKE_ESCAPE || (escapeBracket && c == '[')) {
                pattern.append(LIKE_ESCAPE);
            }
            pattern.append(c);
        }
        if (match == SearchMatch.STARTS_WITH || match == SearchMatch.CONTAINS) {
            pattern.append('%');
        }
        return pattern.toString();
    }

    @Override
    public void afterPropertiesSet() {
        this.nameParameter = this.createParameterExpression(String.class, "name");
        this.titleParameter = this.createParameterExpression(String.class, "title");

        this.findAllPortletDefinitionIds =
                this.createCriteriaQuery(
                        cb -> {
                            final CriteriaQuery<Long> criteriaQuery = cb.createQuery(Long.class);
                            final Root<PortletDefinitionImpl> definitionRoot =
                                    criteriaQuery.from(PortletDefinitionImpl.class);
                            criteriaQuery.select(
                                    definitionRoot.get(
                                            PortletDefinitionImpl_.internalPortletDefinitionId));
                            return criteriaQuery;
                        });

        this.findDefinitionByNameQuery =
                this.createCriteriaQuery(
                        new Function<CriteriaBuilder, CriteriaQuery<PortletDefinitionImpl>>() {
                            @Override
                            public CriteriaQuery<PortletDefinitionImpl> apply(CriteriaBuilder cb) {
                                final CriteriaQuery<PortletDefinitionImpl> criteriaQuery =
                                        cb.createQuery(PortletDefinitionImpl.class);
                                final Root<PortletDefinitionImpl> definitionRoot =
                                        criteriaQuery.from(PortletDefinitionImpl.class);
                                criteriaQuery.select(definitionRoot);
                                criteriaQuery.where(
                                        cb.equal(
                                                definitionRoot.get(PortletDefinitionImpl_.name),
                                                nameParameter));

                                return criteriaQuery;
                            }
                        });

        this.findDefinitionByNameOrTitleQuery =
                this.createCriteriaQuery(
                        new Function<CriteriaBuilder, CriteriaQuery<PortletDefinitionImpl>>() {
                            @Override
                            public CriteriaQuery<PortletDefinitionImpl> apply(CriteriaBuilder cb) {
                                final CriteriaQuery<PortletDefinitionImpl> criteriaQuery =
                                        cb.createQuery(PortletDefinitionImpl.class);
                                final Root<PortletDefinitionImpl> definitionRoot =
                                        criteriaQuery.from(PortletDefinitionImpl.class);
                                criteriaQuery.select(definitionRoot);
                                // Ignores case on every database; exactMatches then keeps
                                // the rows equal to the term
                                criteriaQuery.where(
                                        cb.or(
                                                cb.equal(
                                                        cb.upper(
                                                                definitionRoot.get(
                                                                        PortletDefinitionImpl_
                                                                                .name)),
                                                        cb.upper(nameParameter)),
                                                cb.equal(
                                                        cb.upper(
                                                                definitionRoot.get(
                                                                        PortletDefinitionImpl_
                                                                                .title)),
                                                        cb.upper(titleParameter))));

                                return criteriaQuery;
                            }
                        });

        this.searchDefinitionByNameOrTitleQuery =
                this.createCriteriaQuery(
                        new Function<CriteriaBuilder, CriteriaQuery<PortletDefinitionImpl>>() {
                            @Override
                            public CriteriaQuery<PortletDefinitionImpl> apply(CriteriaBuilder cb) {
                                final CriteriaQuery<PortletDefinitionImpl> criteriaQuery =
                                        cb.createQuery(PortletDefinitionImpl.class);
                                final Root<PortletDefinitionImpl> definitionRoot =
                                        criteriaQuery.from(PortletDefinitionImpl.class);
                                criteriaQuery.select(definitionRoot);
                                criteriaQuery.where(
                                        cb.or(
                                                cb.like(
                                                        cb.upper(
                                                                definitionRoot.get(
                                                                        PortletDefinitionImpl_
                                                                                .name)),
                                                        cb.upper(nameParameter),
                                                        LIKE_ESCAPE),
                                                cb.like(
                                                        cb.upper(
                                                                definitionRoot.get(
                                                                        PortletDefinitionImpl_
                                                                                .title)),
                                                        cb.upper(titleParameter),
                                                        LIKE_ESCAPE)));

                                return criteriaQuery;
                            }
                        });
    }

    @Override
    @OpenEntityManager(unitName = PERSISTENCE_UNIT_NAME)
    public IPortletDefinition getPortletDefinition(IPortletDefinitionId portletDefinitionId) {
        Validate.notNull(portletDefinitionId, "portletDefinitionId can not be null");

        final long internalPortletDefinitionId = getNativePortletDefinitionId(portletDefinitionId);

        return this.getEntityManager()
                .find(PortletDefinitionImpl.class, internalPortletDefinitionId);
    }

    @Override
    @OpenEntityManager(unitName = PERSISTENCE_UNIT_NAME)
    public IPortletDefinition getPortletDefinition(String portletDefinitionIdString) {
        Validate.notNull(portletDefinitionIdString, "portletDefinitionIdString can not be null");

        PortletDefinitionImpl result = null; // default

        final Long internalPortletDefinitionId =
                getNativePortletDefinitionId(portletDefinitionIdString);
        if (internalPortletDefinitionId != null) {
            result =
                    this.getEntityManager()
                            .find(PortletDefinitionImpl.class, internalPortletDefinitionId);
        }

        return result;
    }

    @Override
    @OpenEntityManager(unitName = PERSISTENCE_UNIT_NAME)
    public IPortletDefinition getPortletDefinitionByFname(String fname) {
        if (!FunctionalNameType.isValid(fname)) {
            // The column's converter would refuse it with an exception
            return null;
        }
        final NaturalIdQuery<PortletDefinitionImpl> query =
                this.createNaturalIdQuery(PortletDefinitionImpl.class);
        query.using(PortletDefinitionImpl_.fname, fname);
        return query.load();
    }

    @Override
    @OpenEntityManager(unitName = PERSISTENCE_UNIT_NAME)
    public IPortletDefinition getPortletDefinitionByName(String name) {
        final TypedQuery<PortletDefinitionImpl> query =
                this.createCachedQuery(this.findDefinitionByNameQuery);
        query.setParameter(this.nameParameter, name);

        final List<PortletDefinitionImpl> portletDefinitions = query.getResultList();
        return DataAccessUtils.uniqueResult(portletDefinitions);
    }

    @Override
    @OpenEntityManager(unitName = PERSISTENCE_UNIT_NAME)
    public List<IPortletDefinition> searchForPortlets(String term, SearchMatch match) {
        final CriteriaQuery<PortletDefinitionImpl> criteriaQuery;
        if (match == SearchMatch.EXACT || match == SearchMatch.EXACT_IGNORE_CASE) {
            criteriaQuery = this.findDefinitionByNameOrTitleQuery;
        } else {
            criteriaQuery = this.searchDefinitionByNameOrTitleQuery;
            term = likePattern(term, match);
        }

        final TypedQuery<PortletDefinitionImpl> query = this.createCachedQuery(criteriaQuery);
        query.setParameter("name", term);
        query.setParameter("title", term);

        final List<PortletDefinitionImpl> portletDefinitions = query.getResultList();
        if (match == SearchMatch.EXACT) {
            return exactMatches(portletDefinitions, term);
        }
        return new ArrayList<>(portletDefinitions);
    }

    /**
     * The rows whose name or title equals {@code term}, case and trailing spaces included. MySQL,
     * MariaDB and SQL Server compare strings ignoring case (and MariaDB and SQL Server ignoring
     * trailing spaces) through their collations, so the database can't decide this the same way
     * everywhere (MOD-I142).
     */
    static List<IPortletDefinition> exactMatches(
            List<? extends IPortletDefinition> rows, String term) {
        final List<IPortletDefinition> result = new ArrayList<>();
        for (IPortletDefinition row : rows) {
            if (term.equals(row.getName()) || term.equals(row.getTitle())) {
                result.add(row);
            }
        }
        return result;
    }

    @Override
    @PortalTransactional
    public void deletePortletDefinition(IPortletDefinition definition) {
        Validate.notNull(definition, "definition can not be null");

        final IPortletDefinition persistentPortletDefinition;
        final EntityManager entityManager = this.getEntityManager();
        if (entityManager.contains(definition)) {
            persistentPortletDefinition = definition;
        } else {
            persistentPortletDefinition = entityManager.merge(definition);
        }

        entityManager.remove(persistentPortletDefinition);
    }

    @Override
    @OpenEntityManager(unitName = PERSISTENCE_UNIT_NAME)
    public List<IPortletDefinition> getPortletDefinitions() {
        // A query for the definitions fails when one of them is deleted before it was read as a
        // whole, or when the cached result still has it. This reads the session and the cache
        // first, then several definitions at a time, and gives null for one that is gone.
        final List<Long> ids =
                this.createCachedQuery(this.findAllPortletDefinitionIds).getResultList();
        final List<IPortletDefinition> portletDefinitions =
                new ArrayList<>(
                        this.getEntityManager()
                                .unwrap(Session.class)
                                .findMultiple(
                                        PortletDefinitionImpl.class,
                                        ids,
                                        SessionCheckMode.ENABLED,
                                        CacheMode.NORMAL,
                                        new BatchSize(DEFINITIONS_PER_STATEMENT)));
        portletDefinitions.removeIf(Objects::isNull);
        return portletDefinitions;
    }

    @Override
    @PortalTransactional
    public IPortletDefinition savePortletDefinition(IPortletDefinition portletDefinition) {
        Validate.notNull(portletDefinition, "portletDefinition can not be null");
        Validate.notNull(
                portletDefinition.getType(), "portletDefinition portlet type can not be null");
        Validate.notEmpty(portletDefinition.getFName(), "portletDefinition fname can not be null");
        Validate.notEmpty(portletDefinition.getName(), "portletDefinition name can not be null");
        Validate.notEmpty(portletDefinition.getTitle(), "portletDefinition title can not be null");
        this.getEntityManager().persist(portletDefinition);
        return portletDefinition;
    }

    @Override
    @PortalTransactional
    public void changeTranslations(
            IPortletDefinition portletDefinition, Consumer<IPortletDefinition> change) {
        Validate.notNull(portletDefinition, "portletDefinition can not be null");
        final EntityManager entityManager = this.getEntityManager();
        final long id = portletDefinition.getPortletDefinitionId().getLongId();
        // Locks the row until the end of the transaction, on every database
        entityManager
                .createQuery(
                        "UPDATE PortletDefinitionImpl d SET d.entityVersion = d.entityVersion"
                                + " WHERE d.internalPortletDefinitionId = :id")
                .setParameter("id", id)
                .executeUpdate();
        // Hibernate doesn't load a row that has no text, and would insert it again
        entityManager
                .createNativeQuery(
                        "DELETE FROM UP_PORTLET_DEF_MDATA WHERE PORTLET_ID = :id"
                                + " AND PORTLET_NAME IS NULL AND PORTLET_TITLE IS NULL"
                                + " AND PORTLET_DESC IS NULL")
                .setParameter("id", id)
                .unwrap(NativeQuery.class)
                .addSynchronizedEntityClass(PortletDefinitionImpl.class)
                .executeUpdate();
        final PortletDefinitionImpl stored = entityManager.find(PortletDefinitionImpl.class, id);
        entityManager.refresh(stored);
        change.accept(stored);
    }

    @Override
    @PortalTransactional
    public IPortletDefinition mergePortletDefinition(IPortletDefinition portletDefinition) {
        Validate.notNull(portletDefinition, "portletDefinition can not be null");
        Validate.notNull(
                portletDefinition.getType(), "portletDefinition portlet type can not be null");
        Validate.notEmpty(portletDefinition.getFName(), "portletDefinition fname can not be null");
        Validate.notEmpty(portletDefinition.getName(), "portletDefinition name can not be null");
        Validate.notEmpty(portletDefinition.getTitle(), "portletDefinition title can not be null");
        this.getEntityManager().merge(portletDefinition);
        return portletDefinition;
    }

    private long getNativePortletDefinitionId(IPortletDefinitionId portletDefinitionId) {
        return Long.parseLong(portletDefinitionId.getStringId());
    }

    private Long getNativePortletDefinitionId(String portletDefinitionId) {
        Long result = null; // default
        try {
            result = Long.parseLong(portletDefinitionId);
        } catch (NumberFormatException nfe) {
            logger.warn(
                    "The portletDefinitionId '{}' is not parsable to a valid portletId (long);  null will be returned",
                    portletDefinitionId);
        }
        return result;
    }
}
