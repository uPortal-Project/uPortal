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

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import org.apereo.portal.events.PortalEvent;
import org.hibernate.Length;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Persistent wrapper for storing portal events */
@Entity
@Table(
        name = "UP_RAW_EVENTS",
        indexes = {
            @Index(name = "IDX_UP_RAW_EVENTS_TIMESTAMP", columnList = "TIMESTAMP"),
            @Index(name = "IDX_UP_RAW_EVENTS_SERVER_ID", columnList = "SERVER_ID"),
            @Index(name = "IDX_UP_RAW_EVENTS_SESSION_ID", columnList = "SESSION_ID"),
            @Index(name = "IDX_UP_RAW_EVENTS_USER_NAME", columnList = "USER_NAME"),
            @Index(name = "IDX_UP_RAW_EVENTS_AGGREGATED", columnList = "AGGREGATED"),
            @Index(name = "IDX_UP_RAW_EVENTS_ERR_AGGR", columnList = "ERROR_AGGR")
        })
@Inheritance(strategy = InheritanceType.JOINED)
@SequenceGenerator(
        name = "UP_RAW_EVENTS_GEN",
        sequenceName = "UP_RAW_EVENTS_SEQ",
        allocationSize = 1000)
public class PersistentPortalEvent implements Serializable {
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(generator = "UP_RAW_EVENTS_GEN")
    @Column(name = "EVENT_ID")
    @SuppressWarnings("unused")
    private final long id;

    @Column(name = "TIMESTAMP", nullable = false, updatable = false)
    @SuppressWarnings("unused")
    private final Instant timestamp;

    @Column(name = "SERVER_ID", length = 200, nullable = false, updatable = false)
    @SuppressWarnings("unused")
    private final String serverId;

    @Column(name = "SESSION_ID", length = 500, nullable = false, updatable = false)
    @SuppressWarnings("unused")
    private final String eventSessionId;

    @Column(name = "USER_NAME", length = 100, nullable = false, updatable = false)
    @SuppressWarnings("unused")
    private final String userName;

    @Column(name = "EVENT_TYPE", length = 200, nullable = false, updatable = false)
    private final Class<PortalEvent> eventType;

    @Column(name = "EVENT_DATA", nullable = false, updatable = false, length = Length.LONG32)
    @JdbcTypeCode(SqlTypes.LONG32VARCHAR)
    private final String eventData;

    @Column(name = "AGGREGATED")
    private Boolean aggregated = false;

    @Column(name = "ERROR_AGGR")
    private Boolean errorAggregating = false;

    /** no-arg needed by hibernate */
    @SuppressWarnings("unused")
    protected PersistentPortalEvent() {
        this.id = -1;
        this.eventData = null;
        this.timestamp = null;
        this.serverId = null;
        this.eventSessionId = null;
        this.userName = null;
        this.eventType = null;
    }

    @SuppressWarnings("unchecked")
    PersistentPortalEvent(PortalEvent portalEvent, String eventData) {
        this.id = -1;
        this.eventData = eventData;
        this.timestamp = Instant.ofEpochMilli(portalEvent.getTimestamp());
        this.serverId = portalEvent.getServerId();
        this.eventSessionId = portalEvent.getEventSessionId();
        this.userName = portalEvent.getUserName();
        this.eventType = (Class<PortalEvent>) portalEvent.getClass();
    }

    public Class<PortalEvent> getEventType() {
        return this.eventType;
    }

    /**
     * @return the eventData
     */
    public String getEventData() {
        return this.eventData;
    }

    public boolean isAggregated() {
        Boolean a = this.aggregated;
        if (a == null) {
            a = false;
            this.aggregated = a;
        }
        return a;
    }

    void setAggregated(boolean aggregated) {
        this.aggregated = aggregated;
    }

    public boolean isErrorAggregating() {
        Boolean a = this.errorAggregating;
        if (a == null) {
            a = false;
            this.errorAggregating = a;
        }
        return a;
    }

    void setErrorAggregating(boolean errorAggregating) {
        this.errorAggregating = errorAggregating;
    }

    /* (non-Javadoc)
     * @see java.lang.Object#toString()
     */
    @Override
    public String toString() {
        return this.eventData;
    }
}
