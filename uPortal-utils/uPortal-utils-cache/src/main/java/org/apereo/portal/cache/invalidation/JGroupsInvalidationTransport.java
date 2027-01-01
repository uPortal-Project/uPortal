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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.jgroups.Address;
import org.jgroups.BytesMessage;
import org.jgroups.JChannel;
import org.jgroups.MergeView;
import org.jgroups.Message;
import org.jgroups.View;
import org.jgroups.protocols.JDBC_PING2;
import org.jgroups.protocols.TCP;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sends invalidation batches over a JGroups channel of its own. In the portal the channel is built
 * from {@code properties/jgroups.xml}: it finds the other nodes through a table, and connects to
 * them with TLS and the key that the nodes of a cluster share.
 *
 * <p>{@code NAKACK2} delivers each node's messages reliably and in the order they were sent, as
 * long as the nodes see each other. A {@link MergeView}, when two parts of a split cluster find
 * each other again, is reported as {@link Receiver#membersMerged()}.
 *
 * <p>A node that ends sends an empty message after its last batch. When one goes without it, its
 * last batches may not have arrived, or it may have changed data that it told nobody of. That is
 * reported as {@link Receiver#batchesMissed()}.
 */
public final class JGroupsInvalidationTransport implements InvalidationTransport {

    /** The cluster name the portal's channel joins. */
    public static final String DEFAULT_CLUSTER_NAME = "uPortal-cache-invalidation";

    private static final Logger logger =
            LoggerFactory.getLogger(JGroupsInvalidationTransport.class);

    private final JChannel channel;
    private final String clusterName;

    /** The nodes whose last batch has arrived. */
    private final Set<Address> ended = ConcurrentHashMap.newKeySet();

    /** The nodes of the last view. Only the thread of JGroups that installs views uses it. */
    private List<Address> members = List.of();

    /** Whether a send is under way or the last one failed. */
    private volatile boolean unsent;

    /**
     * @param configuration a JGroups stack configuration: a file, URL or class path resource, such
     *     as {@code properties/jgroups.xml}
     */
    public JGroupsInvalidationTransport(String configuration, String clusterName) throws Exception {
        this(new JChannel(configuration), clusterName);
    }

    public JGroupsInvalidationTransport(JChannel channel, String clusterName) {
        this.channel = channel;
        this.clusterName = clusterName;
    }

    @Override
    public void start(Receiver receiver) throws Exception {
        requireKeystore();
        requireTable();
        channel.setDiscardOwnMessages(true);
        channel.setReceiver(
                new org.jgroups.Receiver() {
                    @Override
                    public void receive(Message message) {
                        if (message.getLength() == 0) {
                            ended.add(message.getSrc());
                            return;
                        }
                        final int start = message.getOffset();
                        receiver.receive(
                                Arrays.copyOfRange(
                                        message.getArray(), start, start + message.getLength()));
                    }

                    @Override
                    public void viewAccepted(View view) {
                        logger.info("Cache invalidation cluster view: {}", view);
                        boolean missed = false;
                        for (Address member : members) {
                            missed |= !view.containsMember(member) && !ended.remove(member);
                        }
                        members = view.getMembers();
                        ended.retainAll(members);
                        if (missed) {
                            receiver.batchesMissed();
                        }
                        if (view instanceof MergeView) {
                            receiver.membersMerged();
                        }
                    }
                });
        channel.connect(clusterName);
    }

    /**
     * JGroups starts without the keystore when it doesn't find it. The node then can't connect to
     * any other, and would run alone.
     */
    private void requireKeystore() {
        final TCP tcp = channel.getProtocolStack().findProtocol(TCP.class);
        if (tcp == null || !tcp.tls().enabled()) {
            return;
        }
        final String path = tcp.tls().getKeystorePath();
        // JGroups itself reports one that it doesn't find after this prefix
        if (path == null
                || path.isBlank()
                || !path.startsWith("classpath:")
                        && !Files.isReadable(Path.of(path))
                        && getClass().getClassLoader().getResource(path) == null) {
            throw new IllegalStateException(
                    "The portal can't read the keystore '"
                            + (path == null ? "" : path)
                            + "', with which the servers of a cluster connect to each other over"
                            + " JGroups. Create it as docs/UPGRADING-6.0.md says, and set"
                            + " uPortal.cacheManager.jgroups.tls.keystore_path to its path on each"
                            + " server.");
        }
        final String password = tcp.tls().getKeystorePassword();
        if (password == null || password.isEmpty()) {
            throw new IllegalStateException(
                    "The keystore "
                            + path
                            + " needs its password in"
                            + " uPortal.cacheManager.jgroups.tls.keystore_password.");
        }
    }

    /** Without the table JGroups only logs errors, and the node would run alone, too. */
    private void requireTable() {
        final JDBC_PING2 discovery = channel.getProtocolStack().findProtocol(JDBC_PING2.class);
        if (discovery == null) {
            return;
        }
        try {
            discovery.dump(clusterName);
        } catch (Exception e) {
            throw new IllegalStateException(
                    "The portal can't read the table through which the servers of a cluster find"
                            + " each other for JGroups, UP_JGROUPS_SERVER in the jgroups.xml of"
                            + " uPortal. If the database doesn't have it, create it as"
                            + " docs/UPGRADING-6.0.md says.",
                    e);
        }
    }

    @Override
    public void send(byte[] batch) throws Exception {
        unsent = true;
        channel.send(new BytesMessage(null, batch));
        unsent = false;
    }

    @Override
    public boolean isConnected() {
        return channel.isConnected() && channel.getView() != null;
    }

    @Override
    public void close() {
        if (isConnected() && !unsent) {
            try {
                // With RSVP in the stack, this waits until the others have it and all before it.
                // Without that, they could see this node leave before they get its last batches.
                channel.send(new BytesMessage(null).setFlag(Message.Flag.RSVP));
            } catch (Exception e) {
                logger.info("Couldn't tell the other servers that this one ends", e);
            }
        }
        channel.close();
    }

    /** The channel, for tests that split and merge the cluster. */
    JChannel getChannel() {
        return channel;
    }
}
