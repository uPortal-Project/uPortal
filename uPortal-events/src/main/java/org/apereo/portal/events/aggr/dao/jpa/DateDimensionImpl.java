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
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.IsoFields;
import java.util.Collection;
import org.apereo.portal.dao.usertype.LocalDateColumnConverter;
import org.apereo.portal.events.aggr.DateDimension;
import org.apereo.portal.events.aggr.login.LoginAggregationImpl;
import org.hibernate.annotations.Cache;
import org.hibernate.annotations.CacheConcurrencyStrategy;
import org.hibernate.annotations.NaturalId;
import org.hibernate.annotations.NaturalIdCache;

/** */
@Entity
@Table(
        name = "UP_DATE_DIMENSION",
        indexes = {
            @Index(name = "IDX_UP_DD_YEAR", columnList = "DD_YEAR"),
            @Index(name = "IDX_UP_DD_MONTH", columnList = "DD_MONTH"),
            @Index(name = "IDX_UP_DD_DAY", columnList = "DD_DAY"),
            @Index(name = "IDX_UP_DD_WEEK", columnList = "DD_WEEK"),
            @Index(name = "IDX_UP_DD_QUARTER", columnList = "DD_QUARTER"),
            @Index(name = "IDX_UP_DD_TERM", columnList = "DD_TERM")
        })
@SequenceGenerator(
        name = "UP_DATE_DIMENSION_GEN",
        sequenceName = "UP_DATE_DIMENSION_SEQ",
        allocationSize = 1)
@NaturalIdCache(region = "org.apereo.portal.events.aggr.dao.jpa.DateDimensionImpl-NaturalId")
@Cacheable
@Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
public class DateDimensionImpl implements DateDimension, Serializable {
    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter TO_STRING_FORMAT =
            DateTimeFormatter.ofPattern("uuuu-MM-dd xxx");

    @Id
    @GeneratedValue(generator = "UP_DATE_DIMENSION_GEN")
    @Column(name = "DATE_ID")
    private final long id;

    @NaturalId
    @Column(name = "DD_DATE", nullable = false, updatable = false)
    @Convert(converter = LocalDateColumnConverter.class)
    private final LocalDate date;

    @Column(name = "DD_YEAR", nullable = false, updatable = false)
    private final int year;

    @Column(name = "DD_MONTH", nullable = false, updatable = false)
    private final int month;

    @Column(name = "DD_DAY", nullable = false, updatable = false)
    private final int day;

    @Column(name = "DD_WEEK", nullable = false, updatable = false)
    private final int week;

    @Column(name = "DD_QUARTER", nullable = false)
    private int quarter;

    @Column(name = "DD_TERM", length = 200)
    private String term;

    /** NEVER used directly, simply needed for join queries */
    @SuppressWarnings("unused")
    @OneToMany(mappedBy = "dateDimension", fetch = FetchType.LAZY)
    private Collection<LoginAggregationImpl> loginAggregations;

    @Transient private int hashCode = 0;

    /** no-arg needed by hibernate */
    @SuppressWarnings("unused")
    protected DateDimensionImpl() {
        this.id = -1;
        this.date = null;
        this.year = -1;
        this.month = -1;
        this.day = -1;
        this.week = -1;
        this.quarter = -1;
        this.term = null;
    }

    DateDimensionImpl(LocalDate date, int quarter, String term) {
        if (quarter < 0 || quarter > 3) {
            throw new IllegalArgumentException(
                    "Quarter must be between 0 and 3, it is: " + quarter);
        }

        this.id = -1;
        this.date = date;
        this.year = date.getYear();
        this.month = date.getMonthValue();
        this.day = date.getDayOfMonth();
        this.week =
                (date.get(IsoFields.WEEK_BASED_YEAR) * 100)
                        + date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
        this.quarter = quarter;
        this.term = term;
    }

    @Override
    public long getId() {
        return this.id;
    }

    @Override
    public LocalDate getDate() {
        return this.date;
    }

    @Override
    public int getYear() {
        return this.year;
    }

    @Override
    public int getQuarter() {
        return this.quarter;
    }

    @Override
    public int getMonth() {
        return this.month;
    }

    @Override
    public int getWeek() {
        return this.week;
    }

    @Override
    public int getDay() {
        return this.day;
    }

    @Override
    public String getTerm() {
        return this.term;
    }

    @Override
    public void setTerm(String term) {
        if (this.term != null) {
            throw new IllegalStateException("term is already set");
        }
        this.term = term;
    }

    @Override
    public int hashCode() {
        int h = this.hashCode;
        if (h == 0) {
            final int prime = 31;
            h = 1;
            h = prime * h + ((getDate() == null) ? 0 : getDate().hashCode());
            this.hashCode = h;
        }
        return h;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null) return false;
        if (!(obj instanceof DateDimension)) return false;
        DateDimension other = (DateDimension) obj;
        if (getDate() == null) {
            if (other.getDate() != null) return false;
        } else if (!getDate().equals(other.getDate())) return false;
        return true;
    }

    @Override
    public String toString() {
        // The date and the JVM zone's offset at its start, as Joda-Time's DateMidnight printed it
        return getDate().atStartOfDay(ZoneId.systemDefault()).format(TO_STRING_FORMAT);
    }
}
