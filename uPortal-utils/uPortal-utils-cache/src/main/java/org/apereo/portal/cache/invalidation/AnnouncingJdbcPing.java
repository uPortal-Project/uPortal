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
package org.apereo.portal.cache.invalidation;

import java.sql.Connection;
import java.sql.SQLException;
import org.jgroups.annotations.Property;
import org.jgroups.conf.AttributeType;
import org.jgroups.conf.ClassConfigurator;
import org.jgroups.protocols.JDBC_PING2;
import org.jgroups.util.Util;

/**
 * {@link JDBC_PING2} for servers that start at the same time. It has the same table and settings.
 *
 * <p>{@link JDBC_PING2} reads the table right after it has written its own row. A server can then
 * find nobody and start a cluster of its own, while the row of another one is just being written.
 * This class writes the row first and gives the others a moment to do the same.
 */
public class AnnouncingJdbcPing extends JDBC_PING2 {

    @Property(
            description =
                    "How long a server that starts waits between writing its own row and reading"
                            + " those of the others",
            type = AttributeType.TIME)
    protected long announce_time = 500;

    private volatile boolean announced;

    public AnnouncingJdbcPing() {
        // The id marks JDBC_PING2's headers in a message. JGroups knows only its own classes.
        setId(ClassConfigurator.getProtocolId(JDBC_PING2.class));
    }

    /** JGroups calls it at each attempt to join. */
    @Override
    protected void findMembersInitialDiscovery() {
        if (!announced) {
            announced = true;
            writeLocalAddress();
            Util.sleep(announce_time);
        }
        super.findMembersInitialDiscovery();
    }

    /**
     * With the default level of MySQL and MariaDB, servers that write their rows at the same time
     * can end in a deadlock, and the rows of some are then missing.
     */
    @Override
    protected Connection getConnection() throws SQLException {
        final Connection connection = super.getConnection();
        try {
            connection.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
        } catch (SQLException e) {
            connection.close();
            throw e;
        }
        return connection;
    }

    @Override
    public void stop() {
        announced = false;
        super.stop();
    }
}
