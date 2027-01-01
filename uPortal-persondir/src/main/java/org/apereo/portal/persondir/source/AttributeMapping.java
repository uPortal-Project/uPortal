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
package org.apereo.portal.persondir.source;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;

/**
 * Reads a map between the names of attributes, as a site writes it in its configuration.
 *
 * @since 6.0
 */
public final class AttributeMapping {

    private AttributeMapping() {}

    /**
     * @param mapping from a name to another one, or to a collection of names. No value keeps the
     *     name
     */
    public static Map<String, Set<String>> parse(Map<String, ?> mapping) {
        final Map<String, Set<String>> parsed = new LinkedHashMap<>();
        mapping.forEach(
                (from, to) -> {
                    if (StringUtils.isEmpty(from)) {
                        throw new IllegalArgumentException(
                                "The mapping of the attributes has an entry without a name");
                    }
                    final Set<String> names = new LinkedHashSet<>();
                    if (to instanceof Collection<?> several) {
                        several.forEach(name -> names.add(name == null ? from : name.toString()));
                    } else {
                        names.add(to == null ? from : to.toString());
                    }
                    parsed.put(from, names);
                });
        return parsed;
    }
}
