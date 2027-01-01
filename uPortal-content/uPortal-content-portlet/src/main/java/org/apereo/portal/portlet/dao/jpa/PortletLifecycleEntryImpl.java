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

import jakarta.persistence.Cacheable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Date;
import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apereo.portal.portlet.om.IPortletLifecycleEntry;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.hibernate.annotations.Cache;
import org.hibernate.annotations.CacheConcurrencyStrategy;
import org.hibernate.annotations.Immutable;

/** JPA implementation of the IPortletParameter interface. */
@Entity
@Table(name = "UP_PORTLET_LIFECYCLE")
@SequenceGenerator(
        name = "UP_PORTLET_LIFECYCLE_GEN",
        sequenceName = "UP_PORTLET_LIFECYCLE_SEQ",
        allocationSize = 5)
@Cacheable
// A lifecycle entry never changes once written. Hibernate warns about a read-only cache for an
// entity that isn't marked immutable (HHH90001003).
@Cache(usage = CacheConcurrencyStrategy.READ_ONLY)
@Immutable
public class PortletLifecycleEntryImpl implements IPortletLifecycleEntry {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(generator = "UP_PORTLET_LIFECYCLE_GEN")
    @Column(name = "ENTRY_ID")
    private final long id;

    @Column(name = "USER_ID")
    private int userId = -1;

    @Column(name = "LIFECYCLE_STATE_ID")
    private int lifecycleStateId = -1;

    @Column(name = "ENTRY_DATE")
    private Instant date = null;

    /** Default constructor required by Hibernate */
    public PortletLifecycleEntryImpl() {
        this.id = -1;
    }

    public PortletLifecycleEntryImpl(int userId, PortletLifecycleState lifecycleState, Date date) {
        this.id = -1;
        this.userId = userId;
        this.lifecycleStateId = lifecycleState.getOrder();
        this.date = date == null ? null : date.toInstant();
    }

    @Override
    public int getUserId() {
        return userId;
    }

    @Override
    public PortletLifecycleState getLifecycleState() {
        return PortletLifecycleState.forOrderValue(lifecycleStateId);
    }

    @Override
    public Date getDate() {
        return date == null ? null : Date.from(date);
    }

    @Override
    public int compareTo(IPortletLifecycleEntry o) {
        int result = getDate().compareTo(o.getDate());
        if (result == 0) {
            result = lifecycleStateId - o.getLifecycleState().getOrder();
        }
        return result;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;

        PortletLifecycleEntryImpl that = (PortletLifecycleEntryImpl) o;

        if (userId != that.userId) return false;
        if (lifecycleStateId != that.lifecycleStateId) return false;
        return date != null ? date.equals(that.date) : that.date == null;
    }

    @Override
    public int hashCode() {
        int result = userId;
        result = 31 * result + lifecycleStateId;
        result = 31 * result + (date != null ? date.hashCode() : 0);
        return result;
    }

    @Override
    public String toString() {
        return new ToStringBuilder(this)
                .append("userId", userId)
                .append("lifecycleStateId", lifecycleStateId)
                .append("date", date)
                .toString();
    }
}
