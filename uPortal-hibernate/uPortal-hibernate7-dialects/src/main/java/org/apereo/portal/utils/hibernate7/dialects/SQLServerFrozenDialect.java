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
package org.apereo.portal.utils.hibernate7.dialects;

import java.sql.Types;
import org.hibernate.boot.model.TypeContributions;
import org.hibernate.community.dialect.SQLServerLegacyDialect;
import org.hibernate.dialect.DatabaseVersion;
import org.hibernate.dialect.unique.UniqueDelegate;
import org.hibernate.mapping.Table;
import org.hibernate.service.ServiceRegistry;
import org.hibernate.tool.schema.spi.Exporter;
import org.hibernate.type.descriptor.sql.internal.CapacityDependentDdlType;

/** SQL Server with the column types and keys of uPortal 5.17, and ids in sequences. */
public class SQLServerFrozenDialect extends SQLServerLegacyDialect {

    private final UniqueDelegate uniqueKeys = new SQLServerUniqueKeys(this);

    private final Exporter<Table> tables = new SQLServerTables(this);

    public SQLServerFrozenDialect() {
        super(DatabaseVersion.make(17)); // SQL Server 2025
    }

    @Override
    protected void registerColumnTypes(
            TypeContributions contributions, ServiceRegistry serviceRegistry) {
        super.registerColumnTypes(contributions, serviceRegistry);
        FrozenSchema.registerDouble(contributions, this, "double precision");
        FrozenSchema.register(
                contributions,
                CapacityDependentDdlType.builder(
                                Types.VARCHAR, "nvarchar(max)", "nvarchar(max)", this)
                        .withTypeCapacity(getMaxNVarcharLength(), "nvarchar($l)")
                        .build());
        FrozenSchema.register(contributions, this, Types.CLOB, "nvarchar(max)");
        FrozenSchema.register(contributions, this, Types.TIME, "time(6)");
        FrozenSchema.register(contributions, this, Types.TIMESTAMP, "datetime2(6)");
    }

    @Override
    public void contributeTypes(TypeContributions contributions, ServiceRegistry serviceRegistry) {
        super.contributeTypes(contributions, serviceRegistry);
        contributions
                .getTypeConfiguration()
                .getJdbcTypeRegistry()
                .addDescriptor(Types.TIME, SQLServerTimeJdbcType.INSTANCE);
    }

    @Override
    public boolean supportsColumnCheck() {
        return false;
    }

    @Override
    public boolean supportsTableCheck() {
        return false;
    }

    @Override
    public Exporter<Table> getTableExporter() {
        return tables;
    }

    @Override
    public UniqueDelegate getUniqueDelegate() {
        return uniqueKeys;
    }
}
