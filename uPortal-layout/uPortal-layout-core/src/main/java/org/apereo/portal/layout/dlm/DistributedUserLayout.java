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

import org.apereo.portal.layout.om.IStylesheetUserPreferences;
import org.w3c.dom.Document;

/** A user's layout and meta-data about that layout */
public class DistributedUserLayout {
    private final Document layout;
    private final IStylesheetUserPreferences distributedStructureStylesheetUserPreferences;
    private final IStylesheetUserPreferences distributedThemeStylesheetUserPreferences;
    private final boolean fragmentMissing;
    private final boolean incomplete;

    /**
     * This constructor seems to be used with fragment owners.
     *
     * @param layout
     */
    public DistributedUserLayout(Document layout) {
        this.layout = layout;
        this.distributedStructureStylesheetUserPreferences = null;
        this.distributedThemeStylesheetUserPreferences = null;
        this.fragmentMissing = false;
        this.incomplete = false;
    }

    /**
     * This constructor seems to be used with non-fragment owners.
     *
     * @param layout
     */
    public DistributedUserLayout(
            Document layout,
            IStylesheetUserPreferences distributedStructureStylesheetUserPreferences,
            IStylesheetUserPreferences distributedThemeStylesheetUserPreferences) {
        this(
                layout,
                distributedStructureStylesheetUserPreferences,
                distributedThemeStylesheetUserPreferences,
                false,
                false);
    }

    /**
     * @param fragmentMissing whether the user has changes to a fragment that couldn't be read. They
     *     are in the user's stored layout and not in this one, so this one must not be changed.
     * @param incomplete whether a later read can give more, because a fragment is missing, a group
     *     of its audience was deleted, or a source of groups didn't answer
     */
    public DistributedUserLayout(
            Document layout,
            IStylesheetUserPreferences distributedStructureStylesheetUserPreferences,
            IStylesheetUserPreferences distributedThemeStylesheetUserPreferences,
            boolean fragmentMissing,
            boolean incomplete) {
        this.layout = layout;
        this.distributedStructureStylesheetUserPreferences =
                distributedStructureStylesheetUserPreferences;
        this.distributedThemeStylesheetUserPreferences = distributedThemeStylesheetUserPreferences;
        this.fragmentMissing = fragmentMissing;
        this.incomplete = incomplete || fragmentMissing;
    }

    /**
     * @return The layout document
     */
    public Document getLayout() {
        return this.layout;
    }

    public boolean isFragmentMissing() {
        return this.fragmentMissing;
    }

    public boolean isIncomplete() {
        return this.incomplete;
    }

    public IStylesheetUserPreferences getDistributedStructureStylesheetUserPreferences() {
        return this.distributedStructureStylesheetUserPreferences;
    }

    public IStylesheetUserPreferences getDistributedThemeStylesheetUserPreferences() {
        return this.distributedThemeStylesheetUserPreferences;
    }
}
