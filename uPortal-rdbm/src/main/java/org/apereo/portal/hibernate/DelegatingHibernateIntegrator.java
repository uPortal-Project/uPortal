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
package org.apereo.portal.hibernate;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.Set;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.spi.BootstrapContext;
import org.hibernate.boot.spi.MetadataImplementor;
import org.hibernate.dialect.Dialect;
import org.hibernate.engine.config.spi.ConfigurationService;
import org.hibernate.engine.jdbc.spi.JdbcServices;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.integrator.spi.Integrator;
import org.hibernate.service.spi.SessionFactoryServiceRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Works with {@link HibernateConfigurationAware} beans to provide configuration information from
 * hibernate to other beans.
 *
 * <p>Configured via the {@link ServiceLoader} mechanism.
 */
public class DelegatingHibernateIntegrator implements Integrator {
    private static final Set<HibernateConfigurationAwareInjector> configurationAwareBeans =
            new HashSet<HibernateConfigurationAwareInjector>();
    private static final Map<String, HibernateConfiguration> hibernateInfoMap =
            new HashMap<String, DelegatingHibernateIntegrator.HibernateConfiguration>();

    protected final Logger logger = LoggerFactory.getLogger(getClass());

    public static void registerConfigurationAwareBeans(
            HibernateConfigurationAwareInjector configurationAwareBean) {
        synchronized (configurationAwareBeans) {
            // make sure any hibernate configs already loaded get injected
            for (final Map.Entry<String, HibernateConfiguration> configEntry :
                    hibernateInfoMap.entrySet()) {
                configurationAwareBean.setConfiguration(
                        configEntry.getKey(), configEntry.getValue());
            }

            configurationAwareBeans.add(configurationAwareBean);
        }
    }

    public static void unregisterConfigurationAwareBeans(
            HibernateConfigurationAwareInjector configurationAwareBean) {
        configurationAwareBeans.remove(configurationAwareBean);
    }

    @Override
    public void integrate(
            Metadata metadata,
            BootstrapContext bootstrapContext,
            SessionFactoryImplementor sessionFactory) {
        final SessionFactoryServiceRegistry serviceRegistry =
                (SessionFactoryServiceRegistry) sessionFactory.getServiceRegistry();

        final Object persistenceUnitName =
                serviceRegistry
                        .requireService(ConfigurationService.class)
                        .getSettings()
                        .get("persistenceUnitName");
        if (persistenceUnitName == null) {
            logger.warn(
                    "Hibernate configuration does not have 'persistenceUnitName' set. It will not be"
                            + " considered for injecting into HibernateConfigurationAware beans: "
                            + sessionFactory);
            return;
        }

        final HibernateConfiguration hibernateConfiguration =
                new HibernateConfiguration(
                        new MetadataSchemaTool((MetadataImplementor) metadata, serviceRegistry),
                        sessionFactory,
                        serviceRegistry);

        synchronized (configurationAwareBeans) {
            hibernateInfoMap.put(persistenceUnitName.toString(), hibernateConfiguration);

            for (final HibernateConfigurationAwareInjector configurationAwareBean :
                    configurationAwareBeans) {
                configurationAwareBean.setConfiguration(
                        persistenceUnitName.toString(), hibernateConfiguration);
            }
        }
    }

    @Override
    public void disintegrate(
            SessionFactoryImplementor sessionFactory,
            SessionFactoryServiceRegistry serviceRegistry) {
        // ignore
    }

    public static final class HibernateConfiguration {
        private final SchemaTool schemaTool;
        private final Dialect dialect;
        private final SessionFactoryImplementor sessionFactory;
        private final SessionFactoryServiceRegistry serviceRegistry;

        public HibernateConfiguration(
                SchemaTool schemaTool,
                SessionFactoryImplementor sessionFactory,
                SessionFactoryServiceRegistry serviceRegistry) {
            this.schemaTool = schemaTool;
            // Resolved now: the registry no longer answers once the session factory is closed
            this.dialect = serviceRegistry.requireService(JdbcServices.class).getDialect();
            this.sessionFactory = sessionFactory;
            this.serviceRegistry = serviceRegistry;
        }

        /** The DDL of this persistence unit, independent of the Hibernate bootstrap API. */
        public SchemaTool getSchemaTool() {
            return schemaTool;
        }

        /** The dialect the persistence unit's session factory uses. */
        public Dialect getDialect() {
            return dialect;
        }

        public SessionFactoryImplementor getSessionFactory() {
            return sessionFactory;
        }

        public SessionFactoryServiceRegistry getServiceRegistry() {
            return serviceRegistry;
        }
    }
}
