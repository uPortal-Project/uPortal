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
package org.apereo.portal.adminpages.attributeswapper;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import javax.portlet.PortletPreferences;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.persondir.PortalRootPersonAttributeDao;
import org.apereo.portal.security.IPerson;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Gives users other values of their own attributes. The values last for the session, and the stored
 * ones don't change.
 */
@Component
public class AttributeSwapper {

    /** The preference with the attributes to offer. Without it, the portal's attributes are. */
    static final String ATTRIBUTES = "attribute-swapper.attributesForm.swappableAttributes";

    /** The preference with the attributes to leave out. */
    static final String EXCLUDED_ATTRIBUTES =
            "attribute-swapper.attributesForm.swappableAttributes.exclude";

    /** The user's attribute with the names of the attributes that have another value. */
    static final String OVERRIDDEN_ATTRIBUTES =
            AttributeSwapper.class.getName() + ".OVERRIDDEN_ATTRIBUTES";

    private final Logger logger = LoggerFactory.getLogger(getClass());

    private final PortalRootPersonAttributeDao personAttributeDao;

    public AttributeSwapper(PortalRootPersonAttributeDao personAttributeDao) {
        this.personAttributeDao = personAttributeDao;
    }

    /** The attributes that the definition offers, in the order of the page. */
    public Set<String> getSwappableAttributes(PortletPreferences preferences, IPerson person) {
        final String[] configured = preferences.getValues(ATTRIBUTES, null);
        final Set<String> result;
        if (configured != null) {
            result = new LinkedHashSet<>(Arrays.asList(configured));
        } else {
            final Set<String> possible = personAttributeDao.getAttributeNames();
            result = new TreeSet<>(possible != null ? possible : getStoredValues(person).keySet());
        }
        final String[] excluded = preferences.getValues(EXCLUDED_ATTRIBUTES, null);
        if (excluded != null) {
            result.removeAll(Arrays.asList(excluded));
        }
        // The user name says whose attributes these are
        result.remove(IPerson.USERNAME);
        return result;
    }

    /** The user's attributes without the values that this page has set. */
    public Map<String, List<Object>> getStoredValues(IPerson person) {
        return getAttributes(
                personAttributeDao.getDelegatePersonAttributeDao().getPerson(person.getUserName()));
    }

    /** The user's attributes as the portal sees them now. */
    public Map<String, List<Object>> getCurrentValues(IPerson person) {
        return getAttributes(personAttributeDao.getPerson(person.getUserName()));
    }

    /**
     * Replaces the values that this page has set before. An attribute whose value is empty or the
     * stored one gets its stored values.
     */
    public void swap(IPerson person, Map<String, String> values) {
        final Map<String, List<Object>> stored = getStoredValues(person);
        final Map<String, Object> overrides = new HashMap<>();
        values.forEach(
                (name, value) -> {
                    if (!value.isEmpty() && !value.equals(first(stored, name))) {
                        overrides.put(name, value);
                    }
                });
        logger.warn("User '{}' setting attribute overrides: {}", person.getUserName(), overrides);
        personAttributeDao.setUserAttributeOverride(person.getUserName(), overrides);
        update(person, overrides.keySet());
    }

    /** Gives every attribute its stored values again. */
    public void reset(IPerson person) {
        logger.warn("User '{}' resetting to default attributes", person.getUserName());
        personAttributeDao.removeUserAttributeOverride(person.getUserName());
        update(person, Set.of());
    }

    /** The first value of the attribute as text, or an empty text. */
    static String first(Map<String, List<Object>> attributes, String name) {
        final List<Object> values = attributes.get(name);
        return values != null && !values.isEmpty() && values.get(0) != null
                ? values.get(0).toString()
                : "";
    }

    /** Brings the person of the session, who got the attributes at sign-in, up to date. */
    private void update(IPerson person, Set<String> overridden) {
        final Set<String> changed = new HashSet<>(overridden);
        final Object before = person.getAttribute(OVERRIDDEN_ATTRIBUTES);
        if (before instanceof Set) {
            ((Set<?>) before).forEach(name -> changed.add(name.toString()));
        }
        final Map<String, List<Object>> current = getCurrentValues(person);
        for (final String name : changed) {
            person.setAttribute(name, current.get(name));
        }
        person.setAttribute(
                OVERRIDDEN_ATTRIBUTES,
                overridden.isEmpty() ? null : (Object) new HashSet<>(overridden));
    }

    private static Map<String, List<Object>> getAttributes(@Nullable PersonAttributes person) {
        return person != null ? person.getAttributes() : Map.of();
    }
}
