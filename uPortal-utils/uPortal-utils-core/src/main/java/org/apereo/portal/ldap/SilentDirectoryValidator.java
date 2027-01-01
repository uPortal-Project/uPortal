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
package org.apereo.portal.ldap;

import java.time.Duration;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.LongSupplier;
import javax.naming.directory.DirContext;
import org.jspecify.annotations.NullMarked;
import org.springframework.ldap.pool2.DirContextType;
import org.springframework.ldap.pool2.validation.DirContextValidator;

/**
 * Tests the idle connections of a pool, and waits for a silent directory once. The pool tests its
 * idle connections one after the other before it opens a new one, and each test can take the whole
 * read timeout. After such a test, the others are given up without a test for a while. The pool
 * also tests a new connection, and that test always takes place: a firewall can drop the idle ones
 * while the directory is fine.
 *
 * @since 6.0
 */
@NullMarked
public class SilentDirectoryValidator implements DirContextValidator {

    /** A test that fails sooner found a closed connection. That says nothing of the others. */
    private static final long SILENT_NANOS = Duration.ofSeconds(1).toNanos();

    private static final long PAUSE_NANOS = Duration.ofSeconds(10).toNanos();

    private final DirContextValidator validator;
    private final LongSupplier nanoTime;

    /** The connections that have passed a test, so they aren't new. */
    private final Set<DirContext> tested =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private volatile boolean silent;
    private volatile long silentSince;

    public SilentDirectoryValidator(DirContextValidator validator) {
        this(validator, System::nanoTime);
    }

    SilentDirectoryValidator(DirContextValidator validator, LongSupplier nanoTime) {
        this.validator = validator;
        this.nanoTime = nanoTime;
    }

    @Override
    public boolean validateDirContext(DirContextType contextType, DirContext dirContext) {
        final long start = nanoTime.getAsLong();
        if (silent && start - silentSince < PAUSE_NANOS && tested.contains(dirContext)) {
            return false;
        }
        final boolean valid = validator.validateDirContext(contextType, dirContext);
        final long end = nanoTime.getAsLong();
        if (!valid && end - start >= SILENT_NANOS) {
            silentSince = end;
            silent = true;
        } else if (valid) {
            silent = false;
            tested.add(dirContext);
        }
        return valid;
    }
}
