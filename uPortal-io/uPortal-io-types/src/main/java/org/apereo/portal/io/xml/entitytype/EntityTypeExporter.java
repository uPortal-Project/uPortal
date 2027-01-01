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
package org.apereo.portal.io.xml.entitytype;

import javax.sql.DataSource;
import org.apereo.portal.io.xml.crn.AbstractDom4jExporter;
import org.dom4j.DocumentHelper;
import org.dom4j.Element;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.Assert;

/** Exports an entity type. */
public class EntityTypeExporter extends AbstractDom4jExporter {

    private DataSource dataSource;

    public void setDataSource(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void afterPropertiesSet() {
        super.afterPropertiesSet();
        Assert.state(this.dataSource != null, "The property 'dataSource' is required");
    }

    /**
     * @param name the class of the entities
     */
    @Override
    protected Element exportDataElement(String name) {
        return new JdbcTemplate(dataSource)
                .query(
                        "SELECT entity_type_name, descriptive_name FROM up_entity_type"
                                + " WHERE entity_type_name = ? ORDER BY entity_type_id DESC",
                        rows -> {
                            if (!rows.next()) {
                                logger.warn(
                                        "Entity type '{}' does not exist;  no entity type file will"
                                                + " be generated.",
                                        name);
                                return null;
                            }
                            final Element type =
                                    DocumentHelper.createDocument().addElement("entity-type");
                            type.addAttribute(
                                    "script",
                                    EntityTypePortalDataType.IMPORT_32_DATA_KEY.getScript());
                            type.addElement("name").setText(rows.getString(1));
                            type.addElement("desc-name").setText(String.valueOf(rows.getString(2)));
                            return type;
                        },
                        name);
    }
}
