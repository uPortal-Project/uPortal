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
package org.apereo.portal.adminpages.entityselector;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlets.groupselector.EntityEnum;

/**
 * What a user has chosen in the {@link EntitySelector}, and what they may choose. A page keeps it
 * in a draft. An entity's key is its type and id, such as {@code group:local.0}.
 */
public class EntitySelection implements Serializable {

    private static final long serialVersionUID = 1L;

    private final LinkedHashSet<EntityEnum> types;
    private final boolean multiple;
    private final String root;
    private final LinkedHashMap<String, String> namesByKey = new LinkedHashMap<>();

    /** What the page put in, because it was chosen and stored before. */
    private final Set<String> stored = new HashSet<>();

    /** Everything that was stored before, also what the user has taken out since. */
    private final Set<String> before = new LinkedHashSet<>();

    private boolean customGroups;

    /**
     * @param types the types of entity that can be chosen
     * @param multiple whether more than one can be chosen. If not, a choice replaces the last one
     * @param root the group or category where browsing starts
     */
    public EntitySelection(Collection<EntityEnum> types, boolean multiple, JsonEntityBean root) {
        this.types = new LinkedHashSet<>(types);
        this.multiple = multiple;
        this.root = keyOf(root);
    }

    public static String keyOf(JsonEntityBean entity) {
        return entity.getEntityType() + ":" + entity.getId();
    }

    /**
     * Offers to create a custom group in the group that is browsed. The page needs a subclass of
     * {@link org.apereo.portal.adminpages.customgroup.CustomGroupController}.
     */
    public EntitySelection withCustomGroups() {
        customGroups = true;
        return this;
    }

    boolean hasCustomGroups() {
        return customGroups;
    }

    /**
     * Puts in what was stored before, such as the members that a group has. It stays in the
     * selection until the user takes it out, also when the user may not view it.
     */
    public void addStored(JsonEntityBean entity) {
        put(entity);
        stored.add(keyOf(entity));
        before.add(keyOf(entity));
    }

    boolean isStored(String key) {
        return stored.contains(key);
    }

    boolean wasStored(String key) {
        return before.contains(key);
    }

    /** What was stored before and the user has taken out. */
    List<String> getRemovedKeys() {
        final List<String> result = new ArrayList<>(before);
        result.removeAll(namesByKey.keySet());
        return result;
    }

    /** Puts in what the user chose. The {@link EntitySelector} checks that they may. */
    void add(JsonEntityBean entity) {
        put(entity);
    }

    private void put(JsonEntityBean entity) {
        if (!canSelect(entity)) {
            throw new IllegalArgumentException("Can't select a " + entity.getEntityType());
        }
        if (!multiple) {
            namesByKey.clear();
            stored.clear();
        }
        final String name = entity.getName();
        namesByKey.put(keyOf(entity), name != null ? name : entity.getId());
    }

    void remove(String key) {
        namesByKey.remove(key);
        stored.remove(key);
    }

    public boolean canSelect(JsonEntityBean entity) {
        return types.contains(entity.getEntityType());
    }

    public boolean isSelected(JsonEntityBean entity) {
        return namesByKey.containsKey(keyOf(entity));
    }

    public boolean isEmpty() {
        return namesByKey.isEmpty();
    }

    public boolean isMultiple() {
        return multiple;
    }

    public Set<EntityEnum> getTypes() {
        return types;
    }

    public String getRoot() {
        return root;
    }

    /** The names of the chosen entities by key, in the order they were chosen. */
    Map<String, String> getNamesByKey() {
        return namesByKey;
    }

    List<String> getKeys() {
        return new ArrayList<>(namesByKey.keySet());
    }
}
