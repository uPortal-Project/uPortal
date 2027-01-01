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
package org.apereo.portal.dbmigrate;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A copy into 6.0 turns the definitions of portlets that web components replaced into Web Component
 * definitions, and verifies them. The tables are 5.17's, and the definitions are the ones
 * uPortal-start published with 5.17, some of them customized.
 */
public class HsqldbPortletConversionTest {

    private static final AtomicInteger RUN = new AtomicInteger();

    private static final String[] SCHEMA = {
        "CREATE TABLE UP_PORTLET_TYPE (TYPE_ID INTEGER PRIMARY KEY, TYPE_DEF_URI VARCHAR(255) NOT"
                + " NULL, TYPE_DESCR VARCHAR(2000), ENTITY_VERSION BIGINT, TYPE_NAME VARCHAR(70))",
        "CREATE TABLE UP_PORTLET_PREFS (PORTLET_PREFS_ID BIGINT PRIMARY KEY, ENTITY_VERSION BIGINT)",
        "CREATE TABLE UP_PORTLET_PREF (PORTLET_PREF_ID BIGINT PRIMARY KEY, ENTITY_VERSION BIGINT,"
                + " PREF_NAME VARCHAR(100000), NULL_VALUES BOOLEAN NOT NULL, READ_ONLY BOOLEAN NOT"
                + " NULL, PORTLET_PREFS_ID BIGINT REFERENCES UP_PORTLET_PREFS, PREF_ORDER INTEGER)",
        "CREATE TABLE UP_PORTLET_PREF_VALUES (PORTLET_PREF_ID BIGINT NOT NULL REFERENCES"
                + " UP_PORTLET_PREF, PREF_VALUE VARCHAR(100000), VALUE_ORDER INTEGER NOT NULL,"
                + " PRIMARY KEY (PORTLET_PREF_ID, VALUE_ORDER))",
        "CREATE TABLE UP_PORTLET_DEF (PORTLET_DEF_ID BIGINT PRIMARY KEY, ENTITY_VERSION BIGINT,"
                + " PORTLET_FNAME VARCHAR(255) NOT NULL UNIQUE, PORTLET_NAME VARCHAR(128) NOT NULL,"
                + " PORTLET_FRAMEWORK BOOLEAN NOT NULL, PORTLET_APPLICATION_NAME VARCHAR(255) NOT"
                + " NULL, PORTLET_WEBAPP_NAME VARCHAR(255), PORTLET_TIMEOUT INTEGER NOT NULL,"
                + " PORTLET_TITLE VARCHAR(128) NOT NULL, PORTLET_PREFS_ID BIGINT NOT NULL"
                + " REFERENCES UP_PORTLET_PREFS, PORTLET_TYPE_ID INTEGER NOT NULL REFERENCES"
                + " UP_PORTLET_TYPE)",
        "CREATE TABLE UP_PORTLET_DEF_PARAM (PARAM_ID BIGINT PRIMARY KEY, PARAM_DESC VARCHAR(255),"
                + " PARAM_NAME VARCHAR(255) NOT NULL, PARAM_VAL VARCHAR(2000), PORTLET_DEF_ID"
                + " BIGINT NOT NULL REFERENCES UP_PORTLET_DEF)",
        "CREATE SEQUENCE UP_PORTLET_TYPE_SEQ START WITH 1 INCREMENT BY 1",
        "CREATE SEQUENCE UP_PORTLET_PREFS_SEQ START WITH 1 INCREMENT BY 10",
        "CREATE SEQUENCE UP_PORTLET_PREF_SEQ START WITH 1 INCREMENT BY 10",
        "CREATE SEQUENCE UP_PORTLET_DEF_SEQ START WITH 1 INCREMENT BY 5",
        "CREATE SEQUENCE UP_PORTLET_DEF_PARAM_SEQ START WITH 1 INCREMENT BY 5",
    };

    private String sourceUrl;
    private String targetUrl;
    private Connection source;
    private Connection target;
    private String output;

    @BeforeEach
    public void setUp() throws Exception {
        int n = RUN.incrementAndGet();
        sourceUrl = "jdbc:hsqldb:mem:dbmig_wc_src_" + n;
        targetUrl = "jdbc:hsqldb:mem:dbmig_wc_tgt_" + n;
        source = DriverManager.getConnection(sourceUrl, "SA", "");
        target = DriverManager.getConnection(targetUrl, "SA", "");
        for (Connection c : Arrays.asList(source, target)) {
            try (Statement st = c.createStatement()) {
                for (String sql : SCHEMA) {
                    st.execute(sql);
                }
            }
        }
        insert("UP_PORTLET_TYPE VALUES (7, '/Portlet.cpd.xml', 'A portlet', 0, 'Portlet')");
        definition(1, "favorites", "Favorites", true);
        parameter(1, 1, "editable", "true");
        parameter(2, 1, "iconUrl", "/icon.png");
        definition(6, "search-launcher", "Search", true);
        preference(1, 6, "searchLaunchFname", "search");
        preference(2, 6, "autoSuggestResultsProcessor", "portletListProcessor");
        definition(11, "my-session-timeout", "SessionTimeout", true);
        parameter(6, 11, "hasHelp", "true");
        preference(3, 11, "logoutURLFragment", "https://sso.example.edu/logout");
        // Another web application's portlet, and a framework portlet that stays
        definition(16, "other-favorites", "Favorites", false);
        parameter(7, 16, "editable", "true");
        definition(21, "marketplace", "PortletMarketplace", true);
    }

    @AfterEach
    public void tearDown() throws Exception {
        for (Connection c : Arrays.asList(source, target)) {
            try (Statement st = c.createStatement()) {
                st.execute("SHUTDOWN");
            }
            c.close();
        }
    }

    private void insert(String values) throws SQLException {
        try (Statement st = source.createStatement()) {
            st.execute("INSERT INTO " + values);
        }
    }

    private void definition(int id, String fname, String portlet, boolean framework)
            throws SQLException {
        insert("UP_PORTLET_PREFS VALUES (" + id + ", 0)");
        insert(
                String.format(
                        "UP_PORTLET_DEF VALUES (%d, 3, '%s', '%s', %s, '%s', %s, 5000, 'My %s',"
                                + " %d, 7)",
                        id,
                        fname,
                        fname,
                        framework,
                        portlet,
                        framework ? "NULL" : "'/other'",
                        fname,
                        id));
    }

    private void parameter(int id, int definition, String name, String value) throws SQLException {
        insert(
                String.format(
                        "UP_PORTLET_DEF_PARAM VALUES (%d, NULL, '%s', '%s', %d)",
                        id, name, value, definition));
    }

    private void preference(int id, int definition, String name, String value) throws SQLException {
        insert(
                String.format(
                        "UP_PORTLET_PREF VALUES (%d, 0, '%s', FALSE, FALSE, %d, 0)",
                        id, name, definition));
        // uPortal writes "_" in front of every value that isn't null
        insert(String.format("UP_PORTLET_PREF_VALUES VALUES (%d, '_%s', 0)", id, value));
    }

    private int run(String... extra) {
        List<String> args =
                new ArrayList<>(
                        Arrays.asList(
                                "--source-url",
                                sourceUrl,
                                "--source-user",
                                "SA",
                                "--source-password",
                                "",
                                "--target-url",
                                targetUrl,
                                "--target-user",
                                "SA",
                                "--target-password",
                                ""));
        args.addAll(Arrays.asList(extra));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PrintStream print = new PrintStream(out, true, StandardCharsets.UTF_8);
        int status = DbMigrateCli.run(args.toArray(new String[0]), print, print);
        output = out.toString(StandardCharsets.UTF_8);
        System.out.println(output);
        return status;
    }

    private List<String> target(String sql) throws SQLException {
        List<String> rows = new ArrayList<>();
        try (Statement st = target.createStatement();
                ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                StringBuilder row = new StringBuilder();
                for (int i = 1; i <= rs.getMetaData().getColumnCount(); i++) {
                    row.append(i == 1 ? "" : "|").append(rs.getString(i));
                }
                rows.add(row.toString());
            }
        }
        return rows;
    }

    private List<String> definitions() throws SQLException {
        return target(
                "SELECT PORTLET_DEF_ID, PORTLET_FNAME, PORTLET_TITLE, PORTLET_APPLICATION_NAME,"
                        + " TYPE_NAME, PORTLET_PREFS_ID FROM UP_PORTLET_DEF JOIN UP_PORTLET_TYPE ON"
                        + " PORTLET_TYPE_ID = TYPE_ID ORDER BY PORTLET_DEF_ID");
    }

    @Test
    public void convertsTheDefinitionsAndVerifiesThem() throws Exception {
        assertEquals(0, run());

        assertEquals(
                Arrays.asList(
                        "1|favorites|My favorites|WebComponent|Web Component|1",
                        "6|search-launcher|My search-launcher|WebComponent|Web Component|6",
                        "11|my-session-timeout|My my-session-timeout|WebComponent|Web Component|11",
                        "16|other-favorites|My other-favorites|Favorites|Portlet|16",
                        "21|marketplace|My marketplace|PortletMarketplace|Portlet|21"),
                definitions());
        assertEquals(
                Arrays.asList(
                        "1|iconUrl|/icon.png",
                        "1|webComponent.moduleUrl|up-favorites",
                        "1|webComponent.preferenceAttributes"
                                + "|max-height-pixels=FavoritesController.maxHeightPixels",
                        "1|webComponent.tagName|up-favorites",
                        "6|webComponent.moduleUrl|up-search",
                        "6|webComponent.preferenceAttributes|search-fname=searchLaunchFname",
                        "6|webComponent.tagName|up-search-launcher",
                        "11|webComponent.moduleUrl|up-session-timeout",
                        "11|webComponent.preferenceAttributes|enabled=enabled\n"
                                + "dialog-display-seconds=dialogDisplaySeconds\n"
                                + "logout-url=logoutURLFragment",
                        "11|webComponent.tagName|up-session-timeout",
                        "16|editable|true"),
                target(
                        "SELECT PORTLET_DEF_ID, PARAM_NAME, PARAM_VAL FROM UP_PORTLET_DEF_PARAM"
                                + " ORDER BY PORTLET_DEF_ID, PARAM_NAME"));
        assertEquals(
                Arrays.asList(
                        "1|_search",
                        "2|_portletListProcessor",
                        "3|_https://sso.example.edu/logout"),
                target(
                        "SELECT PORTLET_PREF_ID, PREF_VALUE FROM UP_PORTLET_PREF_VALUES ORDER BY"
                                + " PORTLET_PREF_ID"));

        // The generators come after the added rows: type 8, parameters 8 to 16
        assertEquals(Arrays.asList("8"), target("SELECT MAX(TYPE_ID) FROM UP_PORTLET_TYPE"));
        assertEquals(Arrays.asList("9"), target("VALUES NEXT VALUE FOR UP_PORTLET_TYPE_SEQ"));
        assertEquals(Arrays.asList("16"), target("SELECT MAX(PARAM_ID) FROM UP_PORTLET_DEF_PARAM"));
        assertEquals(Arrays.asList("21"), target("VALUES NEXT VALUE FOR UP_PORTLET_DEF_PARAM_SEQ"));
    }

    @Test
    public void reportsWhatTheComponentCannotHonorBeforeAnythingIsWritten() throws Exception {
        assertEquals(0, run("--dry-run"));
        assertTrue(
                output.contains(
                        "WARNING: portlet my-session-timeout was converted to the web component"
                                + " up-session-timeout, which can't honor this setting: preference"
                                + " logoutURLFragment=https://sso.example.edu/logout"),
                output);
        assertTrue(output.contains("parameter hasHelp=true"), output);
        assertFalse(output.contains("WARNING: portlet favorites"), output);
        assertFalse(output.contains("WARNING: portlet search-launcher"), output);
        assertEquals(new ArrayList<String>(), definitions());
    }

    @Test
    public void usesTheTypeTheSourceHas() throws Exception {
        insert("UP_PORTLET_TYPE VALUES (3, '/wc.cpd.xml', 'Mine', 0, 'Web Component')");
        assertEquals(0, run());
        assertEquals(
                Arrays.asList("3|Mine", "7|A portlet"),
                target("SELECT TYPE_ID, TYPE_DESCR FROM UP_PORTLET_TYPE ORDER BY TYPE_ID"));
        assertEquals(
                Arrays.asList("3"),
                target("SELECT PORTLET_TYPE_ID FROM UP_PORTLET_DEF WHERE PORTLET_DEF_ID = 1"));
    }

    @Test
    public void verifiesAConvertedCopyLater() throws Exception {
        assertEquals(0, run());
        assertEquals(0, run("--verify-only"));
        try (Statement st = target.createStatement()) {
            st.execute(
                    "UPDATE UP_PORTLET_DEF_PARAM SET PARAM_VAL = 'x' WHERE PARAM_NAME ="
                            + " 'webComponent.tagName' AND PORTLET_DEF_ID = 1");
        }
        assertEquals(1, run("--verify-only"));
        assertTrue(output.contains("MISMATCH UP_PORTLET_DEF_PARAM"), output);
    }

    @Test
    public void keepsTheDefinitionsInACopyBetween517Databases() throws Exception {
        assertEquals(0, run("--target-profile", "5.17"));
        assertTrue(definitions().contains("1|favorites|My favorites|Favorites|Portlet|1"));
    }

    @Test
    public void refusesACopyWithoutTheTablesItMustChange() throws Exception {
        assertEquals(2, run("--exclude", "UP_PORTLET_DEF_PARAM"));
        assertTrue(output.contains("copy these tables too"), output);
        assertEquals(new ArrayList<String>(), definitions());
    }
}
