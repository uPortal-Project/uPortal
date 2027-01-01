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
package org.apereo.portal.io;

import org.apereo.portal.groups.CompositeEntityIdentifier;
import org.apereo.portal.groups.IEntityGroup;

/** Tells why a group that has a permission can't be found. */
public final class MissingGroup {

    private MissingGroup() {}

    /**
     * Whether a group that the group service doesn't find was deleted. The local and PAGS groups
     * are in the portal's database, and a failure to read it is an exception, so a missing one was
     * deleted. Every other source, such as Grouper, can also give no group while it's away. An
     * export that took this for a deleted group would lose its permissions without an error.
     *
     * @param key the group's key with the name of its source, such as <code>local.17</code>
     */
    public static boolean isDeleted(String key) {
        final String source =
                String.valueOf(
                        new CompositeEntityIdentifier(key, IEntityGroup.class).getServiceName());
        return "local".equals(source) || "pags".equals(source);
    }
}
