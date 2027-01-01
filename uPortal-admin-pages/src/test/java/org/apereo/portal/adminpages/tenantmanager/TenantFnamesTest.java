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

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** A tenant name in any script gets an fname made of a-z, 0-9 and _ (MOD-I233). */
public class TenantFnamesTest {

    @Test
    public void dropsAccents() {
        assertEquals("universite_laval", TenantFnames.fromName("Université Laval"));
    }

    @Test
    public void foldsLatinLettersWithoutADecomposition() {
        assertEquals("universitat_gottingen", TenantFnames.fromName("Universität Göttingen"));
        assertEquals("lodz_tech", TenantFnames.fromName("Łódź Tech"));
        assertEquals("aero_ost_strasse", TenantFnames.fromName("Ærø Øst Straße"));
    }

    /** The form then asks for one. */
    @Test
    public void hasNothingForANameWithoutLatinLetters() {
        assertEquals("", TenantFnames.fromName("北海道大学"));
    }
}
