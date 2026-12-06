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

import java.time.Duration;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The settings of one cache: its name, size, expiry and what it sends to the other nodes. The
 * regions are built in code from a list, so a region name such as Hibernate's {@code
 * Entity##NaturalId} never has to be valid in a configuration file.
 */
public final class CacheRegion {

    /** The size of a region without a limit on its entries. */
    public static final long UNBOUNDED = -1;

    private final String name;
    private final long maximumSize;
    private final @Nullable Duration timeToLive;
    private final @Nullable Duration timeToIdle;
    private final boolean perEntryExpiry;
    private final ReplicationMode replication;
    private final @Nullable EvictionListener evictionListener;
    private final @Nullable EntryTagger tagger;

    private CacheRegion(Builder builder) {
        this.name = builder.name;
        this.maximumSize = builder.maximumSize;
        this.timeToLive = builder.timeToLive;
        this.timeToIdle = builder.timeToIdle;
        this.perEntryExpiry = builder.perEntryExpiry;
        this.replication = builder.replication;
        this.evictionListener = builder.evictionListener;
        this.tagger = builder.tagger;
    }

    public static Builder named(String name) {
        return new Builder(name);
    }

    public String getName() {
        return name;
    }

    /** The most entries the region keeps, or {@link #UNBOUNDED}. */
    public long getMaximumSize() {
        return maximumSize;
    }

    /** How long an entry lives after it was written, or null for no limit. */
    public @Nullable Duration getTimeToLive() {
        return timeToLive;
    }

    /** How long an entry lives after it was last read or written, or null for no limit. */
    public @Nullable Duration getTimeToIdle() {
        return timeToIdle;
    }

    /** Whether a put may give the entry its own time to live. */
    public boolean hasPerEntryExpiry() {
        return perEntryExpiry;
    }

    public ReplicationMode getReplication() {
        return replication;
    }

    public @Nullable EvictionListener getEvictionListener() {
        return evictionListener;
    }

    /** What {@link InvalidatingCache#evictTagged(Object)} groups the entries by, or null. */
    public @Nullable EntryTagger getTagger() {
        return tagger;
    }

    @Override
    public String toString() {
        return name
                + "[size="
                + maximumSize
                + ", ttl="
                + timeToLive
                + ", tti="
                + timeToIdle
                + ", perEntryExpiry="
                + perEntryExpiry
                + ", "
                + replication
                + "]";
    }

    public static final class Builder {
        private final String name;
        private long maximumSize = 1000;
        private @Nullable Duration timeToLive;
        private @Nullable Duration timeToIdle;
        private boolean perEntryExpiry;
        private ReplicationMode replication = ReplicationMode.LOCAL;
        private @Nullable EvictionListener evictionListener;
        private @Nullable EntryTagger tagger;

        private Builder(String name) {
            this.name = Objects.requireNonNull(name, "name");
        }

        /**
         * The most entries the region keeps. It must be positive: Caffeine reads 0 as "keep
         * nothing", where Ehcache 2 read it as "no limit". Use {@link #unbounded()} for that.
         */
        public Builder maximumSize(long maximumSize) {
            if (maximumSize < 1) {
                throw new IllegalArgumentException(
                        name
                                + ": size "
                                + maximumSize
                                + " must be positive; use unbounded() for no limit");
            }
            this.maximumSize = maximumSize;
            return this;
        }

        /** No limit on the number of entries, as Ehcache 2's size 0. */
        public Builder unbounded() {
            this.maximumSize = UNBOUNDED;
            return this;
        }

        public Builder timeToLive(Duration timeToLive) {
            this.timeToLive = positive(timeToLive);
            return this;
        }

        public Builder timeToIdle(Duration timeToIdle) {
            this.timeToIdle = positive(timeToIdle);
            return this;
        }

        /**
         * Lets a put give its entry its own time to live ({@link InvalidatingCache#put(Object,
         * Object, Duration)}). The region's time to live applies to the other entries. A region
         * with per-entry expiry has no time to idle.
         */
        public Builder perEntryExpiry() {
            this.perEntryExpiry = true;
            return this;
        }

        public Builder replication(ReplicationMode replication) {
            this.replication = Objects.requireNonNull(replication, "replication");
            return this;
        }

        public Builder onEviction(EvictionListener evictionListener) {
            this.evictionListener = Objects.requireNonNull(evictionListener, "evictionListener");
            return this;
        }

        /**
         * Lets {@link InvalidatingCache#evictTagged(Object)} remove every entry with a tag, such as
         * every entry of one person, on every node.
         */
        public Builder taggedBy(EntryTagger tagger) {
            this.tagger = Objects.requireNonNull(tagger, "tagger");
            return this;
        }

        public CacheRegion build() {
            if (perEntryExpiry && replication == ReplicationMode.COPY) {
                throw new IllegalArgumentException(
                        name + ": a region with per-entry expiry can't copy its puts");
            }
            if (perEntryExpiry && timeToIdle != null) {
                throw new IllegalArgumentException(
                        name + ": a region with per-entry expiry can't have a time to idle");
            }
            return new CacheRegion(this);
        }

        private Duration positive(Duration duration) {
            if (duration.isNegative() || duration.isZero()) {
                throw new IllegalArgumentException(name + ": expiry must be positive: " + duration);
            }
            return duration;
        }
    }
}
