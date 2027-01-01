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
package org.apereo.portal.persondir;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.commons.lang3.StringUtils;
import org.apereo.portal.attribute.PeopleFound;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.attribute.SimplePersonAttributes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.scope.ScopedObject;
import org.springframework.util.Assert;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * This bean is the root of the User Attributes subsystem in uPortal. It provides support for
 * overriding certain attributes for certain users. (By default it uses a concurrent hash map to
 * manage admin-specified overrides.) It will also do its best to fill required uPortal attributes
 * if they are absent.
 *
 * @since 5.0
 */
public class PortalRootPersonAttributeDao implements PersonAttributeSource {

    /** The session-scoped bean sessionAttributesOverridesMap of PersonDirectoryConfiguration. */
    private static final String SESSION_OVERRIDES_ATTRIBUTE =
            "scopedTarget.sessionAttributesOverridesMap";

    protected static final String CUSTOMARY_FIRST_NAME_ATTRIBUTE = "givenName";
    protected static final String CUSTOMARY_LAST_NAME_ATTRIBUTE = "sn";

    private Map<String, Map<String, List<Object>>> overridesMap = new ConcurrentHashMap<>();

    private final PersonAttributeSource delegatePersonAttributeDao;

    private final Logger logger = LoggerFactory.getLogger(getClass());

    /**
     * @param delegatePersonAttributeDao the DAO whose results the overrides apply to
     */
    public PortalRootPersonAttributeDao(PersonAttributeSource delegatePersonAttributeDao) {
        Assert.notNull(delegatePersonAttributeDao, "delegatePersonAttributeDao can not be null");
        this.delegatePersonAttributeDao = delegatePersonAttributeDao;
    }

    /**
     * @return the delegatePersonAttributeDao
     */
    public PersonAttributeSource getDelegatePersonAttributeDao() {
        return delegatePersonAttributeDao;
    }

    /**
     * @return the overridesMap
     */
    public Map<String, Map<String, List<Object>>> getAttributeOverridesMap() {
        return overridesMap;
    }

    /**
     * @param overridesMap the overridesMap to set
     */
    public void setAttributeOverridesMap(Map<String, Map<String, List<Object>>> overridesMap) {
        Assert.notNull(overridesMap, "overridesMap can not be null");
        this.overridesMap = overridesMap;
    }

    public void setUserAttributeOverride(String uid, Map<String, Object> attributes) {
        final Map<String, List<Object>> overrides = new LinkedHashMap<>();
        attributes.forEach((name, value) -> overrides.put(name, Collections.singletonList(value)));
        overridesMap.put(uid, overrides);
        storeOverridesMap();
    }

    public void removeUserAttributeOverride(String uid) {
        // Remove the uid from the overrides map
        overridesMap.remove(uid);
        storeOverridesMap();
    }

    /**
     * Sets the session attribute of the map again, if the map is a session-scoped bean. A session
     * that is kept outside of the servlet container, or copied to other nodes, only gets the
     * attributes that are set.
     */
    private void storeOverridesMap() {
        if (overridesMap instanceof ScopedObject) {
            RequestContextHolder.currentRequestAttributes()
                    .setAttribute(
                            SESSION_OVERRIDES_ATTRIBUTE,
                            ((ScopedObject) overridesMap).getTargetObject(),
                            RequestAttributes.SCOPE_SESSION);
        }
    }

    /**
     * This method is for "filling" a specific individual.
     *
     * @param uid The username (identity) of a known individual
     * @return A completely "filled" person, including overrides, or <code>null</code> if the person
     *     is unknown
     */
    @Override
    public PersonAttributes getPerson(String uid) {
        final PersonAttributes result = delegatePersonAttributeDao.getPerson(uid);
        return result == null ? null : postProcessPerson(result);
    }

    /** Finds people. Each of them has the overrides and the attributes that may not be absent. */
    @Override
    public PeopleFound search(Map<String, List<Object>> query) {
        final PeopleFound found = delegatePersonAttributeDao.search(query);
        final Set<PersonAttributes> people = new LinkedHashSet<>();
        for (final PersonAttributes person : found.people()) {
            people.add(postProcessPerson(person));
        }
        return new PeopleFound(people, found.complete());
    }

    @Override
    public Set<String> getAttributeNames() {
        return delegatePersonAttributeDao.getAttributeNames();
    }

    @Override
    public Set<String> getSearchableNames() {
        return delegatePersonAttributeDao.getSearchableNames();
    }

    /**
     * Implements support for overriding attributes by administrator choice and for intelligently
     * selecting (if possible) values for 'username' and 'displayName' if none have been provided by
     * other data sources.
     *
     * @param person The user
     * @return The user, possibly with modifications
     */
    private PersonAttributes postProcessPerson(PersonAttributes person) {

        // First apply specified overrides
        PersonAttributes result =
                applyOverridesIfPresent(person); // default -- won't normally need to do anything

        result = withoutEmptyAttributes(result);

        /*
         * And secondly there are two attributes in uPortal that cause havoc if they're missing:
         *
         *   - username
         *   - displayName
         *
         * We need to do our best to provide these if the external data sources don't cover it.
         */
        result = selectUsernameIfAbsent(result);
        result = selectDisplayNameIfAbsent(result);

        logger.debug(
                "Post-processing of person with name='{}' produced the following person:  {}",
                person.getName(),
                result);

        return result;
    }

    /**
     * Leaves out the attributes that have no value. The sources before this one tell each other
     * with them that a later source doesn't count.
     */
    private static PersonAttributes withoutEmptyAttributes(PersonAttributes person) {
        final Map<String, List<Object>> attributes = new LinkedHashMap<>();
        person.getAttributes()
                .forEach(
                        (name, values) -> {
                            // A source of a site can have null in place of the list
                            final List<Object> known = new ArrayList<>();
                            if (values != null) {
                                known.addAll(values);
                                known.removeIf(Objects::isNull);
                            }
                            if (!known.isEmpty()) {
                                attributes.put(name, known);
                            }
                        });
        return attributes.equals(person.getAttributes())
                ? person
                : new SimplePersonAttributes(person.getName(), attributes);
    }

    protected PersonAttributes applyOverridesIfPresent(PersonAttributes person) {

        PersonAttributes result = person; // default -- won't normally need to do anything

        // Check for & process overrides
        final Map<String, List<Object>> overrides = overridesMap.get(person.getName());
        if (overrides != null) {
            logger.debug(
                    "Overriding the following collection of attributes for user '{}':  {}",
                    person.getName(),
                    overrides);
            final Map<String, List<Object>> attributes =
                    new LinkedHashMap<>(person.getAttributes());
            attributes.putAll(overrides);
            result = new SimplePersonAttributes(person.getName(), attributes);
        }

        return result;
    }

    protected PersonAttributes selectUsernameIfAbsent(PersonAttributes person) {

        PersonAttributes result = person; // default -- won't normally need to do anything

        if (!result.getAttributes().containsKey(USERNAME)) {
            // Alias the person.name property as the username attribute
            logger.debug("Adding attribute username='{}' for person:  ", person.getName(), person);
            final Map<String, List<Object>> attributes = person.getAttributes();
            final Map<String, List<Object>> mutableMap = new LinkedHashMap<>(attributes);
            mutableMap.put(USERNAME, Collections.singletonList(person.getName()));
            result = new SimplePersonAttributes(person.getName(), mutableMap);
        }

        return result;
    }

    protected PersonAttributes selectDisplayNameIfAbsent(PersonAttributes person) {

        PersonAttributes result = person; // default -- won't normally need to do anything

        if (!result.getAttributes().containsKey(ILocalAccountPerson.ATTR_DISPLAY_NAME)) {

            /*
             * This one is tougher;  try some common attributes, but fall back on username
             */
            final StringBuilder displayName = new StringBuilder();

            final Map<String, List<Object>> attributes = person.getAttributes();
            final String firstName =
                    attributes.containsKey(CUSTOMARY_FIRST_NAME_ATTRIBUTE)
                            ? attributes.get(CUSTOMARY_FIRST_NAME_ATTRIBUTE).get(0).toString()
                            : null;
            final String lastName =
                    attributes.containsKey(CUSTOMARY_LAST_NAME_ATTRIBUTE)
                            ? attributes.get(CUSTOMARY_LAST_NAME_ATTRIBUTE).get(0).toString()
                            : null;

            if (StringUtils.isNotBlank(firstName) && StringUtils.isNotBlank(lastName)) {
                // Prefer "${firstName} ${lastName}"
                displayName.append(firstName).append(" ").append(lastName);
            } else {
                // But fall back on username (if present)
                if (attributes.containsKey(USERNAME)) {
                    final List<Object> username = attributes.get(USERNAME);
                    if (username.size() > 0 && StringUtils.isNotBlank(username.get(0).toString())) {
                        displayName.append(username.get(0).toString());
                    }
                }
            }

            if (displayName.length() > 0) {
                logger.debug(
                        "Selected new displayName of '{}' for user '{}'",
                        displayName,
                        person.getName());
                final Map<String, List<Object>> mutableMap = new LinkedHashMap<>(attributes);
                mutableMap.put(
                        ILocalAccountPerson.ATTR_DISPLAY_NAME,
                        Collections.singletonList(displayName.toString()));
                result = new SimplePersonAttributes(person.getName(), mutableMap);
            }
        }

        return result;
    }
}
