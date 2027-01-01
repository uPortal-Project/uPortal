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
package org.apereo.portal.layout.dlm;

import java.util.List;

/** What an administrator needs to know about a DLM fragment. */
public final class FragmentSummary {

    // The JSON of /api/fragmentList has the fields in this order
    private final String name;
    private final String ownerId;
    private final double precedence;
    private final List<String> audience;
    private final List<String> portlets;

    public FragmentSummary(
            String name,
            String ownerId,
            double precedence,
            List<String> audience,
            List<String> portlets) {
        this.name = name;
        this.ownerId = ownerId;
        this.precedence = precedence;
        this.audience = List.copyOf(audience);
        this.portlets = List.copyOf(portlets);
    }

    public String getName() {
        return name;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public double getPrecedence() {
        return precedence;
    }

    /** The rules that say who gets the fragment. */
    public List<String> getAudience() {
        return audience;
    }

    /** The titles of the portlets in the fragment's layout. */
    public List<String> getPortlets() {
        return portlets;
    }
}
