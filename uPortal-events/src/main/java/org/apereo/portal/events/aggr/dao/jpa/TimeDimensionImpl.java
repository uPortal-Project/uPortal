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

import jakarta.persistence.Cacheable;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.OneToMany;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.io.Serializable;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import org.apereo.portal.dao.usertype.LocalTimeColumnConverter;
import org.apereo.portal.events.aggr.TimeDimension;
import org.apereo.portal.events.aggr.login.LoginAggregationImpl;
import org.hibernate.annotations.Cache;
import org.hibernate.annotations.CacheConcurrencyStrategy;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.NaturalId;
import org.hibernate.annotations.NaturalIdCache;

/** */
@Entity
@Table(
        name = "UP_TIME_DIMENSION",
        indexes = {
            @Index(name = "IDX_UP_TD_HOUR", columnList = "TD_HOUR"),
            @Index(name = "IDX_UP_TD_FIVE_MIN_INCR", columnList = "TD_FIVE_MINUTE_INCREMENT"),
            @Index(name = "IDX_UP_TD_MINUTE", columnList = "TD_MINUTE")
        })
@SequenceGenerator(
        name = "UP_TIME_DIMENSION_GEN",
        sequenceName = "UP_TIME_DIMENSION_SEQ",
        allocationSize = 1)
@Immutable
@NaturalIdCache(region = "org.apereo.portal.events.aggr.dao.jpa.TimeDimensionImpl-NaturalId")
@Cacheable
@Cache(usage = CacheConcurrencyStrategy.READ_ONLY)
public final class TimeDimensionImpl implements TimeDimension, Serializable {
    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter TO_STRING_FORMAT =
            DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    @Id
    @GeneratedValue(generator = "UP_TIME_DIMENSION_GEN")
    @Column(name = "TIME_ID")
    private final long id;

    @NaturalId
    @Column(name = "TD_TIME", nullable = false)
    @Convert(converter = LocalTimeColumnConverter.class)
    private final LocalTime time;

    @Column(name = "TD_HOUR", nullable = false)
    private final int hour;

    @Column(name = "TD_FIVE_MINUTE_INCREMENT", nullable = false)
    private final int fiveMinuteIncrement;

    @Column(name = "TD_MINUTE", nullable = false)
    private final int minute;

    /** NEVER used directly, simply needed for join queries */
    @SuppressWarnings("unused")
    @OneToMany(mappedBy = "timeDimension", fetch = FetchType.LAZY)
    private Collection<LoginAggregationImpl> loginAggregations;

    @Transient private int hashCode = 0;

    /** no-arg needed by hibernate */
    @SuppressWarnings("unused")
    protected TimeDimensionImpl() {
        this.id = -1;
        this.time = null;
        this.hour = -1;
        this.fiveMinuteIncrement = -1;
        this.minute = -1;
    }

    TimeDimensionImpl(LocalTime time) {
        this.id = -1;
        this.time = time.truncatedTo(ChronoUnit.MINUTES);
        this.hour = this.time.getHour();
        this.minute = this.time.getMinute();
        this.fiveMinuteIncrement = this.minute / 5;
    }

    @Override
    public long getId() {
        return this.id;
    }

    @Override
    public LocalTime getTime() {
        return this.time;
    }

    @Override
    public int getHour() {
        return this.hour;
    }

    @Override
    public int getFiveMinuteIncrement() {
        return this.fiveMinuteIncrement;
    }

    @Override
    public int getMinute() {
        return this.minute;
    }

    @Override
    public int hashCode() {
        int h = this.hashCode;
        if (h == 0) {
            final int prime = 31;
            h = 1;
            h = prime * h + ((time == null) ? 0 : time.hashCode());
            this.hashCode = h;
        }
        return h;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null) return false;
        if (!(obj instanceof TimeDimension)) return false;
        TimeDimension other = (TimeDimension) obj;
        if (time == null) {
            if (other.getTime() != null) return false;
        } else if (!time.equals(other.getTime())) return false;
        return true;
    }

    @Override
    public String toString() {
        // As Joda-Time's LocalTime printed it
        return time.format(TO_STRING_FORMAT);
    }
}
