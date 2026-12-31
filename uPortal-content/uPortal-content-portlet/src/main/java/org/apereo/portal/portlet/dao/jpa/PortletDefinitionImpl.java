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
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapKey;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.PostRemove;
import jakarta.persistence.PostUpdate;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.dao.usertype.FunctionalNameColumnConverter;
import org.apereo.portal.portlet.marketplace.IMarketplaceRating;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.om.IPortletDefinitionParameter;
import org.apereo.portal.portlet.om.IPortletDescriptorKey;
import org.apereo.portal.portlet.om.IPortletEntity;
import org.apereo.portal.portlet.om.IPortletLifecycleEntry;
import org.apereo.portal.portlet.om.IPortletPreference;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.security.IPerson;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.Cache;
import org.hibernate.annotations.CacheConcurrencyStrategy;
import org.hibernate.annotations.Fetch;
import org.hibernate.annotations.FetchMode;
import org.hibernate.annotations.NaturalId;
import org.hibernate.annotations.NaturalIdCache;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;

/** Concrete JPA-managed implementation of {@link IPortletDefinition} . */
@Entity
@Table(
        name = "UP_PORTLET_DEF",
        indexes = {@Index(name = "IDX_PORTLET_DEF__TITLE", columnList = "PORTLET_TITLE")})
@SequenceGenerator(
        name = "UP_PORTLET_DEF_GEN",
        sequenceName = "UP_PORTLET_DEF_SEQ",
        allocationSize = 5)
@NaturalIdCache(region = "org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl-NaturalId")
@Cacheable
@Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
public class PortletDefinitionImpl implements IPortletDefinition {

    /*
     * Properties are final to stop changes in code; Hibernate
     * overrides the final via reflection to set their values.
     */

    @Id
    @GeneratedValue(generator = "UP_PORTLET_DEF_GEN")
    @Column(name = "PORTLET_DEF_ID")
    private final long internalPortletDefinitionId;

    @Transient private IPortletDefinitionId portletDefinitionId = null;

    @SuppressWarnings("unused")
    @Version
    @Column(name = "ENTITY_VERSION")
    private final long entityVersion;

    /*
     * Hidden reference to the child portlet entities, used to allow cascading deletes where when a
     * portlet definition is deleted all associated entities are also deleted.  MUST BE LAZY FETCH,
     * this set should never actually be populated at runtime or performance will be TERRIBLE!
     */
    @SuppressWarnings("unused")
    @OneToMany(
            mappedBy = "portletDefinition",
            targetEntity = PortletEntityImpl.class,
            cascade = {CascadeType.ALL},
            fetch = FetchType.LAZY,
            orphanRemoval = true)
    // A delete fills this set. It must not fill the sets of others with it
    @BatchSize(size = 1)
    private Set<IPortletEntity> portletEntities = null;

    @OneToOne(
            targetEntity = PortletPreferencesImpl.class,
            cascade = {CascadeType.ALL},
            fetch = FetchType.EAGER,
            orphanRemoval = true)
    @JoinColumn(name = "PORTLET_PREFS_ID", nullable = false)
    @Fetch(FetchMode.JOIN)
    private final PortletPreferencesImpl portletPreferences;

    /**
     * Name shows in admin tools, not typically to end users. Name is useful for administratively
     * distinguishing multiple portlet publications that share a title.
     */
    @Column(name = "PORTLET_NAME", length = 128, nullable = false, unique = true)
    private String name;

    /** The "fName" of a portlet is its human-assigned unique identifier. */
    @NaturalId(mutable = true)
    @Column(name = "PORTLET_FNAME", length = 255, nullable = false)
    @Convert(converter = FunctionalNameColumnConverter.class)
    private String fname;

    @Column(name = "PORTLET_TITLE", length = 128, nullable = false)
    private String title;

    @ManyToOne(targetEntity = PortletTypeImpl.class, optional = false)
    @JoinColumn(name = "PORTLET_TYPE_ID", nullable = false)
    private IPortletType portletType;

    @Column(name = "PORTLET_DESC", length = 255)
    private String description;

    @Column(name = "AVG_RATING")
    private Double rating;

    @Column(name = "AVG_RATING_USER_COUNT")
    private Long usersRated;

    @Column(name = "PORTLET_TIMEOUT", nullable = false)
    private int timeout = 20000; // Default to a reasonable value

    @Column(name = "ACTION_TIMEOUT")
    private Integer actionTimeout = null;

    @Column(name = "EVENT_TIMEOUT")
    private Integer eventTimeout = null;

    @Column(name = "RENDER_TIMEOUT")
    private Integer renderTimeout = null;

    @Column(name = "RESOURCE_TIMEOUT")
    private Integer resourceTimeout = null;

    @OneToMany(
            targetEntity = PortletLifecycleEntryImpl.class,
            cascade = CascadeType.ALL,
            fetch = FetchType.EAGER,
            orphanRemoval = true)
    @JoinColumn(name = "PORTLET_DEF_ID", nullable = false)
    @Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
    @Fetch(FetchMode.SELECT) // FM JOIN does BAD things to collections that support duplicates
    @OrderBy("ENTRY_DATE ASC, ENTRY_ID ASC")
    private List<IPortletLifecycleEntry> lifecycleEntries = new ArrayList<>();

    /**
     * Portlet publishing parameters are portlet-specific settings defined, managed, and (typically)
     * consumed by uPortal itself.
     */
    @OneToMany(
            targetEntity = PortletDefinitionParameterImpl.class,
            cascade = CascadeType.ALL,
            fetch = FetchType.EAGER,
            orphanRemoval = true)
    @JoinColumn(name = "PORTLET_DEF_ID", nullable = false)
    @MapKey(name = "name")
    @Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
    @Fetch(FetchMode.JOIN)
    private Map<String, IPortletDefinitionParameter> parameters = new LinkedHashMap<>();

    @ElementCollection(fetch = FetchType.EAGER, targetClass = PortletLocalizationData.class)
    @CollectionTable(name = "UP_PORTLET_DEF_MDATA", joinColumns = @JoinColumn(name = "PORTLET_ID"))
    @MapKeyColumn(name = "LOCALE", length = 64)
    @Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
    @Fetch(FetchMode.JOIN)
    private final Map<String, PortletLocalizationData> localizations = new LinkedHashMap<>();

    @Embedded private PortletDescriptorKeyImpl portletDescriptorKey;

    /** Used to initialize fields after persistence actions. */
    @PostLoad
    @PostPersist
    @PostUpdate
    @PostRemove
    private void init() {
        if (this.internalPortletDefinitionId != -1
                && (this.portletDefinitionId == null
                        || this.portletDefinitionId.getLongId()
                                != this.internalPortletDefinitionId)) {
            this.portletDefinitionId =
                    PortletDefinitionIdImpl.create(this.internalPortletDefinitionId);
        }
    }

    /** Used by the ORM layer to create instances of the object. */
    @SuppressWarnings("unused")
    protected PortletDefinitionImpl() {
        this.internalPortletDefinitionId = -1;
        this.entityVersion = -1;
        this.portletPreferences = null;
    }

    public PortletDefinitionImpl(
            IPortletType portletType,
            String fname,
            String name,
            String title,
            String applicationId,
            String portletName,
            boolean isFramework) {
        Assert.notNull(portletType, "portletType must not be null");
        Assert.notNull(name, "name must not be null");
        Assert.notNull(fname, "fname must not be null");
        Assert.notNull(title, "title must not be null");
        if (!isFramework) {
            Assert.notNull(applicationId, "applicationId must not be null");
        }
        Assert.notNull(portletName, "portletName must not be null");

        this.internalPortletDefinitionId = -1;
        this.entityVersion = -1;
        this.portletPreferences = new PortletPreferencesImpl();
        this.portletType = portletType;
        this.name = name;
        this.fname = fname;
        this.title = title;

        this.portletDescriptorKey = new PortletDescriptorKeyImpl();
        this.portletDescriptorKey.setWebAppName(applicationId);
        this.portletDescriptorKey.setPortletName(portletName);
        this.portletDescriptorKey.setFrameworkPortlet(isFramework);
    }

    public PortletDefinitionImpl(
            IPortletType portletType,
            String fname,
            String name,
            String title,
            String applicationId,
            String portletName,
            boolean isFramework,
            IPortletDefinitionId Id) {
        Assert.notNull(portletType, "portletType must not be null");
        Assert.notNull(name, "name must not be null");
        Assert.notNull(fname, "fname must not be null");
        Assert.notNull(title, "title must not be null");
        if (!isFramework) {
            Assert.notNull(applicationId, "applicationId must not be null");
        }
        Assert.notNull(portletName, "portletName must not be null");

        this.internalPortletDefinitionId = Id.getLongId();
        this.entityVersion = -1;
        this.portletPreferences = new PortletPreferencesImpl();
        this.portletType = portletType;
        this.name = name;
        this.fname = fname;
        this.title = title;

        this.portletDescriptorKey = new PortletDescriptorKeyImpl();
        this.portletDescriptorKey.setWebAppName(applicationId);
        this.portletDescriptorKey.setPortletName(portletName);
        this.portletDescriptorKey.setFrameworkPortlet(isFramework);
    }

    // ** APIs for import/export support **//
    @Override
    public String getDataId() {
        return this.getFName();
    }

    @Override
    public String getDataTitle() {
        return this.getName();
    }

    @Override
    public String getDataDescription() {
        return this.getDescription();
    }

    // ** APIs for portlet definitions **//

    /**
     * @return the rating
     */
    @Override
    public Double getRating() {
        return rating;
    }

    /**
     * @param rating the rating to set. Must be within marketplaceRating range (inclusive). Can not
     *     be null.
     * @throws IllegalArgumentException If the specified rating is out of bounds
     */
    @Override
    public void setRating(Double rating) {
        Assert.notNull(rating, "Rating cannot be null.  Maybe you meant 0?");
        if (rating > IMarketplaceRating.MAX_RATING || rating < IMarketplaceRating.MIN_RATING) {
            throw new IllegalArgumentException();
        }
        this.rating = rating;
    }

    /**
     * @return the count of users that rated this portlet. Will not return null
     */
    @Override
    public Long getUsersRated() {
        return usersRated == null ? 0 : usersRated;
    }

    /**
     * @param usersRated - Number of users that rated this portlet.
     */
    @Override
    public void setUsersRated(Long usersRated) {
        Assert.isTrue(usersRated > -1L, "Number of Users that rated shouldn't be under zero");
        this.usersRated = usersRated;
    }

    /** Makes the portlet one that nobody has rated, as after its creation. */
    public void clearRating() {
        this.rating = null;
        this.usersRated = null;
    }

    /* (non-Javadoc)
     * @see org.apereo.portal.om.portlet.IPortletDefinition#getPortletDefinitionId()
     */
    @Override
    public IPortletDefinitionId getPortletDefinitionId() {
        init();
        return this.portletDefinitionId;
    }

    /* (non-Javadoc)
     * @see org.apereo.portal.portlet.om.IPortletEntity#getPortletPreferences()
     */
    @Override
    public List<IPortletPreference> getPortletPreferences() {
        return portletPreferences.getPortletPreferences();
    }

    /* (non-Javadoc)
     * @see org.apereo.portal.portlet.om.IPortletEntity#setPortletPreferences(java.util.List)
     */
    @Override
    public boolean setPortletPreferences(List<IPortletPreference> portletPreferences) {
        return this.portletPreferences.setPortletPreferences(portletPreferences);
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public void setName(String name) {
        this.name = name;
    }

    @Override
    public String getFName() {
        return fname;
    }

    @Override
    public void setFName(String fname) {
        this.fname = fname;
    }

    @Override
    public String getTitle() {
        return title;
    }

    @Override
    public void setTitle(String title) {
        this.title = title;
    }

    @Override
    public String getDescription() {
        return description;
    }

    @Override
    public void setDescription(String description) {
        this.description = description;
    }

    @Override
    public int getTimeout() {
        return timeout;
    }

    @Override
    public void setTimeout(int timeout) {
        this.timeout = timeout;
    }

    @Override
    public Integer getActionTimeout() {
        return actionTimeout;
    }

    @Override
    public void setActionTimeout(Integer actionTimeout) {
        this.actionTimeout = actionTimeout;
    }

    @Override
    public Integer getEventTimeout() {
        return eventTimeout;
    }

    @Override
    public void setEventTimeout(Integer eventTimeout) {
        this.eventTimeout = eventTimeout;
    }

    @Override
    public Integer getRenderTimeout() {
        return renderTimeout;
    }

    @Override
    public void setRenderTimeout(Integer renderTimeout) {
        this.renderTimeout = renderTimeout;
    }

    @Override
    public Integer getResourceTimeout() {
        return resourceTimeout;
    }

    @Override
    public void setResourceTimeout(Integer resourceTimeout) {
        this.resourceTimeout = resourceTimeout;
    }

    @Override
    public IPortletType getType() {
        return this.portletType;
    }

    @Override
    public String getName(String locale) {
        PortletLocalizationData localeData = localizations.get(locale);
        if (localeData != null && localeData.getName() != null) {
            return localeData.getName();
        }
        return name;
    }

    @Override
    public String getDescription(String locale) {
        PortletLocalizationData localeData = localizations.get(locale);
        if (localeData != null && localeData.getDescription() != null) {
            return localeData.getDescription();
        }
        return description;
    }

    @Override
    public String getTitle(String locale) {
        PortletLocalizationData localeData = localizations.get(locale);
        if (localeData != null && localeData.getTitle() != null) {
            return localeData.getTitle();
        }

        return title;
    }

    @Override
    public String getAlternativeMaximizedLink() {
        final IPortletDefinitionParameter alternativeMaximizedLinkParameter =
                getParameter(ALT_MAX_LINK_PARAM);

        if (null != alternativeMaximizedLinkParameter) {
            final String alternativeMaximizedLink = alternativeMaximizedLinkParameter.getValue();

            if (StringUtils.hasText(alternativeMaximizedLink)) {
                return alternativeMaximizedLink;
            }
        }

        return null;
    }

    @Override
    public String getAlternativeMaximizedLinkTarget() {
        final IPortletDefinitionParameter alternativeMaximizedLinkTargetParameter =
                getParameter(ALT_MAX_LINK_TARGET_PARAM);

        if (null != alternativeMaximizedLinkTargetParameter) {
            final String alternativeMaximizedLinkTarget =
                    alternativeMaximizedLinkTargetParameter.getValue();

            if (StringUtils.hasText(alternativeMaximizedLinkTarget)) {
                return alternativeMaximizedLinkTarget;
            }
        }

        return null;
    }

    @Override
    public String getTarget() {
        final IPortletDefinitionParameter targetParameter = getParameter(TARGET_PARAM);

        if (null != targetParameter) {
            final String target = targetParameter.getValue();

            if (StringUtils.hasText(target)) {
                return target;
            }
        }

        return null;
    }

    @Override
    public void setType(IPortletType portletType) {
        this.portletType = portletType;
    }

    @Override
    public IPortletDescriptorKey getPortletDescriptorKey() {
        return this.portletDescriptorKey;
    }

    @Override
    public void addLocalizedDescription(String locale, String chanDesc) {
        localize(locale, localeData -> localeData.setDescription(chanDesc));
    }

    @Override
    public void addLocalizedName(String locale, String chanName) {
        localize(locale, localeData -> localeData.setName(chanName));
    }

    @Override
    public void addLocalizedTitle(String locale, String chanTitle) {
        localize(locale, localeData -> localeData.setTitle(chanTitle));
    }

    /** Keeps no entry without a text, because Hibernate stores its row but doesn't load it. */
    private void localize(String locale, Consumer<PortletLocalizationData> change) {
        final PortletLocalizationData localeData =
                localizations.getOrDefault(locale, new PortletLocalizationData());
        change.accept(localeData);
        // Oracle stores an empty text as null
        if (StringUtils.hasLength(localeData.getTitle())
                || StringUtils.hasLength(localeData.getName())
                || StringUtils.hasLength(localeData.getDescription())) {
            localizations.put(locale, localeData);
        } else {
            localizations.remove(locale);
        }
    }

    @Override
    public Set<IPortletDefinitionParameter> getParameters() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(parameters.values()));
    }

    @Override
    public void setParameters(Set<IPortletDefinitionParameter> newParameters) {

        if (newParameters == null) {
            this.parameters = new LinkedHashMap<>();
        } else if (this.parameters == null) {
            this.parameters = new LinkedHashMap<>();
            for (final IPortletDefinitionParameter parameter : newParameters) {
                this.parameters.put(parameter.getName(), parameter);
            }
        } else {
            // Build map of existing parameters for tracking which parameters have been removed
            final Map<String, IPortletDefinitionParameter> oldPreferences =
                    new LinkedHashMap<>(this.parameters);

            for (final IPortletDefinitionParameter parameter : newParameters) {
                final String name = parameter.getName();

                // Remove the existing parameter from the map since it is supposed to be persisted
                final IPortletDefinitionParameter existingParameter = oldPreferences.remove(name);
                if (existingParameter == null) {
                    // New parameter, add it to the list
                    this.parameters.put(name, parameter);
                } else {
                    // Existing parameter, update the fields
                    existingParameter.setDescription(parameter.getDescription());
                    existingParameter.setValue(parameter.getValue());
                    this.parameters.put(name, existingParameter);
                }
            }

            // Remove old parameters
            this.parameters.keySet().removeAll(oldPreferences.keySet());
        }
    }

    @Override
    public IPortletDefinitionParameter getParameter(String key) {
        return this.parameters.get(key);
    }

    @Override
    public Map<String, IPortletDefinitionParameter> getParametersAsUnmodifiableMap() {
        return Collections.unmodifiableMap(this.parameters);
    }

    @Override
    public void removeParameter(IPortletDefinitionParameter parameter) {
        this.parameters.remove(parameter.getName());
    }

    @Override
    public void removeParameter(String name) {
        this.parameters.remove(name);
    }

    @Override
    public void addParameter(IPortletDefinitionParameter parameter) {
        final String name = parameter.getName();
        final IPortletDefinitionParameter existingParameter = this.parameters.get(name);
        if (existingParameter != null) {
            existingParameter.setDescription(parameter.getDescription());
            existingParameter.setValue(parameter.getValue());
        } else {
            this.parameters.put(name, parameter);
        }
    }

    @Override
    public void addParameter(String name, String value) {
        final IPortletDefinitionParameter existingParameter = this.parameters.get(name);
        if (existingParameter != null) {
            existingParameter.setValue(value);
        } else {
            this.parameters.put(name, new PortletDefinitionParameterImpl(name, value));
        }
    }

    @Override
    public EntityIdentifier getEntityIdentifier() {
        return new EntityIdentifier(
                String.valueOf(this.portletDefinitionId.getStringId()), IPortletDefinition.class);
    }

    @Override
    public PortletLifecycleState getLifecycleState() {

        final Date now = new Date();
        final IPortletLifecycleEntry currentEntry =
                lifecycleEntries.stream()
                        .filter(entry -> entry.getDate().before(now)) // Not entries in the future
                        .reduce(
                                (e1, e2) ->
                                        e1.getDate().after(e2.getDate())
                                                ? e1
                                                : e2) // Only the latest
                        .orElse(null); // Possible if the portlet is not yet fully created
        return currentEntry != null ? currentEntry.getLifecycleState() : null;
    }

    @Override
    public void updateLifecycleState(PortletLifecycleState lifecycleState, IPerson user) {
        // MySQL rounds a fraction of a second up. The entry would begin in the future, and the
        // portlet couldn't be seen until then
        updateLifecycleState(
                lifecycleState, user, Date.from(Instant.now().truncatedTo(ChronoUnit.SECONDS)));
    }

    /**
     * In {@link PortletDefinitionImpl}, this overload does all the work. (The other overload
     * forwards.) Adding <code>synchronized</code> in case two threads try to modify the collection
     * at the same time.
     */
    @Override
    public synchronized void updateLifecycleState(
            PortletLifecycleState lifecycleState, IPerson user, Date timestamp) {

        /*
         * Lifecycle entries that are scheduled for an instant
         * on or after the new entry must be cleared.
         */
        final Set<IPortletLifecycleEntry> canceledStateChanges =
                lifecycleEntries.stream()
                        // NB:  entry.getDate.equals(timestamp) does not work as expected.
                        .filter(entry -> entry.getDate().compareTo(timestamp) >= 0)
                        .collect(Collectors.toSet());
        lifecycleEntries.removeAll(canceledStateChanges);

        final IPortletLifecycleEntry newEntry =
                new PortletLifecycleEntryImpl(user.getID(), lifecycleState, timestamp);
        lifecycleEntries.add(newEntry);
    }

    @Override
    public List<IPortletLifecycleEntry> getLifecycle() {
        return Collections.unmodifiableList(lifecycleEntries);
    }

    @Override
    public void clearLifecycle() {
        // Necessary for Import/Export
        lifecycleEntries.clear();
    }

    @Override
    public int hashCode() {
        return 31 + ((this.fname == null) ? 0 : this.fname.hashCode());
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null) return false;
        if (!IPortletDefinition.class.isAssignableFrom(obj.getClass())) return false;
        final IPortletDefinition other = (IPortletDefinition) obj;
        if (this.fname == null) {
            if (other.getFName() != null) return false;
        } else if (!this.fname.equals(other.getFName())) return false;
        return true;
    }

    @Override
    public String toString() {

        ToStringBuilder toStringBuilder =
                new ToStringBuilder(this)
                        .append("definitionId", portletDefinitionId)
                        .append("fname", fname)
                        .append("descriptorKey", portletDescriptorKey)
                        .append("type", portletType);

        return toStringBuilder.toString();
    }
}
