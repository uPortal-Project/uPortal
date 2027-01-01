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

import org.jgroups.JChannel;
import org.jgroups.MergeView;
import org.jgroups.Message;
import org.jgroups.ReceiverAdapter;
import org.jgroups.View;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sends invalidation batches over a JGroups channel of its own. In the portal the channel is built
 * from {@code properties/jgroups.xml}, so it finds the other nodes through {@code JDBC_PING} and
 * authenticates and encrypts its messages as the rest of the cluster does.
 *
 * <p>{@code NAKACK2} delivers each node's messages reliably and in the order they were sent, as
 * long as the nodes see each other. A {@link MergeView}, when two parts of a split cluster find
 * each other again, is reported as {@link Receiver#membersMerged()}.
 */
public final class JGroupsInvalidationTransport implements InvalidationTransport {

    /** The cluster name the portal's channel joins. */
    public static final String DEFAULT_CLUSTER_NAME = "uPortal-cache-invalidation";

    private static final Logger logger =
            LoggerFactory.getLogger(JGroupsInvalidationTransport.class);

    private final JChannel channel;
    private final String clusterName;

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
        channel.setDiscardOwnMessages(true);
        channel.setReceiver(
                new ReceiverAdapter() {
                    @Override
                    public void receive(Message message) {
                        receiver.receive(message.getBuffer());
                    }

                    @Override
                    public void viewAccepted(View view) {
                        logger.info("Cache invalidation cluster view: {}", view);
                        if (view instanceof MergeView) {
                            receiver.membersMerged();
                        }
                    }
                });
        channel.connect(clusterName);
    }

    @Override
    public void send(byte[] batch) throws Exception {
        channel.send(new Message(null, batch));
    }

    @Override
    public boolean isConnected() {
        return channel.isConnected() && channel.getView() != null;
    }

    @Override
    public void close() {
        channel.close();
    }

    /** The channel, for tests that split and merge the cluster. */
    JChannel getChannel() {
        return channel;
    }
}
