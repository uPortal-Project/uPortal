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
package org.apereo.portal.layout.dao.jpa;

import jakarta.persistence.Cacheable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.apereo.portal.layout.om.IOutputPropertyDescriptor;
import org.hibernate.annotations.Cache;
import org.hibernate.annotations.CacheConcurrencyStrategy;

/** */
@Entity
@Table(name = "UP_SS_DESC_OUTPUT_PROP")
@SequenceGenerator(
        name = "UP_SS_DESC_OUTPUT_PROP_GEN",
        sequenceName = "UP_SS_DESC_OUTPUT_PROP_SEQ",
        allocationSize = 5)
@Cacheable
@Cache(usage = CacheConcurrencyStrategy.NONSTRICT_READ_WRITE)
public class OutputPropertyDescriptorImpl extends AbstractStylesheetDataImpl
        implements IOutputPropertyDescriptor {
    @Id
    @GeneratedValue(generator = "UP_SS_DESC_OUTPUT_PROP_GEN")
    @Column(name = "SS_DESC_LAYOUT_ATTR_ID")
    private final long id;

    @Version
    @Column(name = "ENTITY_VERSION")
    private final long entityVersion;

    // Required by hibernate for reflective creation
    @SuppressWarnings("unused")
    protected OutputPropertyDescriptorImpl() {
        this.id = -1;
        this.entityVersion = -1;
    }

    public OutputPropertyDescriptorImpl(String name, Scope scope) {
        super(name, scope);
        this.id = -1;
        this.entityVersion = -1;
    }

    @Override
    public long getId() {
        return this.id;
    }

    @Override
    public String toString() {
        return "OutputPropertyDescriptorImpl [getId()="
                + this.getId()
                + ", entityVersion="
                + this.entityVersion
                + ", getName()="
                + this.getName()
                + ", getDefaultValue()="
                + this.getDefaultValue()
                + ", getScope()="
                + this.getScope()
                + ", getDescription()="
                + this.getDescription()
                + "]";
    }
}
