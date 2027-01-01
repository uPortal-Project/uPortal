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

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apereo.portal.cache.invalidation.ServerCluster.Member;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * How long a server of a cluster goes on serving a value that another server has changed, also when
 * a server stalls or is busy. The servers are processes with the portal's caches and its transport,
 * on real sockets. The time for which a test makes the reading or the changing server stand still
 * doesn't count. Each test prints what it measured. They use the default transport, the database,
 * and one of them also uses JGroups.
 *
 * <p>The tests know nothing about the transport, so they can judge another one. They pause
 * processes with signals and compare times of processes, which needs Linux.
 */
@EnabledOnOs(OS.LINUX)
@Timeout(240)
public class ClusterStalenessTest {

    /**
     * The longest that a server may serve an old value, without the time that it or the server with
     * the change stood still.
     */
    private static final long BOUND = 10_000;

    private String name;
    private ServerCluster cluster;

    @BeforeEach
    public void readName(TestInfo test) {
        name = test.getTestMethod().orElseThrow().getName();
    }

    @AfterEach
    public void close() throws Exception {
        if (cluster != null) {
            cluster.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"database", "jgroups"})
    public void threeServersFollowEachOthersChanges(String transport) throws Exception {
        final long from = start(transport);
        Thread.sleep(8_000);
        cluster.settleAndStop(BOUND);
        assertStaleness(from);
    }

    /** A server stands still for a few seconds, as in a long garbage collection. */
    @Test
    public void aServerThatStoodStillBrieflyCatchesUp() throws Exception {
        final long from = start("database");
        Thread.sleep(1_000);
        cluster.member(1).pause(4_000);
        Thread.sleep(10_000);
        cluster.settleAndStop(BOUND);
        assertStaleness(from);
    }

    /** A server runs only a fifth of the time, as on a host with too little processor time. */
    @Test
    public void aSlowServerFollows() throws Exception {
        final long from = start("database");
        final Member slow = cluster.member(1);
        for (int i = 0; i < 40; i++) {
            slow.pause(200);
            Thread.sleep(50);
        }
        Thread.sleep(1_000);
        cluster.settleAndStop(BOUND);
        assertStaleness(from);
    }

    /**
     * An import makes many removals at once while the processors are busy. No server has the values
     * that these removals are for, so this measures how the other changes arrive meanwhile.
     */
    @Test
    public void changesArriveDuringBurstsOfRemovals() throws Exception {
        final long from = start("database");
        cluster.member(1).command("busy");
        Thread.sleep(500);
        for (int i = 0; i < 4; i++) {
            final long millis = cluster.member(0).burst(50_000);
            System.out.println("50000 removals made in " + millis + " ms");
            Thread.sleep(500);
        }
        cluster.member(1).command("calm");
        Thread.sleep(5_000);
        cluster.settleAndStop(BOUND);
        assertStaleness(from);
    }

    private long start(String transport) throws Exception {
        name += "-" + transport;
        final Path logs = Path.of("build", "cluster-staleness", name);
        Files.createDirectories(logs);
        cluster = new ServerCluster(logs, transport);
        return cluster.start();
    }

    private void assertStaleness(long from) {
        final List<Double> all = cluster.staleness(from);
        final String measured =
                String.format(
                        "%s: %d changes seen, median %.1f ms, 99th percentile %.1f ms, longest %.1f ms",
                        name,
                        all.size(),
                        all.get(all.size() / 2),
                        all.get(all.size() * 99 / 100),
                        all.get(all.size() - 1));
        System.out.println(measured);
        assertTrue(all.get(all.size() - 1) <= BOUND, measured + ", allowed " + BOUND);
    }
}
