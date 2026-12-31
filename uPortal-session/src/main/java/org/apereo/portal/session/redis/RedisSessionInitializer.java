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
package org.apereo.portal.session.redis;

import static org.apereo.portal.session.PortalSessionConstants.REDIS_STORE_TYPE;
import static org.apereo.portal.session.PortalSessionConstants.SESSION_STORE_TYPE_ENV_PROPERTY_NAME;
import static org.apereo.portal.session.PortalSessionConstants.SESSION_STORE_TYPE_SYSTEM_PROPERTY_NAME;

import jakarta.servlet.ServletContext;
import org.springframework.session.web.context.AbstractHttpSessionApplicationInitializer;
import org.springframework.web.filter.RequestContextFilter;

/**
 * This class is needed to enable Spring Session Redis support in uPortal. It registers the filter
 * that is needed by Spring Session to manage the session with Redis. It also ensures that the
 * filter is only registered if the session store-type is configured for Redis. The filter could
 * have instead been added to web.xml, but that would not have allowed for the feature to be
 * enabled/disabled via configuration. Note that the application properties are not available during
 * initialization, and therefore we instead check for an environment variable or system property.
 */
public class RedisSessionInitializer extends AbstractHttpSessionApplicationInitializer {

    public RedisSessionInitializer() {
        // MUST pass null here to avoid having Spring Session create a root WebApplicationContext
        // that does not work with the current uPortal setup.
        super((Class<?>[]) null);
    }

    @Override
    public void onStartup(ServletContext servletContext) {
        if (REDIS_STORE_TYPE.equals(this.getStoreTypeConfiguredValue())) {
            super.onStartup(servletContext);
        }
    }

    /**
     * Binds the request again, now with the session in Redis. {@code RequestContextListener} has
     * bound Tomcat's own request, before any filter. A session-scoped bean that a filter uses, such
     * as the user's attributes at a sign-in, would go into Tomcat's session.
     */
    @Override
    protected void afterSessionRepositoryFilter(ServletContext servletContext) {
        insertFilters(servletContext, new RequestContextFilter());
    }

    private String getStoreTypeConfiguredValue() {
        String result = System.getProperty(SESSION_STORE_TYPE_SYSTEM_PROPERTY_NAME);
        if (result == null) {
            result = getEnvironmentVariable(SESSION_STORE_TYPE_ENV_PROPERTY_NAME);
        }
        return result;
    }

    /** Tests override this, because the environment of a running JVM can't be changed. */
    String getEnvironmentVariable(String name) {
        return System.getenv(name);
    }
}
