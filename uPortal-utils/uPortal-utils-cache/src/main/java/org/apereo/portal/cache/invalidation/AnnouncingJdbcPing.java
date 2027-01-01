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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import org.jgroups.Address;
import org.jgroups.Event;
import org.jgroups.PhysicalAddress;
import org.jgroups.annotations.Property;
import org.jgroups.conf.ClassConfigurator;
import org.jgroups.protocols.JDBC_PING;
import org.jgroups.protocols.PingData;
import org.jgroups.util.Responses;
import org.jgroups.util.UUID;
import org.jgroups.util.Util;

/**
 * {@link JDBC_PING} for servers that start at the same time. It has the same table and settings.
 *
 * <p>{@link JDBC_PING} reads the other servers' rows and only then writes its own. Servers that
 * start together on an empty table therefore each find nobody and form a cluster of their own, and
 * MERGE3 needs a minute or more to unite five of them. This class writes the row first and gives
 * the others a moment to do the same. Then they see each other, and GMS picks one of them to start
 * the cluster.
 *
 * <p>{@link JDBC_PING} also replaces rows in two commits. A server that reads the table between
 * them misses the coordinator, and starts a cluster of its own. Here the old rows go and the new
 * row comes in one transaction.
 */
public class AnnouncingJdbcPing extends JDBC_PING {

    @Property(
            description =
                    "How long a server that starts waits (in ms) between writing its own row and"
                            + " reading those of the others")
    protected long announce_time = 500;

    private volatile boolean announced;

    public AnnouncingJdbcPing() {
        // The id marks JDBC_PING's headers in a message. JGroups knows only its own classes.
        setId(ClassConfigurator.getProtocolId(JDBC_PING.class));
    }

    @Override
    public void findMembers(List<Address> members, boolean initialDiscovery, Responses responses) {
        if (initialDiscovery && !announced) {
            announced = true;
            writeOwnInformation(true);
            Util.sleep(announce_time);
        }
        super.findMembers(members, initialDiscovery, responses);
        if (initialDiscovery) {
            // The table has every answer there is. Without this, GMS waits for more until its
            // join_timeout, and a server that starts in that time sees this one undecided.
            responses.done();
        }
    }

    @Override
    protected synchronized void writeToDB(PingData data, String clusterName, boolean overwrite) {
        final String address = addressAsString(data.getAddress());
        inTransaction(
                connection -> {
                    if (overwrite) {
                        delete(connection, clusterName, address);
                    }
                    insert(connection, data, clusterName, address);
                });
    }

    /** Called by the coordinator, whose own row stays. */
    @Override
    protected synchronized void clearTable() {
        final PhysicalAddress physicalAddress =
                (PhysicalAddress) down(new Event(Event.GET_PHYSICAL_ADDRESS, local_addr));
        final PingData own =
                new PingData(local_addr, is_server, UUID.get(local_addr), physicalAddress)
                        .coord(is_coord);
        inTransaction(
                connection -> {
                    clear(connection);
                    insert(connection, own, cluster_name, addressAsString(local_addr));
                });
    }

    @SuppressFBWarnings(
            value = "SQL_INJECTION_JDBC",
            justification = "The statement is a setting in the site's jgroups.xml")
    private void clear(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(clear_sql)) {
            statement.execute();
        }
    }

    private void inTransaction(Changes changes) {
        final Connection connection = getConnection();
        if (connection == null) {
            // getConnection has logged why
            return;
        }
        try {
            connection.setAutoCommit(false);
            changes.apply(connection);
            connection.commit();
        } catch (SQLException e) {
            log.error("Failed to update this server's row in the discovery table", e);
            try {
                connection.rollback();
            } catch (SQLException again) {
                log.debug("Failed to roll back", again);
            }
        } finally {
            try {
                // A connection from a pool goes back as it came
                connection.setAutoCommit(true);
            } catch (SQLException e) {
                log.debug("Failed to restore autocommit", e);
            }
            closeConnection(connection);
        }
    }

    @FunctionalInterface
    private interface Changes {
        void apply(Connection connection) throws SQLException;
    }

    @Override
    public void stop() {
        announced = false;
        super.stop();
    }
}
