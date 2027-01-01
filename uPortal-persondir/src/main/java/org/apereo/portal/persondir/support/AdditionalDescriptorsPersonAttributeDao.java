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
package org.apereo.portal.persondir.support;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apereo.portal.attribute.PeopleFound;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.attribute.SimplePersonAttributes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The attributes that came with the request or the sign-in, such as those from CAS. They are known
 * for the current user only, and nobody can search by them.
 */
public class AdditionalDescriptorsPersonAttributeDao implements PersonAttributeSource {

    private final Logger logger = LoggerFactory.getLogger(getClass());

    private IAdditionalDescriptors descriptors;
    private PersonManagerCurrentUserProvider currentUserProvider;

    /** The attributes. This is a session-scoped bean in most cases. */
    public void setDescriptors(IAdditionalDescriptors descriptors) {
        this.descriptors = descriptors;
    }

    /** Knows whose attributes these are, if the descriptors have no name. */
    public void setCurrentUserProvider(PersonManagerCurrentUserProvider currentUserProvider) {
        this.currentUserProvider = currentUserProvider;
    }

    @Override
    public PersonAttributes getPerson(String username) {
        String owner = descriptors.getName();
        if (owner == null && currentUserProvider != null) {
            owner = currentUserProvider.getCurrentUserName();
        }
        if (owner == null) {
            logger.warn("Nobody knows whose attributes these are: {}", descriptors);
            return null;
        }
        return owner.equals(username.trim())
                ? new SimplePersonAttributes(owner, descriptors.getAttributes())
                : null;
    }

    @Override
    public PeopleFound search(Map<String, List<Object>> query) {
        return PeopleFound.nobody();
    }

    @Override
    public Set<String> getAttributeNames() {
        return Collections.emptySet();
    }

    @Override
    public Set<String> getSearchableNames() {
        return Collections.emptySet();
    }
}
