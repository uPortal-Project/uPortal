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
package org.apereo.services.persondir.support.jdbc;

import javax.sql.DataSource;
import org.apereo.portal.persondir.source.NameValueJdbcAttributeSource;
import org.apereo.services.persondir.support.IUsernameAttributeProvider;
import org.apereo.services.persondir.support.OldNames;

/**
 * {@link NameValueJdbcAttributeSource} under its name in uPortal 5, for the XML files of sites.
 *
 * @deprecated since 6.0. Use {@link NameValueJdbcAttributeSource}, which has the same properties.
 */
@Deprecated
public class MultiRowJdbcPersonAttributeDao extends NameValueJdbcAttributeSource {

    public MultiRowJdbcPersonAttributeDao(DataSource dataSource, String sql) {
        super(dataSource, sql);
        OldNames.warn(MultiRowJdbcPersonAttributeDao.class, NameValueJdbcAttributeSource.class);
    }

    /** Has no effect. The attribute is always <code>username</code>. */
    public void setUsernameAttributeProvider(IUsernameAttributeProvider provider) {
        OldNames.check(provider);
    }
}
