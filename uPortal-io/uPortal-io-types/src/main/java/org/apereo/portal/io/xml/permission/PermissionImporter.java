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
import org.apereo.portal.io.GroupOrLiteral;
import org.apereo.portal.io.xml.crn.AbstractDom4jImporter;
import org.apereo.portal.io.xml.entitytype.EntityTypeIds;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.utils.Tuple;
import org.dom4j.Element;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Imports a file with one permission, as uPortal 2.6 wrote them. */
public class PermissionImporter extends AbstractDom4jImporter {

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
        final Element permission = data.second;
        try {
            final int principalType =
                    EntityTypeIds.find(jdbc, permission.valueOf("principal-type"));
            final String principal =
                    GroupOrLiteral.keyOf((Element) permission.selectSingleNode("principal/*"));
            final String target =
                    GroupOrLiteral.keyOf((Element) permission.selectSingleNode("target/*"));
            transaction.executeWithoutResult(
                    status ->
                            store(
                                    jdbc,
                                    permission.valueOf("permission-type"),
                                    permission.valueOf("owner"),
                                    principalType,
                                    principal,
                                    permission.valueOf("activity"),
                                    target));
        } finally {
            authorizationService.forgetPermissionDecisions();
        }
    }

    /** Changes the permission for the target, or adds it. */
    static void store(
            JdbcOperations jdbc,
            String type,
            String owner,
            int principalType,
            String principal,
            String activity,
            String target) {
        final int updated =
                jdbc.update(
                        "UPDATE up_permission SET permission_type = ? WHERE owner = ?"
                                + " AND principal_type = ? AND principal_key = ? AND activity = ?"
                                + " AND target = ?",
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
