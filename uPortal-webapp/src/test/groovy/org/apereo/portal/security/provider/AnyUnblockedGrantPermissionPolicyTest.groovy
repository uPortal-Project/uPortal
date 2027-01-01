/**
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

package org.apereo.portal.security.provider;

import java.lang.reflect.Method;
import java.util.Date;

import org.apereo.portal.security.IPermission;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class AnyUnblockedGrantPermissionPolicyTest extends AnyUnblockedGrantPermissionPolicy {

    private static final long TWENTY_FOUR_HOURS_IN_MILLIS = 24L * 60L * 60L * 1000L;

    private IPermission activeGrantPermission = {
        IPermission result = new PermissionImpl('UP_SYSTEM');
        result.setPrincipal('local.0');
        result.setActivity('CUSTOMIZE');
        result.setType('GRANT');
        return result;
    }();
    private IPermission activeDenyPermission = {
        IPermission result = new PermissionImpl('UP_SYSTEM');
        result.setPrincipal('local.0');
        result.setActivity('CUSTOMIZE');
        result.setType('DENY');
        return result;
    }();
    private IPermission expiredGrantPermission = {
        IPermission result = new PermissionImpl('UP_SYSTEM');
        result.setPrincipal('local.0');
        result.setActivity('CUSTOMIZE');
        result.setType('GRANT');
        result.setExpires(new Date(System.currentTimeMillis() - TWENTY_FOUR_HOURS_IN_MILLIS));
        return result;
    }();
    private IPermission futureGrantPermission = {
        IPermission result = new PermissionImpl('UP_SYSTEM');
        result.setPrincipal('local.0');
        result.setActivity('CUSTOMIZE');
        result.setType('GRANT');
        result.setEffective(new Date(System.currentTimeMillis() + TWENTY_FOUR_HOURS_IN_MILLIS));
        return result;
    }();

    /*
     * Groovy 4 no longer dispatches super.x() (or this.x()) to a private method of a Java
     * superclass, so these delegate to the private methods under test reflectively.
     */
    private boolean containsType(Set<IPermission> permissions, String soughtType) {
        return (boolean) superMethod('containsType', Set, String).invoke(this, permissions, soughtType);
    }

    private Set<IPermission> removeInactivePermissions(IPermission[] perms) {
        return (Set<IPermission>) superMethod('removeInactivePermissions', IPermission[]).invoke(this, [perms] as Object[]);
    }

    private static Method superMethod(String name, Class<?>... parameterTypes) {
        Method method = AnyUnblockedGrantPermissionPolicy.getDeclaredMethod(name, parameterTypes);
        method.setAccessible(true);
        return method;
    }

    @Test
    void testContainsType() {
        Set<IPermission> onlyGrant = new HashSet([
            activeGrantPermission
        ]);
        Set<IPermission> onlyDeny = new HashSet([
            activeDenyPermission
        ]);
        Set<IPermission> bothGrantAndDeny = new HashSet([
            activeGrantPermission,
            activeDenyPermission
        ]);

        assertTrue(containsType(onlyGrant, 'GRANT'),
            'Incorrect output from containsType() -- ');
        assertFalse(containsType(onlyDeny, 'GRANT'),
            'Incorrect output from containsType() -- ');
        assertTrue(containsType(bothGrantAndDeny, 'GRANT'),
            'Incorrect output from containsType() -- ');

        assertFalse(containsType(onlyGrant, 'DENY'),
            'Incorrect output from containsType() -- ');
        assertTrue(containsType(onlyDeny, 'DENY'),
            'Incorrect output from containsType() -- ');
        assertTrue(containsType(bothGrantAndDeny, 'DENY'),
            'Incorrect output from containsType() -- ');
    }

    @Test
    void testRemoveInactivePermissions() {
        IPermission[] activePermissions = [
            activeGrantPermission
        ];
        IPermission[] inactivePermissions = [
            expiredGrantPermission,
            futureGrantPermission
        ];

        IPermission[] inpt = activePermissions + inactivePermissions;
        Set<IPermission> filteredPermissions = removeInactivePermissions(inpt);
        assertArrayEquals(activePermissions, filteredPermissions.toArray(new IPermission[0]),
            'Incorrect output from removeInactivePermissions() -- ');
    }

}
