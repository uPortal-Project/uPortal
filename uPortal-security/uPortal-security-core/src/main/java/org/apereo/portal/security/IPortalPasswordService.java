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
package org.apereo.portal.security;

public interface IPortalPasswordService {

    String encryptPassword(String cleartext);

    /**
     * Whether the password is the one of the stored hash. A refused password takes the same time
     * whatever is stored. A hash with an unknown format is refused.
     *
     * @param encrypted the stored hash, or null if there is no account or it has no password
     */
    boolean validatePassword(String cleartext, String encrypted);

    /**
     * Whether {@link #encryptPassword} now makes a hash of another format or with more iterations
     * than this one. A sign-in, which knows the password, can then store a new hash.
     *
     * @since 6.0
     */
    default boolean isUpgradeNeeded(String encrypted) {
        return false;
    }
}
