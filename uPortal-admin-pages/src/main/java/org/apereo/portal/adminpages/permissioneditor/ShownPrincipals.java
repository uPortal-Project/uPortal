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
package org.apereo.portal.adminpages.permissioneditor;

import java.io.Serializable;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The people and groups that the editor shows although they have no assignment. They are in a draft
 * and not in the URL, because there can be more of them than a URL can hold.
 */
class ShownPrincipals implements Serializable {

    private static final long serialVersionUID = 1L;

    private final LinkedHashSet<String> principals;

    ShownPrincipals(Collection<String> principals) {
        this.principals = new LinkedHashSet<>(principals);
    }

    Set<String> getPrincipals() {
        return principals;
    }
}
