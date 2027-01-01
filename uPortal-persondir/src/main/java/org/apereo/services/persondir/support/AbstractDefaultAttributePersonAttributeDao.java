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

import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributeDaoFilter;
import org.apereo.services.persondir.IPersonAttributes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.support.DataAccessUtils;

/**
 * The base class that many sites used for their own source of attributes. It looks up one person
 * with {@link #getPeopleWithMultivaluedAttributes(Map, IPersonAttributeDaoFilter)}.
 *
 * @deprecated since 6.0. Implement {@link PersonAttributeSource}.
 */
@Deprecated
public abstract class AbstractDefaultAttributePersonAttributeDao implements IPersonAttributeDao {

    protected final Logger logger = LoggerFactory.getLogger(getClass());

    private IUsernameAttributeProvider usernameAttributeProvider =
            new SimpleUsernameAttributeProvider();
    private int order;
    private boolean enabled = true;
    private String[] id = {getClass().getSimpleName()};

    @Override
    public IPersonAttributes getPerson(String uid, IPersonAttributeDaoFilter filter) {
        final IPersonAttributes person =
                DataAccessUtils.singleResult(
                        getPeopleWithMultivaluedAttributes(toSeedMap(uid), filter));
        return person == null || person.getName() != null
                ? person
                : new NamedPersonImpl(uid, person.getAttributes());
    }

    protected Map<String, List<Object>> toSeedMap(String uid) {
        return Collections.singletonMap(
                usernameAttributeProvider.getUsernameAttribute(), Collections.singletonList(uid));
    }

    public IUsernameAttributeProvider getUsernameAttributeProvider() {
        return usernameAttributeProvider;
    }

    public void setUsernameAttributeProvider(IUsernameAttributeProvider provider) {
        this.usernameAttributeProvider = provider;
    }

    @Override
    public int getOrder() {
        return order;
    }

    public void setOrder(int order) {
        this.order = order;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    @Override
    public String[] getId() {
        return id;
    }

    public void setId(String... id) {
        this.id = id;
    }
}
