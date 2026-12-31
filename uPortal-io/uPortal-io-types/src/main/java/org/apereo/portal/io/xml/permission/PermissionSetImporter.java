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
package org.apereo.portal.io.xml.permission;

import javax.sql.DataSource;
import org.apereo.portal.io.GroupKeyOrLiteralPhrase;
import org.apereo.portal.io.xml.crn.AbstractDom4jImporter;
import org.apereo.portal.io.xml.entitytype.EntityTypeIds;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.utils.Tuple;
import org.dom4j.Element;
import org.dom4j.Node;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Imports the permissions of one principal for one activity of an owner. */
public class PermissionSetImporter extends AbstractDom4jImporter {

    private JdbcTemplate jdbc;
    private TransactionTemplate transaction;
    private IAuthorizationService authorizationService;

    public void setDataSource(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transaction = new TransactionTemplate(transactionManager);
    }

    public void setAuthorizationService(IAuthorizationService authorizationService) {
        this.authorizationService = authorizationService;
    }

    @Override
    protected void importDataElement(Tuple<String, Element> data) {
        final Element set = data.second;
        final String owner = set.valueOf("owner");
        final String activity = set.valueOf("activity");
        try {
            final String principal =
                    GroupKeyOrLiteralPhrase.keyOf((Element) set.selectSingleNode("principal/*"));
            final int principalType = EntityTypeIds.find(jdbc, set.valueOf("principal-type"));
            transaction.executeWithoutResult(
                    status -> {
                        for (final Node target : set.selectNodes("target")) {
                            store(
                                    target.valueOf("@permission-type"),
                                    owner,
                                    principalType,
                                    principal,
                                    activity,
                                    GroupKeyOrLiteralPhrase.keyOf(
                                            (Element) target.selectSingleNode("*")));
                        }
                    });
        } finally {
            authorizationService.forgetPermissionDecisions();
        }
    }

    private void store(
            String type,
            String owner,
            int principalType,
            String principal,
            String activity,
            String target) {
        // A principal has one MAX_INACTIVE, whose target is the time. The others have a permission
        // for each target
        final int updated =
                activity.equals("MAX_INACTIVE")
                        ? jdbc.update(
                                "UPDATE up_permission SET permission_type = ?, target = ?"
                                        + " WHERE owner = ? AND principal_type = ?"
                                        + " AND principal_key = ? AND activity = ?",
                                type,
                                target,
                                owner,
                                principalType,
                                principal,
                                activity)
                        : jdbc.update(
                                "UPDATE up_permission SET permission_type = ?"
                                        + " WHERE owner = ? AND principal_type = ?"
                                        + " AND principal_key = ? AND activity = ? AND target = ?",
                                type,
                                owner,
                                principalType,
                                principal,
                                activity,
                                target);
        if (updated == 0) {
            jdbc.update(
                    "INSERT INTO up_permission(permission_type, owner, principal_type,"
                            + " principal_key, activity, target) VALUES(?, ?, ?, ?, ?, ?)",
                    type,
                    owner,
                    principalType,
                    principal,
                    activity,
                    target);
        }
    }
}
