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
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.LinkedHashSet;
import java.util.Set;
import org.apereo.portal.events.aggr.AggregatedGroupConfig;
import org.apereo.portal.events.aggr.IPortalEventAggregator;
import org.apereo.portal.events.aggr.groups.AggregatedGroupMapping;
import org.apereo.portal.events.aggr.groups.AggregatedGroupMappingImpl;
import org.hibernate.annotations.Cache;
import org.hibernate.annotations.CacheConcurrencyStrategy;
import org.hibernate.annotations.Fetch;
import org.hibernate.annotations.FetchMode;
import org.hibernate.annotations.NaturalId;
import org.springframework.util.Assert;

/** */
@Entity
@Table(name = "UP_EVENT_AGGR_CONF_GROUPS")
@SequenceGenerator(
        name = "UP_EVENT_AGGR_CONF_GROUPS_GEN",
        sequenceName = "UP_EVENT_AGGR_CONF_GROUPS_SEQ",
        allocationSize = 1)
@Cacheable
@Cache(usage = CacheConcurrencyStrategy.NONSTRICT_READ_WRITE)
public class AggregatedGroupConfigImpl
        extends BaseAggregatedDimensionConfigImpl<AggregatedGroupMapping>
        implements AggregatedGroupConfig {
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(generator = "UP_EVENT_AGGR_CONF_GROUPS_GEN")
    @Column(name = "ID")
    @SuppressWarnings("unused")
    private final long id;

    @Version
    @Column(name = "ENTITY_VERSION")
    private final long entityVersion = -1;

    @NaturalId
    @Column(name = "AGGREGATOR_TYPE", nullable = false, updatable = false)
    private final Class<? extends IPortalEventAggregator> aggregatorType;

    @ManyToMany(targetEntity = AggregatedGroupMappingImpl.class, fetch = FetchType.EAGER)
    @JoinTable(
            name = "UP_EVENT_AGGR_CONF_GROUPS_INC",
            joinColumns = @JoinColumn(name = "UP_EVENT_AGGR_CONF_GROUPS_ID"),
            inverseJoinColumns = @JoinColumn(name = "GROUP_ID"))
    @Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
    @Fetch(FetchMode.JOIN)
    private final Set<AggregatedGroupMapping> includedGroups;

    @ManyToMany(targetEntity = AggregatedGroupMappingImpl.class, fetch = FetchType.EAGER)
    @JoinTable(
            name = "UP_EVENT_AGGR_CONF_GROUPS_EXC",
            joinColumns = @JoinColumn(name = "UP_EVENT_AGGR_CONF_GROUPS_ID"),
            inverseJoinColumns = @JoinColumn(name = "GROUP_ID"))
    @Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
    @Fetch(FetchMode.JOIN)
    private final Set<AggregatedGroupMapping> excludedGroups;

    @SuppressWarnings("unused")
    protected AggregatedGroupConfigImpl() {
        this.id = -1;
        this.aggregatorType = null;
        this.includedGroups = null;
        this.excludedGroups = null;
    }

    AggregatedGroupConfigImpl(Class<? extends IPortalEventAggregator> aggregatorType) {
        Assert.notNull(aggregatorType, "aggregatorType must not be null");
        this.id = -1;
        this.aggregatorType = aggregatorType;
        this.includedGroups = new LinkedHashSet<AggregatedGroupMapping>();
        this.excludedGroups = new LinkedHashSet<AggregatedGroupMapping>();
    }

    @Override
    public Class<? extends IPortalEventAggregator> getAggregatorType() {
        return this.aggregatorType;
    }

    @Override
    public long getVersion() {
        return this.entityVersion;
    }

    @Override
    public Set<AggregatedGroupMapping> getIncluded() {
        return this.includedGroups;
    }

    @Override
    public Set<AggregatedGroupMapping> getExcluded() {
        return this.excludedGroups;
    }

    @Override
    public String toString() {
        return "AggregatedGroupConfigImpl [aggregatorType=" + aggregatorType + "]";
    }
}
