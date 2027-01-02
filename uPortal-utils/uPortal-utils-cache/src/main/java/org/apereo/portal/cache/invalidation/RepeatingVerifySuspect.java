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

import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.jgroups.Address;
import org.jgroups.annotations.Property;
import org.jgroups.conf.AttributeType;
import org.jgroups.conf.ClassConfigurator;
import org.jgroups.protocols.VERIFY_SUSPECT2;
import org.jspecify.annotations.Nullable;

/**
 * {@link VERIFY_SUSPECT2} that repeats its question.
 *
 * <p>Two servers that connect to each other at the same time close one of the two connections, and
 * each can then take the other for gone. {@link VERIFY_SUSPECT2} asks such a server once whether it
 * is there. The question or its answer can be lost with the connection, and the cluster then
 * removes a server that runs, until a merge brings it back. This class asks again until it gets an
 * answer or the timeout is over.
 */
public class RepeatingVerifySuspect extends VERIFY_SUSPECT2 {

    @Property(
            description = "How long to wait for an answer before the question is sent again",
            type = AttributeType.TIME)
    protected long ask_interval = 400;

    private @Nullable Future<?> repeats;

    public RepeatingVerifySuspect() {
        // The id marks VERIFY_SUSPECT2's headers in a message. JGroups knows only its own classes.
        setId(ClassConfigurator.getProtocolId(VERIFY_SUSPECT2.class));
    }

    @Override
    public synchronized void start() throws Exception {
        super.start();
        if (repeats == null) {
            repeats =
                    timer.scheduleAtFixedRate(
                            this::askAgain, ask_interval, ask_interval, TimeUnit.MILLISECONDS);
        }
    }

    @Override
    public synchronized void stop() {
        if (repeats != null) {
            repeats.cancel(true);
            repeats = null;
        }
        super.stop();
    }

    private void askAgain() {
        // Passes on those whose time is over
        run();
        // The time of those who are suspects already goes on
        verifySuspect(currentSuspects());
    }

    private synchronized List<Address> currentSuspects() {
        return suspects.stream().map(Entry::suspect).toList();
    }
}
