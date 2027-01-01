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
package org.apereo.portal.adminpages.tenantmanager;

import java.text.Normalizer;
import java.util.Locale;

/** Makes a tenant's fname from its name. */
final class TenantFnames {

    /** Latin letters that Unicode doesn't decompose into a base letter and a mark */
    private static final String[][] LATIN_FOLDS = {
        {"\u0142", "l"}, // ł
        {"\u00f8", "o"}, // ø
        {"\u00e6", "ae"}, // æ
        {"\u0153", "oe"}, // œ
        {"\u00df", "ss"}, // ß
        {"\u0111", "d"}, // đ
        {"\u0127", "h"}, // ħ
        {"\u00fe", "th"}, // þ
    };

    private TenantFnames() {}

    /**
     * An fname made of a-z, 0-9 and _ from a tenant name: lower case, the Latin letters above
     * folded, accents dropped (Unicode NFD), and each run of other characters turned into one _. A
     * name without Latin letters or digits gives an fname too short to be valid.
     */
    static String fromName(String name) {
        String fname = name.toLowerCase(Locale.ROOT);
        for (final String[] fold : LATIN_FOLDS) {
            fname = fname.replace(fold[0], fold[1]);
        }
        fname = Normalizer.normalize(fname, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return fname.replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
    }
}
