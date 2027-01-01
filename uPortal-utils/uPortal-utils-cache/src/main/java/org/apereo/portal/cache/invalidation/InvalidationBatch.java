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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * What one node sends in one message: its origin, a sequence number and the invalidations in the
 * order they were made.
 *
 * <p>The format: version byte (1), origin UUID (two longs), sequence (long), entry count (int),
 * then each entry as kind (byte: 1 remove, 2 clear, 3 clear all, 4 remove tagged, 5 copy), region
 * (modified UTF-8) and, for a removal, the key's length (int) and its Java serialized bytes.
 */
final class InvalidationBatch {

    static final byte VERSION = 1;

    private final UUID origin;
    private final long sequence;
    private final List<Invalidation> entries;

    InvalidationBatch(UUID origin, long sequence, List<Invalidation> entries) {
        this.origin = origin;
        this.sequence = sequence;
        this.entries = Collections.unmodifiableList(new ArrayList<>(entries));
    }

    UUID getOrigin() {
        return origin;
    }

    long getSequence() {
        return sequence;
    }

    List<Invalidation> getEntries() {
        return entries;
    }

    byte[] encode() {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeByte(VERSION);
            out.writeLong(origin.getMostSignificantBits());
            out.writeLong(origin.getLeastSignificantBits());
            out.writeLong(sequence);
            out.writeInt(entries.size());
            for (Invalidation entry : entries) {
                out.writeByte(entry.getKind().code);
                out.writeUTF(entry.getRegion());
                if (entry.getKind() == Invalidation.Kind.REMOVE
                        || entry.getKind() == Invalidation.Kind.REMOVE_TAGGED) {
                    final byte[] key = entry.getKey();
                    out.writeInt(key.length);
                    out.write(key);
                } else if (entry.getKind() == Invalidation.Kind.COPY) {
                    final byte[] key = entry.getKey();
                    out.writeInt(key.length);
                    out.write(key);
                    final byte[] value = entry.getValue();
                    out.writeInt(value.length);
                    out.write(value);
                }
            }
        } catch (IOException e) {
            // A ByteArrayOutputStream doesn't throw
            throw new IllegalStateException(e);
        }
        return bytes.toByteArray();
    }

    /** Reads a batch, or throws an {@link IOException} if it isn't one this version can read. */
    static InvalidationBatch decode(byte[] batch) throws IOException {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(batch))) {
            final byte version = in.readByte();
            if (version != VERSION) {
                throw new IOException("Batch version " + version + ", expected " + VERSION);
            }
            final UUID origin = new UUID(in.readLong(), in.readLong());
            final long sequence = in.readLong();
            final int count = in.readInt();
            if (count < 0 || count > batch.length) {
                throw new IOException("Bad entry count " + count);
            }
            final List<Invalidation> entries = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                final byte code = in.readByte();
                final Invalidation.Kind kind = Invalidation.Kind.of(code);
                if (kind == null) {
                    throw new IOException("Bad entry kind " + code);
                }
                final String region = in.readUTF();
                switch (kind) {
                    case REMOVE:
                    case REMOVE_TAGGED:
                        final byte[] key = readBytes(in, batch.length);
                        entries.add(
                                kind == Invalidation.Kind.REMOVE
                                        ? Invalidation.remove(region, key)
                                        : Invalidation.removeTagged(region, key));
                        break;
                    case COPY:
                        final byte[] copiedKey = readBytes(in, batch.length);
                        entries.add(
                                Invalidation.copy(region, copiedKey, readBytes(in, batch.length)));
                        break;
                    case CLEAR:
                        entries.add(Invalidation.clear(region));
                        break;
                    default:
                        entries.add(Invalidation.CLEAR_ALL);
                        break;
                }
            }
            if (in.read() != -1) {
                throw new IOException("Bytes after the last entry");
            }
            return new InvalidationBatch(origin, sequence, entries);
        }
    }

    private static byte[] readBytes(DataInputStream in, int limit) throws IOException {
        final int length = in.readInt();
        if (length < 0 || length > limit) {
            throw new IOException("Bad length " + length);
        }
        final byte[] bytes = new byte[length];
        in.readFully(bytes);
        return bytes;
    }
}
