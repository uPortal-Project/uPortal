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
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.Set;
import org.apereo.portal.portlet.om.IPortalCookie;
import org.apereo.portal.portlet.om.IPortletCookie;
import org.hibernate.annotations.Cache;
import org.hibernate.annotations.CacheConcurrencyStrategy;
import org.hibernate.annotations.Fetch;
import org.hibernate.annotations.FetchMode;
import org.hibernate.annotations.NaturalId;
import org.hibernate.annotations.NaturalIdCache;

/** JPA annotated {@link IPortalCookie} annotation. */
@Entity
@Table(
        name = "UP_PORTAL_COOKIES",
        indexes = {@Index(name = "IDX_UP_PRTL_CK_EXP", columnList = "EXPIRES")})
@SequenceGenerator(
        name = "UP_PORTAL_COOKIES_GEN",
        sequenceName = "UP_PORTAL_COOKIES_SEQ",
        allocationSize = 100)
@NaturalIdCache(region = "org.apereo.portal.portlet.dao.jpa.PortalCookieImpl-NaturalId")
@Cacheable
@Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
class PortalCookieImpl implements IPortalCookie {
    @Id
    @GeneratedValue(generator = "UP_PORTAL_COOKIES_GEN")
    @Column(name = "PORTAL_COOKIE_ID")
    private final long internalPortalCookieId;

    /**
     * Never negative: Hibernate takes a portal cookie with the version of a new object for one that
     * isn't stored, also while it reads the portal cookie together with its portlet cookies.
     */
    @Version
    @Column(name = "ENTITY_VERSION")
    private final long entityVersion;

    @Column(name = "CREATED", nullable = false, updatable = false)
    private Instant created;

    @Column(name = "EXPIRES", nullable = false, updatable = true)
    private Instant expires;

    @NaturalId
    @Column(name = "COOKIE_VALUE", length = 100, nullable = false)
    private final String value;

    @OneToMany(
            targetEntity = PortletCookieImpl.class,
            cascade = CascadeType.ALL,
            fetch = FetchType.EAGER,
            orphanRemoval = true)
    @JoinColumn(name = "PORTAL_COOKIE_ID")
    @Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
    @Fetch(FetchMode.JOIN)
    private Set<IPortletCookie> portletCookies;

    /** For ORM internal use only */
    @SuppressWarnings("unused")
    protected PortalCookieImpl() {
        this.internalPortalCookieId = -1;
        this.entityVersion = 0;
        this.created = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        this.expires = null;
        this.value = null;
        this.portletCookies = new HashSet<IPortletCookie>();
    }

    /**
     * @param value
     */
    PortalCookieImpl(String value, Instant expiration) {
        this.internalPortalCookieId = -1;
        this.entityVersion = 0;

        this.value = value;

        this.created = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        this.expires = expiration;
        this.portletCookies = new HashSet<IPortletCookie>();
    }

    /**
     * @return the internalPortalCookieId
     */
    public long getInternalPortalCookieId() {
        return internalPortalCookieId;
    }

    /**
     * @return the created
     */
    @Override
    public Instant getCreated() {
        return created;
    }

    /**
     * @return the expires
     */
    @Override
    public Instant getExpires() {
        return expires;
    }

    /**
     * @return the value
     */
    @Override
    public String getValue() {
        return value;
    }

    /**
     * @return the portletCookies
     */
    @Override
    public Set<IPortletCookie> getPortletCookies() {
        return portletCookies;
    }

    /**
     * @param expires the expires to set
     */
    @Override
    public void setExpires(Instant expires) {
        this.expires = expires;
    }

    @Override
    public String toString() {
        return "PortalCookieImpl [internalPortalCookieId="
                + this.internalPortalCookieId
                + ", entityVersion="
                + this.entityVersion
                + ", created="
                + this.created
                + ", expires="
                + this.expires
                + ", value="
                + this.value
                + "]";
    }

    @Override
    public int hashCode() {
        final int prime = 31;
        int result = 1;
        result = prime * result + ((this.value == null) ? 0 : this.value.hashCode());
        return result;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null) return false;
        if (getClass() != obj.getClass()) return false;
        PortalCookieImpl other = (PortalCookieImpl) obj;
        if (this.value == null) {
            if (other.value != null) return false;
        } else if (!this.value.equals(other.value)) return false;
        return true;
    }
}
