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
package org.apereo.portal.portlets.permissionsadmin;

import java.io.Serializable;
import java.util.Comparator;
import java.util.Set;
import java.util.TreeSet;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;

public class Assignment implements Comparable<Assignment>, Serializable {

    private static final long serialVersionUID = 1L;

    // Instance Members.
    private final String principalId;
    private final JsonEntityBean principal;
    private Type type;
    private final Set<Assignment> children = new TreeSet<Assignment>();
    private boolean membersAbove;

    /*
     * Public API.
     */

    public enum Type {
        INHERIT_GRANT,

        INHERIT_DENY,

        GRANT,

        DENY
    }

    /**
     * Creates a new {@see Assignment} of type {@see Type.INHERIT}.
     *
     * @param principal User or group to which this permissions record applies
     */
    public Assignment(String principalId, JsonEntityBean principal) {
        this(principalId, principal, Type.INHERIT_DENY);
    }

    /**
     * Creates a new {@see Assignment} of the specified {@see Type}.
     *
     * @param principal User or group to which this permissions record applies
     * @param type Either {@see Type.INHERIT}, {@see Type.GRANT}, or {@see Type.DENY}
     */
    public Assignment(String principalId, JsonEntityBean principal, Type type) {

        // Assertions.
        if (principal == null) {
            String msg = "Argument 'principal' cannot be null";
            throw new IllegalArgumentException(msg);
        }
        if (type == null) {
            String msg = "Argument 'type' cannot be null";
            throw new IllegalArgumentException(msg);
        }

        this.principalId = principalId;
        this.principal = principal;
        this.type = type;
    }

    public Assignment addChild(Assignment a) {

        // Assertions.
        if (a == null) {
            String msg = "Argument 'a' [Assignment] cannot be null";
            throw new IllegalArgumentException(msg);
        }

        children.add(a);
        return this;
    }

    /**
     * By name. The id tells people with the same name apart, or the set of children has only one.
     */
    @Override
    public int compareTo(Assignment a) {
        // A person has no name while the person directory is down
        final int byName =
                Comparator.nullsLast(Comparator.<String>naturalOrder())
                        .compare(this.principal.getName(), a.principal.getName());
        return byName != 0 ? byName : this.principal.getId().compareTo(a.principal.getId());
    }

    public Set<Assignment> getChildren() {
        return new TreeSet<Assignment>(children);
    }

    public JsonEntityBean getPrincipal() {
        return principal;
    }

    public Type getType() {
        return type;
    }

    public void setType(Type type) {
        this.type = type;
    }

    /** Whether this group has members that are only at an earlier place in the tree. */
    public boolean isMembersAbove() {
        return membersAbove;
    }

    public void setMembersAbove(boolean membersAbove) {
        this.membersAbove = membersAbove;
    }

    public Assignment findDescendantOrSelfIfExists(JsonEntityBean principal) {

        // Assertions.
        if (principal == null) {
            String msg = "Argument 'principal' cannot be null";
            throw new IllegalArgumentException(msg);
        }

        Assignment result = null; // default...

        if (principal.getId().equals(this.principal.getId())
                && principal
                        .getEntityTypeAsString()
                        .equals(this.principal.getEntityTypeAsString())) {
            result = this;
        } else {
            for (Assignment a : children) {
                result = a.findDescendantOrSelfIfExists(principal);
                if (result != null) {
                    break;
                }
            }
        }

        return result;
    }

    public String getPrincipalId() {
        return principalId;
    }
}
