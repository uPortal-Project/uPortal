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
package org.apereo.services.persondir.support;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.persondir.source.MappedAttributeSource;
import org.springframework.util.PatternMatchUtils;

/**
 * Attributes from a map in the configuration, for the XML files of sites. The key of the map is the
 * username, or another attribute that queryAttributeName names.
 *
 * @deprecated since 6.0. Write a {@link PersonAttributeSource}, which the upgrade guide shows.
 */
@Deprecated
public class ComplexStubPersonAttributeDao extends MappedAttributeSource {

    private Map<String, Map<String, List<Object>>> backingMap = Collections.emptyMap();
    private String queryAttributeName = USERNAME;

    public ComplexStubPersonAttributeDao() {
        OldNames.warn(ComplexStubPersonAttributeDao.class, PersonAttributeSource.class);
    }

    public ComplexStubPersonAttributeDao(Map<String, Map<String, List<Object>>> backingMap) {
        this();
        this.backingMap = backingMap;
    }

    public ComplexStubPersonAttributeDao(
            String queryAttributeName, Map<String, Map<String, List<Object>>> backingMap) {
        this(backingMap);
        this.queryAttributeName = queryAttributeName;
    }

    @Override
    protected List<Entry> read(List<Criterion> criteria, String username) {
        final List<Entry> entries = new ArrayList<>();
        for (final Criterion criterion : criteria) {
            if (criterion.name().equals(queryAttributeName)) {
                backingMap.forEach(
                        (key, attributes) -> {
                            if (matches(criterion, key)) {
                                entries.add(
                                        new Entry(
                                                USERNAME.equals(queryAttributeName) ? key : null,
                                                attributes));
                            }
                        });
                break;
            }
        }
        return entries;
    }

    private static boolean matches(Criterion criterion, String key) {
        return criterion.wildcards()
                ? PatternMatchUtils.simpleMatch(criterion.value(), key)
                : criterion.value().equals(key);
    }

    @Override
    public Set<String> getAttributeNames() {
        final Set<String> names = new LinkedHashSet<>();
        backingMap.values().forEach(attributes -> names.addAll(attributes.keySet()));
        return names;
    }

    @Override
    public Set<String> getSearchableNames() {
        return Set.of(USERNAME);
    }

    public void setBackingMap(Map<String, Map<String, List<Object>>> backingMap) {
        this.backingMap = backingMap;
    }

    public void setQueryAttributeName(String queryAttributeName) {
        this.queryAttributeName = queryAttributeName;
    }

    /** Has no effect. The attribute is always <code>username</code>. */
    public void setUsernameAttributeProvider(IUsernameAttributeProvider provider) {
        OldNames.check(provider);
    }
}
