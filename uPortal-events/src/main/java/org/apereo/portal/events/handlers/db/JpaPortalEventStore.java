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
package org.apereo.portal.events.handlers.db;

import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.base.Function;
import jakarta.persistence.EntityManager;
import jakarta.persistence.FlushModeType;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.ParameterExpression;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.metamodel.EntityType;
import java.io.IOException;
import java.time.Instant;
import java.util.Iterator;
import java.util.List;
import java.util.stream.Stream;
import org.apereo.portal.concurrency.FunctionWithoutResult;
import org.apereo.portal.events.PortalEvent;
import org.apereo.portal.jpa.BaseRawEventsJpaDao;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.support.DataAccessUtils;
import org.springframework.stereotype.Repository;

/**
 * Stores portal events using JPA/Hibenate no internal batch segmentation is done to the passed list
 * of {@link PortalEvent}s. If a {@link PortalEvent} is not mapped as a persistent entity a message
 * is logged at the WARN level and the event is ignored.
 */
@Repository
public class JpaPortalEventStore extends BaseRawEventsJpaDao implements IPortalEventDao {

    private ObjectMapper mapper;
    private String deleteQuery;
    private String selectQuery;
    private String selectUnaggregatedQuery;
    private int flushPeriod = 1000;
    private CriteriaQuery<Instant> findNewestPersistentPortalEventTimestampQuery;
    private CriteriaQuery<Instant> findOldestPersistentPortalEventTimestampQuery;
    private ParameterExpression<Instant> startTimeParameter;
    private ParameterExpression<Instant> endTimeParameter;

    private final Logger logger = LoggerFactory.getLogger(getClass());

    @Autowired
    public void setMapper(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * Frequency that updated events should be flushed during a call to
     * aggregatePortalEvents(Instant, Instant, int, FunctionWithoutResult), defaults to 1000.
     */
    @Value(
            "${org.apereo.portal.events.handlers.db.JpaPortalEventStore.aggregationFlushPeriod:1000}")
    public void setAggregationFlushPeriod(int flushPeriod) {
        this.flushPeriod = flushPeriod;
    }

    @Override
    public void afterPropertiesSet() throws Exception {
        this.startTimeParameter = this.createParameterExpression(Instant.class, "startTime");
        this.endTimeParameter = this.createParameterExpression(Instant.class, "endTime");

        // The id is the last sort key (MOD-I191). Its name comes from the metamodel at run time,
        // because SpotBugs reads the generated PersistentPortalEvent_.id field as unwritten.
        final EntityType<PersistentPortalEvent> model =
                this.getEntityManager().getMetamodel().entity(PersistentPortalEvent.class);
        final String id = model.getId(model.getIdType().getJavaType()).getName();

        this.selectQuery =
                "SELECT e "
                        + "FROM "
                        + PersistentPortalEvent.class.getName()
                        + " e "
                        + "WHERE e."
                        + PersistentPortalEvent_.timestamp.getName()
                        + " >= :"
                        + this.startTimeParameter.getName()
                        + " "
                        + "AND e."
                        + PersistentPortalEvent_.timestamp.getName()
                        + " < :"
                        + this.endTimeParameter.getName()
                        + " "
                        + "ORDER BY e."
                        + PersistentPortalEvent_.timestamp.getName()
                        + " ASC, e."
                        + id
                        + " ASC";

        this.selectUnaggregatedQuery =
                "SELECT e "
                        + "FROM "
                        + PersistentPortalEvent.class.getName()
                        + " e "
                        + "WHERE e."
                        + PersistentPortalEvent_.timestamp.getName()
                        + " >= :"
                        + this.startTimeParameter.getName()
                        + " "
                        + "AND e."
                        + PersistentPortalEvent_.timestamp.getName()
                        + " < :"
                        + this.endTimeParameter.getName()
                        + " "
                        + "AND (e."
                        + PersistentPortalEvent_.aggregated.getName()
                        + " is null OR e."
                        + PersistentPortalEvent_.aggregated.getName()
                        + " = false) "
                        + "AND (e."
                        + PersistentPortalEvent_.errorAggregating.getName()
                        + " is null OR e."
                        + PersistentPortalEvent_.errorAggregating.getName()
                        + " = false) "
                        + "ORDER BY e."
                        + PersistentPortalEvent_.timestamp.getName()
                        + " ASC, e."
                        + id
                        + " ASC";

        this.deleteQuery =
                "DELETE FROM "
                        + PersistentPortalEvent.class.getName()
                        + " e "
                        + "WHERE e."
                        + PersistentPortalEvent_.timestamp.getName()
                        + " < :"
                        + this.endTimeParameter.getName();

        this.findNewestPersistentPortalEventTimestampQuery =
                this.createCriteriaQuery(
                        new Function<CriteriaBuilder, CriteriaQuery<Instant>>() {
                            @Override
                            public CriteriaQuery<Instant> apply(CriteriaBuilder cb) {
                                final CriteriaQuery<Instant> criteriaQuery =
                                        cb.createQuery(Instant.class);
                                final Root<PersistentPortalEvent> eventRoot =
                                        criteriaQuery.from(PersistentPortalEvent.class);

                                // Get the largest event timestamp
                                criteriaQuery.select(
                                        cb.greatest(
                                                eventRoot.get(PersistentPortalEvent_.timestamp)));

                                return criteriaQuery;
                            }
                        });

        this.findOldestPersistentPortalEventTimestampQuery =
                this.createCriteriaQuery(
                        new Function<CriteriaBuilder, CriteriaQuery<Instant>>() {
                            @Override
                            public CriteriaQuery<Instant> apply(CriteriaBuilder cb) {
                                final CriteriaQuery<Instant> criteriaQuery =
                                        cb.createQuery(Instant.class);
                                final Root<PersistentPortalEvent> eventRoot =
                                        criteriaQuery.from(PersistentPortalEvent.class);

                                // Get the smallest event timestamp
                                criteriaQuery.select(
                                        cb.least(eventRoot.get(PersistentPortalEvent_.timestamp)));

                                return criteriaQuery;
                            }
                        });
    }

    @Override
    @RawEventsTransactional
    public void storePortalEvent(PortalEvent portalEvent) {
        final PersistentPortalEvent persistentPortalEvent = this.wrapPortalEvent(portalEvent);
        this.getEntityManager().persist(persistentPortalEvent);
    }

    @Override
    @RawEventsTransactional
    public void storeAnalyticsEvent(PortalEvent portalEvent) {
        final PersistentAnalyticsEvent persistentAnalyticsEvent =
                this.wrapAnalyticsEvent(portalEvent);
        this.getEntityManager().persist(persistentAnalyticsEvent);
    }

    @Override
    @RawEventsTransactional
    public void storePortalEvents(PortalEvent... portalEvents) {
        for (final PortalEvent portalEvent : portalEvents) {
            try {
                storePortalEvent(portalEvent);
            } catch (IllegalArgumentException iae) {
                this.logger.warn(
                        portalEvent.getClass().getName()
                                + " is not mapped as a persistent entity and will not be stored. "
                                + portalEvent
                                + " Exception="
                                + iae.getMessage());
            }
        }
    }

    @Override
    @RawEventsTransactional
    public void storePortalEvents(Iterable<PortalEvent> portalEvents) {
        for (final PortalEvent portalEvent : portalEvents) {
            try {
                storePortalEvent(portalEvent);
            } catch (IllegalArgumentException iae) {
                this.logger.warn(
                        portalEvent.getClass().getName()
                                + " is not mapped as a persistent entity and will not be stored. "
                                + portalEvent
                                + " Exception="
                                + iae.getMessage());
            }
        }
    }

    @Override
    public Instant getOldestPortalEventTimestamp() {
        final TypedQuery<Instant> query =
                this.createQuery(this.findOldestPersistentPortalEventTimestampQuery);
        final List<Instant> results = query.getResultList();
        return DataAccessUtils.uniqueResult(results);
    }

    @Override
    public Instant getNewestPortalEventTimestamp() {
        final TypedQuery<Instant> query =
                this.createQuery(this.findNewestPersistentPortalEventTimestampQuery);
        final List<Instant> results = query.getResultList();
        return DataAccessUtils.uniqueResult(results);
    }

    @Override
    @RawEventsTransactional
    public boolean aggregatePortalEvents(
            Instant startTime,
            Instant endTime,
            int maxEvents,
            Function<PortalEvent, Boolean> handler) {
        final EntityManager entityManager = this.getEntityManager();
        entityManager.setFlushMode(FlushModeType.COMMIT);
        final TypedQuery<PersistentPortalEvent> query =
                entityManager.createQuery(
                        this.selectUnaggregatedQuery, PersistentPortalEvent.class);
        query.setParameter(this.startTimeParameter.getName(), startTime);
        query.setParameter(this.endTimeParameter.getName(), endTime);
        if (maxEvents > 0) {
            query.setMaxResults(maxEvents);
        }

        int resultCount = 0;
        try (Stream<PersistentPortalEvent> events = query.getResultStream()) {
            final Iterator<PersistentPortalEvent> iterator = events.iterator();
            while (iterator.hasNext()) {
                final PersistentPortalEvent persistentPortalEvent = iterator.next();
                final PortalEvent portalEvent;
                try {
                    portalEvent =
                            this.toPortalEvent(
                                    persistentPortalEvent.getEventData(),
                                    persistentPortalEvent.getEventType());
                } catch (RuntimeException e) {
                    this.logger.warn(
                            "Failed to convert PersistentPortalEvent to PortalEvent: "
                                    + persistentPortalEvent,
                            e);

                    // Mark the event as error and store the mark to prevent trying to reprocess the
                    // broken event data
                    persistentPortalEvent.setErrorAggregating(true);
                    entityManager.persist(persistentPortalEvent);

                    continue;
                }

                try {

                    final Boolean eventHandled = handler.apply(portalEvent);
                    if (!eventHandled) {
                        this.logger.debug(
                                "Aggregation stop requested before processing event {}",
                                portalEvent);
                        return false;
                    }

                    // Mark the event as aggregated and store the mark
                    persistentPortalEvent.setAggregated(true);
                    entityManager.persist(persistentPortalEvent);

                    // periodic flush and clear of session to manage memory demands
                    if (++resultCount % this.flushPeriod == 0) {
                        this.logger.debug(
                                "Aggregated {} events, flush and clear {} EntityManager.",
                                resultCount,
                                BaseRawEventsJpaDao.PERSISTENCE_UNIT_NAME);
                        entityManager.flush();
                        entityManager.clear();
                    }

                } catch (Exception e) {
                    this.logger.warn(
                            "Failed to aggregate portal event: " + persistentPortalEvent, e);
                    // mark the event as erred and move on. This will not be picked up by processing
                    // again
                    persistentPortalEvent.setErrorAggregating(true);
                    entityManager.persist(persistentPortalEvent);
                }
            }
        }

        return true;
    }

    @Override
    @RawEventsTransactional
    public void getPortalEvents(
            Instant startTime, Instant endTime, FunctionWithoutResult<PortalEvent> handler) {
        this.getPortalEvents(startTime, endTime, -1, handler);
    }

    @Override
    @RawEventsTransactional
    public void getPortalEvents(
            Instant startTime,
            Instant endTime,
            int maxEvents,
            FunctionWithoutResult<PortalEvent> handler) {
        final EntityManager entityManager = this.getEntityManager();
        final TypedQuery<PersistentPortalEvent> query =
                entityManager.createQuery(this.selectQuery, PersistentPortalEvent.class);
        query.setParameter(this.startTimeParameter.getName(), startTime);
        query.setParameter(this.endTimeParameter.getName(), endTime);
        if (maxEvents > 0) {
            query.setMaxResults(maxEvents);
        }

        try (Stream<PersistentPortalEvent> events = query.getResultStream()) {
            final Iterator<PersistentPortalEvent> iterator = events.iterator();
            while (iterator.hasNext()) {
                final PersistentPortalEvent persistentPortalEvent = iterator.next();
                final PortalEvent portalEvent =
                        this.toPortalEvent(
                                persistentPortalEvent.getEventData(),
                                persistentPortalEvent.getEventType());
                handler.apply(portalEvent);
                persistentPortalEvent.setAggregated(true);
                entityManager.detach(persistentPortalEvent);
            }
        }
    }

    @Override
    @RawEventsTransactional
    public void getAnalyticsEvents(
            Instant startTime,
            Instant endTime,
            int maxEvents,
            String eventType,
            String userId,
            FunctionWithoutResult<PortalEvent> handler) {
        final TypedQuery<PersistentPortalEvent> query =
                this.getEntityManager().createQuery(this.selectQuery, PersistentPortalEvent.class);
        query.setParameter(this.startTimeParameter.getName(), startTime);
        query.setParameter(this.endTimeParameter.getName(), endTime);
        if (maxEvents > 0) {
            query.setMaxResults(maxEvents);
        }
        List<PersistentPortalEvent> r = query.getResultList();
        r.forEach(
                e -> {
                    final PortalEvent portalEvent =
                            this.toPortalEvent(e.getEventData(), e.getEventType());
                    handler.apply(portalEvent);
                });
    }

    @Override
    @RawEventsTransactional
    public int deletePortalEventsBefore(Instant time) {
        final Query query = this.getEntityManager().createQuery(this.deleteQuery);
        query.setParameter(this.endTimeParameter.getName(), time);
        return query.executeUpdate();
    }

    protected PersistentPortalEvent wrapPortalEvent(PortalEvent event) {
        final String portalEventData = this.toString(event);
        return new PersistentPortalEvent(event, portalEventData);
    }

    protected PersistentAnalyticsEvent wrapAnalyticsEvent(PortalEvent event) {
        final String portalEventData = this.toString(event);
        return new PersistentAnalyticsEvent(event, portalEventData);
    }

    protected <E extends PortalEvent> E toPortalEvent(final String eventData, Class<E> eventType) {
        try {
            return mapper.readValue(eventData, eventType);
        } catch (JsonParseException e) {
            throw new RuntimeException("Failed to deserialize PortalEvent data", e);
        } catch (JsonMappingException e) {
            throw new RuntimeException("Failed to deserialize PortalEvent data", e);
        } catch (IOException e) {
            throw new RuntimeException("Failed to deserialize PortalEvent data", e);
        }
    }

    protected String toString(PortalEvent event) {
        try {
            return mapper.writeValueAsString(event);
        } catch (JsonParseException e) {
            throw new RuntimeException("Failed to serialize PortalEvent data", e);
        } catch (JsonMappingException e) {
            throw new RuntimeException("Failed to serialize PortalEvent data", e);
        } catch (IOException e) {
            throw new RuntimeException("Failed to serialize PortalEvent data", e);
        }
    }
}
