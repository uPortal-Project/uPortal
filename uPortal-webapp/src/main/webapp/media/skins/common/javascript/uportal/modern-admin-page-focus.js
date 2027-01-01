/*
 * Licensed to Apereo under one or more contributor license
 * agreements. See the NOTICE file distributed with this work
 * for additional information regarding copyright ownership.
 * Apereo licenses this file to you under the Apache License,
 * Version 2.0 (the "License"); you may not use this file
 * except in compliance with the License.  You may obtain a
 * copy of the License at the following location:
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
/*
 * Moves the focus to the element of an admin page that has the autofocus attribute: the first wrong
 * field of a form, or the notice about what the last form did. The page is in a shadow root, where
 * only Chromium does this by itself. Firefox and Safari ignore the attribute there.
 */
'use strict';

document.addEventListener('DOMContentLoaded', () => {
    // Not if the user or the browser has already moved the focus
    if (document.activeElement === document.body) {
        document
            .querySelector('.up-admin-page')
            ?.shadowRoot?.querySelector('[autofocus]')
            ?.focus();
    }
});
