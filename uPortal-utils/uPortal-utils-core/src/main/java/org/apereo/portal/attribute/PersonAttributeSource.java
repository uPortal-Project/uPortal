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
package org.apereo.portal.attribute;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.OrderUtils;

/**
 * Knows people and their attributes, such as an LDAP directory or a database.
 *
 * <p>The portal finds each Spring bean of this type and asks them in the order of {@link
 * #getOrder()}, then of their definition. If two sources have the same attribute of a person, the
 * first one decides its value. An empty list says that the person has no value for it, whatever the
 * later sources have. The portal then leaves the attribute out.
 *
 * <p>A source that can't answer has to throw an exception. The portal then goes on without it, and
 * keeps what it has stored about the person. An empty answer means that the person isn't known.
 *
 * @since 6.0
 */
public interface PersonAttributeSource extends Ordered {

    /** The attribute with the user name. */
    String USERNAME = "username";

    /** Stands for any text in a value that {@link #search(Map)} looks for. */
    String WILDCARD = "*";

    /**
     * @return the person with this user name, or null if this source doesn't know them
     */
    @Nullable PersonAttributes getPerson(String username);

    /**
     * Finds people by their attributes. A source leaves out an attribute that it can't search by.
     *
     * @param query the values to look for, by the name of the attribute
     */
    PeopleFound search(Map<String, List<Object>> query);

    /** The names of the attributes that people from this source can have. */
    Set<String> getAttributeNames();

    /** The names of the attributes that {@link #search(Map)} can look for. */
    Set<String> getSearchableNames();

    /** Lower values come first. The default is the one of an @Order annotation, or 0. */
    @Override
    default int getOrder() {
        return OrderUtils.getOrder(getClass(), 0);
    }
}
