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
package org.apereo.portal.services;

import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.portlets.swapper.IdentitySwapperSecurityContext;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.utils.SourceFailures;
import org.jspecify.annotations.NullMarked;
import org.springframework.stereotype.Service;

/**
 * A session keeps the attributes that the person got at sign-in. If a source of attributes didn't
 * answer then, the person has a mark, and gets the others when all sources answer again.
 *
 * @since 6.0
 */
@Service
@NullMarked
public class SignInAttributes {

    /** An attribute of the person, with the names of the sources that didn't answer. */
    static final String FAILED_SOURCES = SignInAttributes.class.getName() + ".failedSources";

    @Resource(name = "personAttributeDao")
    private PersonAttributeSource personAttributeDao;

    // Has no @Nullable: Spring sets the DAO
    @SuppressWarnings("NullAway.Init")
    public SignInAttributes() {}

    SignInAttributes(PersonAttributeSource personAttributeDao) {
        this.personAttributeDao = personAttributeDao;
    }

    /** Gives the person the attributes of all sources that answer. */
    public void set(IPerson person) {
        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            final PersonAttributes attributes = personAttributeDao.getPerson(person.getUserName());
            // Null if no source knows the person, and an empty map if one does and has no
            // attributes
            if (attributes != null) {
                person.setAttributes(attributes.getAttributes());
            }
            person.setAttribute(
                    FAILED_SOURCES,
                    failures.isEmpty() ? null : new ArrayList<Object>(failures.getSources()));
        }
    }

    /**
     * Adds the attributes that are missing since the sign-in, if there are any and all sources
     * answer now. Otherwise the failure is noted again. Attributes that the person has stay as they
     * are.
     *
     * <p>If an administrator acts as the person, the session keeps what it has.
     */
    public void complete(IPerson person) {
        final Object[] failedSources = person.getAttributeValues(FAILED_SOURCES);
        if (failedSources == null) {
            return;
        }
        if (person.getSecurityContext() instanceof IdentitySwapperSecurityContext) {
            final List<String> sources = new ArrayList<>();
            for (final Object source : failedSources) {
                sources.add(String.valueOf(source));
            }
            SourceFailures.repeat(sources);
            return;
        }
        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            final PersonAttributes attributes = personAttributeDao.getPerson(person.getUserName());
            if (!failures.isEmpty()) {
                return;
            }
            if (attributes != null) {
                final Map<String, List<Object>> missing = new HashMap<>(attributes.getAttributes());
                missing.keySet().removeAll(person.getAttributeMap().keySet());
                person.setAttributes(missing);
            }
            person.setAttribute(FAILED_SOURCES, null);
        }
    }
}
