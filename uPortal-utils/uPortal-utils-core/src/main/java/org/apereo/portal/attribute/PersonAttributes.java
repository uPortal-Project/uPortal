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

import java.io.Serializable;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * A person and their attributes. An attribute can have several values. The first one counts where
 * only one is needed.
 *
 * @since 6.0
 */
public interface PersonAttributes extends Principal, Serializable {

    /** The user name. */
    @Override
    String getName();

    /** The values of each attribute, by its name. Nobody may change the map. */
    Map<String, List<Object>> getAttributes();

    /**
     * @return the first value, or null if the person doesn't have the attribute
     */
    default @Nullable Object getAttributeValue(String name) {
        final List<Object> values = getAttributeValues(name);
        return values == null || values.isEmpty() ? null : values.get(0);
    }

    /**
     * @return all values, or null if the person doesn't have the attribute
     */
    default @Nullable List<Object> getAttributeValues(String name) {
        return getAttributes().get(name);
    }
}
