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
package org.apereo.portal.dbmigrate.verify;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * An order-independent content hash of a table: each row's normalized values are hashed with
 * SHA-256, and the first 128 bits of the row hashes are summed (modulo 2^64 per half). The sum does
 * not depend on row order, and unlike XOR it still sees duplicate rows.
 */
public final class RowHasher {

    private static final byte[] NULL = {(byte) 0xFF, 'N', 'U', 'L', 'L'};

    private final MessageDigest digest;
    private long high;
    private long low;
    private long rows;

    public RowHasher() {
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Adds one row; each value is its canonical bytes, or null for NULL. */
    public void add(byte[][] values) {
        digest.reset();
        for (byte[] v : values) {
            if (v == null) {
                digest.update(NULL);
            } else {
                int n = v.length;
                digest.update(
                        new byte[] {
                            (byte) (n >>> 24), (byte) (n >>> 16), (byte) (n >>> 8), (byte) n
                        });
                digest.update(v);
            }
        }
        byte[] h = digest.digest();
        high += toLong(h, 0);
        low += toLong(h, 8);
        rows++;
    }

    private static long toLong(byte[] b, int off) {
        long v = 0;
        for (int i = 0; i < 8; i++) {
            v = (v << 8) | (b[off + i] & 0xFF);
        }
        return v;
    }

    /** Adds the rows of another part of the same table. */
    public void add(RowHasher other) {
        high += other.high;
        low += other.low;
        rows += other.rows;
    }

    public long rows() {
        return rows;
    }

    /** The table hash as 32 hex digits. */
    public String value() {
        return String.format("%016x%016x", high, low);
    }
}
