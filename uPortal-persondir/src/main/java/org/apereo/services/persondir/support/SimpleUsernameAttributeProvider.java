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

import java.util.List;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import org.apereo.portal.attribute.PersonAttributeSource;

/**
 * @deprecated since 6.0. Nothing needs it, so leave out the property usernameAttributeProvider.
 */
@Deprecated
public class SimpleUsernameAttributeProvider implements IUsernameAttributeProvider {

    private String usernameAttribute = PersonAttributeSource.USERNAME;

    public SimpleUsernameAttributeProvider() {}

    public SimpleUsernameAttributeProvider(String usernameAttribute) {
        this.usernameAttribute = usernameAttribute;
    }

    public void setUsernameAttribute(String usernameAttribute) {
        this.usernameAttribute = usernameAttribute;
    }

    @Override
    public String getUsernameAttribute() {
        return usernameAttribute;
    }

    @Override
    public String getUsernameFromQuery(Map<String, List<Object>> query) {
        final List<Object> values = query.get(usernameAttribute);
        if (values == null || values.isEmpty() || values.get(0) == null) {
            return null;
        }
        final String username = StringUtils.trimToNull(values.get(0).toString());
        return username == null || username.contains(PersonAttributeSource.WILDCARD)
                ? null
                : username;
    }
}
