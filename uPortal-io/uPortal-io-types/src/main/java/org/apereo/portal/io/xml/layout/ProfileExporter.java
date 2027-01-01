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
package org.apereo.portal.io.xml.layout;

import java.util.Map;
import javax.sql.DataSource;
import org.apereo.portal.io.xml.crn.AbstractDom4jExporter;
import org.apereo.portal.layout.dao.IStylesheetDescriptorDao;
import org.apereo.portal.layout.dao.IStylesheetUserPreferencesDao;
import org.apereo.portal.layout.om.IStylesheetDescriptor;
import org.apereo.portal.layout.om.IStylesheetUserPreferences;
import org.apereo.portal.utils.MapPopulator;
import org.dom4j.DocumentHelper;
import org.dom4j.Element;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.Assert;

/** Exports a profile of a user, with the parameters of its stylesheets. */
public class ProfileExporter extends AbstractDom4jExporter {

    private DataSource dataSource;
    private IStylesheetDescriptorDao stylesheetDescriptorDao;
    private IStylesheetUserPreferencesDao stylesheetUserPreferencesDao;

    public void setDataSource(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public void setStylesheetDescriptorDao(IStylesheetDescriptorDao stylesheetDescriptorDao) {
        this.stylesheetDescriptorDao = stylesheetDescriptorDao;
    }

    public void setStylesheetUserPreferencesDao(
            IStylesheetUserPreferencesDao stylesheetUserPreferencesDao) {
        this.stylesheetUserPreferencesDao = stylesheetUserPreferencesDao;
    }

    @Override
    public void afterPropertiesSet() {
        super.afterPropertiesSet();
        Assert.state(this.dataSource != null, "The property 'dataSource' is required");
        Assert.state(
                this.stylesheetDescriptorDao != null,
                "The property 'stylesheetDescriptorDao' is required");
        Assert.state(
                this.stylesheetUserPreferencesDao != null,
                "The property 'stylesheetUserPreferencesDao' is required");
    }

    /**
     * @param id a key of {@link ProfilesDataFunction}
     */
    @Override
    protected Element exportDataElement(String id) {
        final String[] parts = id.split("\\|");
        final String userName = parts[0];
        // The names of the tables are in lower case, as MySQL on Linux knows them
        return new JdbcTemplate(dataSource)
                .query(
                        "SELECT p.user_id, p.profile_id, p.profile_name, p.profile_fname,"
                                + " p.description, p.structure_ss_id, p.theme_ss_id"
                                + " FROM up_user_profile p JOIN up_user u ON p.user_id = u.user_id"
                                + " WHERE u.user_name = ? AND p.profile_fname = ?",
                        rows -> {
                            if (!rows.next()) {
                                return null;
                            }
                            final int userId = rows.getInt("user_id");
                            final int profileId = rows.getInt("profile_id");
                            final String description = rows.getString("description");

                            final Element profile =
                                    DocumentHelper.createDocument().addElement("profile");
                            profile.addAttribute(
                                    "script", ProfilePortalDataType.IMPORT_32_DATA_KEY.getScript());
                            profile.addAttribute("username", userName);
                            profile.addElement("name")
                                    .setText(String.valueOf(rows.getString("profile_name")));
                            profile.addElement("fname").setText(rows.getString("profile_fname"));
                            profile.addElement("description")
                                    .setText(description == null ? "" : description);
                            addStylesheet(
                                    profile.addElement("structure"),
                                    rows.getLong("structure_ss_id"),
                                    userId,
                                    profileId);
                            addStylesheet(
                                    profile.addElement("theme"),
                                    rows.getLong("theme_ss_id"),
                                    userId,
                                    profileId);
                            return profile;
                        },
                        userName,
                        parts[1]);
    }

    private void addStylesheet(Element element, long stylesheetId, int userId, int profileId) {
        final IStylesheetDescriptor stylesheet =
                stylesheetDescriptorDao.getStylesheetDescriptor(stylesheetId);
        element.addAttribute("name", stylesheet.getName());
        final IStylesheetUserPreferences preferences =
                stylesheetUserPreferencesDao.getStylesheetUserPreferences(
                        stylesheet, userId, profileId);
        if (preferences == null) {
            return;
        }
        final Map<String, String> parameters =
                preferences
                        .populateStylesheetParameters(new MapPopulator<String, String>())
                        .getMap();
        parameters.forEach(
                (name, value) -> {
                    final Element parameter = element.addElement("parameter");
                    parameter.addElement("name").setText(name);
                    parameter.addElement("value").setText(String.valueOf(value));
                });
    }
}
