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

/**
 * Carries the invalidation batches of {@link InvalidationChannel} between the nodes of a cluster.
 * uPortal has {@link JGroupsInvalidationTransport} and {@link DatabaseInvalidationTransport}. A
 * transport has to deliver each node's batches to every other node. When nodes that couldn't reach
 * each other can again, it has to call {@link Receiver#membersMerged()} or {@link
 * Receiver#batchesMissed()}. It has to call {@code batchesMissed()} when batches were lost or may
 * have been. It doesn't have to deliver a node's own batches back to it. The channel detects a lost
 * or repeated batch from its sequence number.
 */
public interface InvalidationTransport extends AutoCloseable {

    /** Joins the cluster. Batches from the other nodes go to {@code receiver} from then on. */
    void start(Receiver receiver) throws Exception;

    /** Sends a batch to the other nodes. The channel calls it from one thread only. */
    void send(byte[] batch) throws Exception;

    /** Whether this node is in the cluster now, as far as the transport can tell. */
    default boolean isConnected() {
        return true;
    }

    /** Leaves the cluster. It is also called after a {@link #start} that failed. */
    @Override
    void close();

    interface Receiver {

        /** A batch from another node, in the order that node sent it. */
        void receive(byte[] batch);

        /**
         * Nodes that couldn't reach each other can again, as after a network split. Batches sent
         * meanwhile may not have arrived.
         */
        void membersMerged();

        /**
         * Batches of another node were lost, or may have been. This always empties the caches. A
         * site can turn that off for {@link #membersMerged()}, which is for a split that healed.
         */
        void batchesMissed();
    }
}
