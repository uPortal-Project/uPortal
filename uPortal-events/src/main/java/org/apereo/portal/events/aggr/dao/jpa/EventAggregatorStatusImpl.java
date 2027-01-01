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
package org.apereo.portal.events.aggr.dao.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import org.apereo.portal.events.aggr.IEventAggregatorStatus;
import org.hibernate.annotations.NaturalId;
import org.hibernate.annotations.NaturalIdCache;

/** */
@Entity
@Table(name = "UP_EVENT_AGGR_STATUS")
@SequenceGenerator(
        name = "UP_EVENT_AGGR_STATUS_GEN",
        sequenceName = "UP_EVENT_AGGR_STATUS_SEQ",
        allocationSize = 10)
@NaturalIdCache(
        region = "org.apereo.portal.events.aggr.dao.jpa.EventAggregatorStatusImpl-NaturalId")
class EventAggregatorStatusImpl implements IEventAggregatorStatus {

    @Id
    @GeneratedValue(generator = "UP_EVENT_AGGR_STATUS_GEN")
    @Column(name = "ID")
    private final long id;

    @Version
    @Column(name = "ENTITY_VERSION")
    private final long entityVersion;

    @NaturalId
    @Column(name = "PROCESSING_TYPE", nullable = false)
    @Enumerated(EnumType.STRING)
    private final ProcessingType processingType;

    @Column(name = "SERVER_NAME", length = 200)
    private String serverName;

    @Column(name = "LAST_START")
    private Instant lastStart;

    @Column(name = "LAST_END")
    private Instant lastEnd;

    @Column(name = "LAST_EVENT_DATE")
    private Instant lastEventDateTime;

    @SuppressWarnings("unused")
    protected EventAggregatorStatusImpl() {
        this.id = -1;
        this.entityVersion = -1;
        this.processingType = null;
    }

    EventAggregatorStatusImpl(ProcessingType processingType) {
        this.id = -1;
        this.entityVersion = -1;
        this.processingType = processingType;
    }

    @Override
    public String getServerName() {
        return this.serverName;
    }

    @Override
    public void setServerName(String serverName) {
        this.serverName = serverName;
    }

    @Override
    public Instant getLastStart() {
        return this.lastStart;
    }

    @Override
    public void setLastStart(Instant lastStart) {
        this.lastStart = lastStart;
    }

    @Override
    public Instant getLastEnd() {
        return this.lastEnd;
    }

    @Override
    public void setLastEnd(Instant lastEnd) {
        this.lastEnd = lastEnd;
    }

    @Override
    public Instant getLastEventDate() {
        return this.lastEventDateTime;
    }

    @Override
    public void setLastEventDate(Instant lastEventDateTime) {
        this.lastEventDateTime = lastEventDateTime;
    }

    @Override
    public ProcessingType getProcessingType() {
        return this.processingType;
    }

    @Override
    public int hashCode() {
        final int prime = 31;
        int result = 1;
        result =
                prime * result
                        + ((this.processingType == null) ? 0 : this.processingType.hashCode());
        return result;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null) return false;
        if (getClass() != obj.getClass()) return false;
        EventAggregatorStatusImpl other = (EventAggregatorStatusImpl) obj;
        if (this.processingType != other.processingType) return false;
        return true;
    }

    @Override
    public String toString() {
        return "EventAggregatorStatusImpl [id="
                + this.id
                + ", entityVersion="
                + this.entityVersion
                + ", processingType="
                + this.processingType
                + ", serverName="
                + this.serverName
                + ", lastStart="
                + this.lastStart
                + ", lastEnd="
                + this.lastEnd
                + ", lastEventDateTime="
                + this.lastEventDateTime
                + "]";
    }
}
