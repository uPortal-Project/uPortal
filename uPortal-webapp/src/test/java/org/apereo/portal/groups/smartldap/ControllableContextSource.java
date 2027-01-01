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
package org.apereo.portal.groups.smartldap;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.naming.directory.DirContext;
import org.springframework.ldap.CommunicationException;
import org.springframework.ldap.core.ContextSource;

/**
 * A ContextSource a test can turn on and off, to stand for a directory that stops answering. It
 * counts how often a connection is asked for, so a test can see how many builds a store attempted.
 * When a latch is set, the first connection blocks on it, so a test can hold a build open while
 * another thread arrives.
 */
final class ControllableContextSource implements ContextSource {

    private volatile ContextSource delegate; // null means the directory is down
    private volatile CountDownLatch block; // when set, a connection waits on it once
    private final CountDownLatch entered = new CountDownLatch(1);
    private final AtomicInteger connectionRequests = new AtomicInteger();

    void setDelegate(ContextSource delegate) {
        this.delegate = delegate;
    }

    void blockOn(CountDownLatch block) {
        this.block = block;
    }

    int connectionRequests() {
        return connectionRequests.get();
    }

    /** Waits until a connection has been asked for at least once. */
    void awaitFirstConnection() throws InterruptedException {
        entered.await(30, TimeUnit.SECONDS);
    }

    private DirContext connect() {
        connectionRequests.incrementAndGet();
        entered.countDown();
        final CountDownLatch b = block;
        if (b != null) {
            try {
                b.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        }
        final ContextSource d = delegate;
        if (d == null) {
            throw new CommunicationException(
                    new javax.naming.CommunicationException("directory is down (test)"));
        }
        return d.getReadOnlyContext();
    }

    @Override
    public DirContext getReadOnlyContext() {
        return connect();
    }

    @Override
    public DirContext getReadWriteContext() {
        return connect();
    }

    @Override
    public DirContext getContext(String principal, String credentials) {
        return connect();
    }
}
