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
package org.jasig.portlet.utils.jdbc;

import org.slf4j.LoggerFactory;

/**
 * The name that this class had in the library portlet-jdbc-util, for a site's own Spring XML.
 *
 * @deprecated Use {@link org.apereo.portal.jdbc.TomcatDataSourceFactory}.
 */
@Deprecated
public class TomcatDataSourceFactory extends org.apereo.portal.jdbc.TomcatDataSourceFactory {

    private static final long serialVersionUID = 1L;

    @Override
    public void afterPropertiesSet() {
        LoggerFactory.getLogger(getClass())
                .warn(
                        "The bean {} has the class {}. Use {}, because this name goes away in a"
                                + " later version",
                        getName(),
                        getClass().getName(),
                        getClass().getSuperclass().getName());
        super.afterPropertiesSet();
    }
}
