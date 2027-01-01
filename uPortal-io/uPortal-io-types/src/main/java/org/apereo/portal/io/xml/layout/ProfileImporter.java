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

import java.util.List;
import javax.sql.DataSource;
import org.apache.commons.lang3.StringUtils;
import org.apereo.portal.ICounterStore;
import org.apereo.portal.io.xml.crn.AbstractDom4jImporter;
import org.apereo.portal.io.xml.profile.ProfileImportHelper;
import org.apereo.portal.layout.dao.IStylesheetDescriptorDao;
import org.apereo.portal.layout.dao.IStylesheetUserPreferencesDao;
import org.apereo.portal.layout.om.IStylesheetDescriptor;
import org.apereo.portal.utils.Tuple;
import org.dom4j.Element;
import org.dom4j.Node;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Creates or changes a profile of a user, with the parameters of its stylesheets. */
public class ProfileImporter extends AbstractDom4jImporter {

    private JdbcTemplate jdbc;
    private TransactionTemplate transaction;
    private ICounterStore counterStore;
    private IStylesheetDescriptorDao stylesheetDescriptorDao;
    private IStylesheetUserPreferencesDao stylesheetUserPreferencesDao;
    private String forceDefaultStructure;
    private String defaultStructureName;
    private String forceDefaultTheme;
    private String defaultThemeName;

    public void setDataSource(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transaction = new TransactionTemplate(transactionManager);
    }

    public void setCounterStore(ICounterStore counterStore) {
        this.counterStore = counterStore;
    }

    public void setStylesheetDescriptorDao(IStylesheetDescriptorDao stylesheetDescriptorDao) {
        this.stylesheetDescriptorDao = stylesheetDescriptorDao;
    }

    public void setStylesheetUserPreferencesDao(
            IStylesheetUserPreferencesDao stylesheetUserPreferencesDao) {
        this.stylesheetUserPreferencesDao = stylesheetUserPreferencesDao;
    }

    /** With "true", each profile gets {@link #setDefaultStructureName}, whatever its file has. */
    public void setForceDefaultStructure(String forceDefaultStructure) {
        this.forceDefaultStructure = forceDefaultStructure;
    }

    public void setDefaultStructureName(String defaultStructureName) {
        this.defaultStructureName = defaultStructureName;
    }

    /** With "true", each profile gets {@link #setDefaultThemeName}, whatever its file has. */
    public void setForceDefaultTheme(String forceDefaultTheme) {
        this.forceDefaultTheme = forceDefaultTheme;
    }

    public void setDefaultThemeName(String defaultThemeName) {
        this.defaultThemeName = defaultThemeName;
    }

    @Override
    protected void importDataElement(Tuple<String, Element> data) {
        transaction.executeWithoutResult(status -> store(data.second));
    }

    private void store(Element profile) {
        final String userName = profile.valueOf("@username");
        final List<Integer> users =
                jdbc.queryForList(
                        "SELECT user_id FROM up_user WHERE user_name = ?", Integer.class, userName);
        if (users.isEmpty()) {
            throw new IllegalArgumentException(
                    "Can't import a profile of the user '" + userName + "', who doesn't exist");
        }
        final int userId = users.get(0);
        final long structure =
                stylesheetId(
                        profile.valueOf("structure/@name"),
                        forceDefaultStructure,
                        defaultStructureName);
        final long theme =
                stylesheetId(profile.valueOf("theme/@name"), forceDefaultTheme, defaultThemeName);
        final String fname = profile.valueOf("fname");
        // An export could write the word null for a profile without a description
        final String description =
                "null".equals(profile.valueOf("description")) ? "" : profile.valueOf("description");

        if (jdbc.update(
                        "UPDATE up_user_profile SET description = ?, structure_ss_id = ?,"
                                + " theme_ss_id = ? WHERE user_id = ? AND profile_fname = ?",
                        description,
                        structure,
                        theme,
                        userId,
                        fname)
                == 0) {
            jdbc.update(
                    "INSERT INTO up_user_profile(user_id, profile_id, profile_fname,"
                            + " profile_name, description, layout_id, structure_ss_id, theme_ss_id)"
                            + " VALUES(?, ?, ?, ?, ?, ?, ?, ?)",
                    userId,
                    // Profiles have always had their IDs from this counter
                    counterStore.getNextId("UP_SS_THEME"),
                    fname,
                    profile.valueOf("name"),
                    description,
                    1,
                    structure,
                    theme);
        }

        final int profileId =
                jdbc.queryForList(
                                "SELECT profile_id FROM up_user_profile"
                                        + " WHERE user_id = ? AND profile_fname = ?",
                                Integer.class,
                                userId,
                                fname)
                        .get(0);
        final ProfileImportHelper preferences =
                new ProfileImportHelper(
                        stylesheetDescriptorDao,
                        stylesheetUserPreferencesDao,
                        structure,
                        theme,
                        userId,
                        profileId);
        for (final Node parameter : profile.selectNodes("structure/parameter")) {
            preferences.addStructureParameter(
                    parameter.valueOf("name"), parameter.valueOf("value"));
        }
        for (final Node parameter : profile.selectNodes("theme/parameter")) {
            preferences.addThemeParameter(parameter.valueOf("name"), parameter.valueOf("value"));
        }
        preferences.save();
    }

    private long stylesheetId(String name, String forceDefault, String defaultName) {
        final String wanted =
                "true".equals(forceDefault) || StringUtils.isEmpty(name) ? defaultName : name;
        final IStylesheetDescriptor stylesheet =
                stylesheetDescriptorDao.getStylesheetDescriptorByName(wanted);
        if (stylesheet == null) {
            throw new IllegalArgumentException("There is no stylesheet '" + wanted + "'");
        }
        return stylesheet.getId();
    }
}
