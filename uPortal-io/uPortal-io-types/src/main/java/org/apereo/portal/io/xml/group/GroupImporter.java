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
package org.apereo.portal.io.xml.group;

import java.util.Map;
import javax.sql.DataSource;
import org.apereo.portal.ICounterStore;
import org.apereo.portal.groups.RDBMEntityGroupStore;
import org.apereo.portal.io.ExactGroupName;
import org.apereo.portal.io.xml.crn.AbstractDom4jImporter;
import org.apereo.portal.io.xml.entitytype.EntityTypeIds;
import org.apereo.portal.utils.Tuple;
import org.dom4j.Element;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Creates or changes a local group, without its members. {@link GroupMembersImporter} adds them
 * when all groups exist.
 */
public class GroupImporter extends AbstractDom4jImporter {

    /** The groups whose IDs the portal knows. */
    private static final Map<String, String> FIXED_IDS =
            Map.of("Everyone", "0", "All categories", "1", "Portal Administrators", "2");

    private DataSource dataSource;
    private TransactionTemplate transaction;
    private ICounterStore counterStore;

    public void setDataSource(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transaction = new TransactionTemplate(transactionManager);
    }

    public void setCounterStore(ICounterStore counterStore) {
        this.counterStore = counterStore;
    }

    @Override
    protected void importDataElement(Tuple<String, Element> data) {
        final Element group = data.second;
        final String name = group.valueOf("name");
        final String creator = group.valueOf("creator");
        // An export could write the word null for a group without a description
        final String description =
                "null".equals(group.valueOf("description")) ? "" : group.valueOf("description");

        final JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        final int entityType = EntityTypeIds.find(jdbc, group.valueOf("entity-type"));
        // Before any change: this stops the import if the database takes the name for another
        // group's
        final String id = ExactGroupName.findId(dataSource, entityType, name);
        transaction.executeWithoutResult(
                status -> {
                    if (jdbc.update(
                                    "UPDATE up_group SET creator_id = ?, description = ?"
                                            + " WHERE group_id = ?",
                                    creator,
                                    description,
                                    id)
                            == 0) {
                        jdbc.update(
                                "INSERT INTO up_group(creator_id, description, entity_type_id,"
                                        + " group_name, group_id) VALUES(?, ?, ?, ?, ?)",
                                creator,
                                description,
                                entityType,
                                name,
                                newId(name));
                    }
                });
        // An earlier search may not have found the group
        RDBMEntityGroupStore.forgetSearches();
    }

    private String newId(String name) {
        final String fixed = FIXED_IDS.get(name);
        return fixed != null ? fixed : String.valueOf(counterStore.getNextId("UP_GROUP"));
    }
}
