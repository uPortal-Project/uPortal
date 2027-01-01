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
package org.apereo.portal.jdbc;

import java.sql.SQLException;
import javax.management.JMException;
import javax.management.MBeanServer;
import javax.management.ObjectName;
import org.apache.tomcat.jdbc.pool.ConnectionPool;
import org.apache.tomcat.jdbc.pool.DataSource;
import org.apache.tomcat.jdbc.pool.PoolProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.BeanNameAware;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.FactoryBean;
import org.springframework.beans.factory.InitializingBean;

/**
 * Makes a connection pool of Tomcat JDBC from the properties of a Spring bean. The pool has the
 * name of the bean, and its figures are in JMX when there is an MBean server.
 *
 * <p>Each setting of the pool is a property of this class, because the pool reads its settings from
 * the superclass.
 */
public class TomcatDataSourceFactory extends PoolProperties
        implements FactoryBean<DataSource>, BeanNameAware, InitializingBean, DisposableBean {

    private static final long serialVersionUID = 1L;

    private static final Logger logger = LoggerFactory.getLogger(TomcatDataSourceFactory.class);

    private transient MBeanServer mBeanServer;
    private String baseObjectName = "";

    private transient DataSource pool;
    private transient ObjectName registeredName;

    public void setmBeanServer(MBeanServer mBeanServer) {
        this.mBeanServer = mBeanServer;
    }

    /** What comes before the name of the bean in the name of the MBean. */
    public void setBaseObjectName(String baseObjectName) {
        this.baseObjectName = baseObjectName;
    }

    @Override
    public void setBeanName(String name) {
        setName(name);
    }

    @Override
    public void afterPropertiesSet() {
        this.pool = new DataSource(this);
        if (this.mBeanServer != null) {
            register();
        }
    }

    @Override
    public DataSource getObject() {
        return this.pool;
    }

    @Override
    public Class<?> getObjectType() {
        return DataSource.class;
    }

    @Override
    public void destroy() {
        try {
            if (this.registeredName != null) {
                this.mBeanServer.unregisterMBean(this.registeredName);
            }
        } catch (JMException e) {
            logger.warn("Failed to remove the MBean {}", this.registeredName, e);
        } finally {
            this.registeredName = null;
            this.pool.close();
        }
    }

    /** Opens the pool. Without a database, the portal goes on and the pool opens at first use. */
    private void register() {
        final ConnectionPool opened;
        try {
            opened = this.pool.createPool();
        } catch (SQLException e) {
            logger.warn(
                    "Could not open the connection pool {}. It opens at first use, and has no"
                            + " figures in JMX until the next start",
                    getName(),
                    e);
            return;
        }
        try {
            final ObjectName name = ObjectName.getInstance(this.baseObjectName + getName());
            this.registeredName =
                    this.mBeanServer.registerMBean(opened.getJmxPool(), name).getObjectName();
            // The connections that the pool opened before it had this name
            opened.registerConnectionMBeans();
        } catch (JMException e) {
            logger.warn("The connection pool {} has no figures in JMX", getName(), e);
        }
    }
}
