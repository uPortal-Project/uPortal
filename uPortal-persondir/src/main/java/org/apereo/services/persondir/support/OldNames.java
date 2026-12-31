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

import org.apereo.portal.attribute.PersonAttributeSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** What the classes with the names of uPortal 5 have in common. */
public final class OldNames {

    private static final Logger logger = LoggerFactory.getLogger(OldNames.class);

    private OldNames() {}

    /** Tells the site to change the class in its configuration. */
    public static void warn(Class<?> old, Class<?> current) {
        logger.warn(
                "Your configuration has a bean of the class {}, which a later version won't have."
                        + " Use {}. The upgrade guide shows how",
                old.getName(),
                current.getName());
    }

    /**
     * @throws IllegalArgumentException if the site has another attribute than username
     */
    @SuppressWarnings("deprecation")
    public static void check(IUsernameAttributeProvider provider) {
        final String attribute = provider.getUsernameAttribute();
        if (!PersonAttributeSource.USERNAME.equals(attribute)) {
            throw new IllegalArgumentException(
                    "The attribute with the username is 'username', and can't be '"
                            + attribute
                            + "'. Remove the property usernameAttributeProvider");
        }
    }
}
