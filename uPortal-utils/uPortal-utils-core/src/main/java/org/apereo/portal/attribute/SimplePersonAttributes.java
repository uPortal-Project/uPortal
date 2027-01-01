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

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A person with a fixed name and fixed attributes. Two of them are equal if the names are.
 *
 * @since 6.0
 */
public final class SimplePersonAttributes implements PersonAttributes {

    private static final long serialVersionUID = 1L;

    private final String name;
    private final Map<String, List<Object>> attributes;

    /**
     * @param attributes null in place of the values is the same as an empty list
     */
    public SimplePersonAttributes(String name, Map<String, ? extends List<?>> attributes) {
        this.name = Objects.requireNonNull(name, "A person needs a name");
        final Map<String, List<Object>> copy = new LinkedHashMap<>();
        attributes.forEach(
                (attribute, values) ->
                        copy.put(
                                attribute,
                                values == null
                                        ? Collections.emptyList()
                                        : Collections.unmodifiableList(new ArrayList<>(values))));
        this.attributes = Collections.unmodifiableMap(copy);
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public Map<String, List<Object>> getAttributes() {
        return attributes;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof PersonAttributes person && name.equals(person.getName());
    }

    @Override
    public int hashCode() {
        return name.hashCode();
    }

    @Override
    public String toString() {
        return name + attributes;
    }
}
