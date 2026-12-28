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
package org.apereo.portal.persondir.dao.jpa;

import jakarta.persistence.Cacheable;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import org.apereo.portal.dao.usertype.NullSafeStringColumnConverter;
import org.hibernate.annotations.Cache;
import org.hibernate.annotations.CacheConcurrencyStrategy;
import org.hibernate.annotations.Fetch;
import org.hibernate.annotations.FetchMode;

@Entity
@Table(
        name = "UP_PERSON_ATTR",
        // The join column of LocalAccountPersonImpl.attributes, read at each sign-in
        indexes = @Index(name = "IDX_UP_PERSON_ATTR__USER_DIR", columnList = "USER_DIR_ID"))
@SequenceGenerator(
        name = "UP_PERSON_ATTR_GEN",
        sequenceName = "UP_PERSON_ATTR_SEQ",
        allocationSize = 10)
@Cacheable
@Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
class LocalAccountPersonAttributeImpl implements Serializable {
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(generator = "UP_PERSON_ATTR_GEN")
    private final int id;

    @Version
    @Column(name = "ENTITY_VERSION")
    private final long entityVersion;

    @Column(name = "ATTR_NAME", nullable = false)
    private String name;

    @ElementCollection(fetch = FetchType.EAGER)
    @JoinTable(name = "UP_PERSON_ATTR_VALUES", joinColumns = @JoinColumn(name = "ATTR_ID"))
    @OrderColumn(name = "VALUE_ORDER")
    @Convert(converter = NullSafeStringColumnConverter.class)
    @Column(name = "ATTR_VALUE")
    @Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
    @Fetch(FetchMode.JOIN)
    private final List<String> values = new ArrayList<String>(0);

    @SuppressWarnings("unused")
    protected LocalAccountPersonAttributeImpl() {
        this.id = -1;
        this.entityVersion = -1;
    }

    public LocalAccountPersonAttributeImpl(String name, List<String> values) {
        this.id = -1;
        this.entityVersion = -1;
        this.name = name;
        this.setValues(values);
    }

    public List<String> getValues() {
        return values;
    }

    public void setValues(List<String> values) {
        this.values.clear();
        if (values != null) {
            this.values.addAll(values);
        }
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    @Override
    public int hashCode() {
        final int prime = 31;
        int result = 1;
        result = prime * result + ((name == null) ? 0 : name.hashCode());
        result = prime * result + ((values == null) ? 0 : values.hashCode());
        return result;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (obj == null) {
            return false;
        }
        if (!(obj instanceof LocalAccountPersonAttributeImpl)) {
            return false;
        }
        LocalAccountPersonAttributeImpl other = (LocalAccountPersonAttributeImpl) obj;
        if (name == null) {
            if (other.name != null) {
                return false;
            }
        } else if (!name.equals(other.name)) {
            return false;
        }
        if (values == null) {
            if (other.values != null) {
                return false;
            }
        } else if (!values.equals(other.values)) {
            return false;
        }
        return true;
    }

    @Override
    public String toString() {
        return "LocalAccountPersonAttributeImpl [id="
                + this.id
                + ", entityVersion="
                + this.entityVersion
                + ", name="
                + this.name
                + "]";
    }
}
