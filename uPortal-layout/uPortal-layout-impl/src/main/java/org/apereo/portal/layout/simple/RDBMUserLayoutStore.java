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
package org.apereo.portal.layout.simple;

import com.google.common.cache.Cache;
import jakarta.annotation.Resource;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.Collection;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import javax.sql.DataSource;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.IUserProfile;
import org.apereo.portal.PortalException;
import org.apereo.portal.UserProfile;
import org.apereo.portal.i18n.ILocaleStore;
import org.apereo.portal.i18n.LocaleManager;
import org.apereo.portal.i18n.LocaleManagerFactory;
import org.apereo.portal.jdbc.DatabaseMetaDataImpl;
import org.apereo.portal.jdbc.IDatabaseMetadata;
import org.apereo.portal.jdbc.IJoinQueryString;
import org.apereo.portal.jpa.BasePortalJpaDao;
import org.apereo.portal.layout.IUserLayoutStore;
import org.apereo.portal.layout.LayoutStructure;
import org.apereo.portal.layout.dao.IStylesheetDescriptorDao;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.ISecurityContext;
import org.apereo.portal.security.provider.PersonImpl;
import org.apereo.portal.spring.locator.CounterStoreLocator;
import org.apereo.portal.utils.DocumentFactory;
import org.apereo.portal.utils.Tuple;
import org.apereo.portal.utils.threading.SingletonDoubleCheckedCreator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * SQL implementation for the 2.x relational database model.
 *
 * <p>Prior to uPortal 2.5, this class existed in the org.jasig.portal package. It was moved to its
 * present package to express that it is part of the Simple Layout Manager implementation.
 */
public abstract class RDBMUserLayoutStore implements IUserLayoutStore, InitializingBean {

    private static final String PROFILE_TABLE_NAME = "UP_USER_PROFILE";

    /** The id of a profile that {@link #readUserProfileByFname} copied and didn't store */
    private static final int NOT_STORED = -1;

    private static final String UNSUPPORTED_MULTIPLE_LAYOUTS_FOUND =
            "User ID {}'s profiles contain more than one non-zero layout id.  This is currently not supported.";

    protected static final String CHANNEL_PREFIX = "n";
    protected static final String FOLDER_PREFIX = "s";

    protected TransactionOperations transactionOperations;
    private TransactionOperations nextStructTransactionOperations;
    protected JdbcOperations jdbcOperations;

    private ILocaleStore localeStore;
    protected LocaleManagerFactory localeManagerFactory;
    private IDatabaseMetadata databaseMetadata;
    protected IPortletDefinitionRegistry portletDefinitionRegistry;
    protected IStylesheetDescriptorDao stylesheetDescriptorDao;

    protected final Logger logger = LoggerFactory.getLogger(getClass());

    @Autowired
    public void setLocaleStore(ILocaleStore localeStore) {
        this.localeStore = localeStore;
    }

    @Autowired
    public void setLocaleManagerFactory(LocaleManagerFactory localeManagerFactory) {
        this.localeManagerFactory = localeManagerFactory;
    }

    @Autowired
    public void setStylesheetDescriptorDao(IStylesheetDescriptorDao stylesheetDescriptorDao) {
        this.stylesheetDescriptorDao = stylesheetDescriptorDao;
    }

    @Autowired
    public void setPlatformTransactionManager(
            @Qualifier(BasePortalJpaDao.PERSISTENCE_UNIT_NAME)
                    PlatformTransactionManager platformTransactionManager) {
        final TransactionTemplate layoutTransactionTemplate =
                new TransactionTemplate(platformTransactionManager);
        /*
         * A layout save deletes the user's rows and writes them again, and two requests of the
         * same user may save at once: the later save must replace the rows the earlier one
         * committed, as READ COMMITTED does everywhere. Under REPEATABLE READ, MariaDB 11.6+ by
         * default refuses that with "Record has changed since last read" (error 1020) instead.
         */
        layoutTransactionTemplate.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transactionOperations = layoutTransactionTemplate;

        final DefaultTransactionDefinition nextStructTransactionDefinition =
                new DefaultTransactionDefinition();
        nextStructTransactionDefinition.setPropagationBehavior(
                DefaultTransactionDefinition.PROPAGATION_REQUIRES_NEW);
        nextStructTransactionOperations =
                new TransactionTemplate(
                        platformTransactionManager, nextStructTransactionDefinition);
    }

    @Resource(name = BasePortalJpaDao.PERSISTENCE_UNIT_NAME)
    public void setDataSource(DataSource dataSource) {
        jdbcOperations = new JdbcTemplate(dataSource);
    }

    @Autowired
    public void setDatabaseMetadata(IDatabaseMetadata databaseMetadata) {
        this.databaseMetadata = databaseMetadata;
    }

    @Autowired
    public void setPortletDefinitionRegistry(IPortletDefinitionRegistry portletDefinitionRegistry) {
        this.portletDefinitionRegistry = portletDefinitionRegistry;
    }

    /**
     * The part of the layout query after the UP_LAYOUT_STRUCT columns: the parameter columns and
     * the join when the database supports outer joins, then the user, the layout and the order.
     */
    static String layoutRowsQueryTail(IDatabaseMetadata databaseMetadata, int userId, int layoutId)
            throws SQLException {
        final String where = " ULS.USER_ID=" + userId + " AND ULS.LAYOUT_ID=" + layoutId;
        if (databaseMetadata.supportsOuterJoins()) {
            return ",USP.STRUCT_PARM_NM,USP.STRUCT_PARM_VAL FROM "
                    + databaseMetadata.getJoinQuery().getQuery("layout")
                    + where
                    + " ORDER BY ULS.STRUCT_ID, USP.STRUCT_PARM_NM";
        }
        // Without the join there is no USP: STRUCT_ID alone is unique here (MOD-I191)
        return " FROM UP_LAYOUT_STRUCT ULS WHERE " + where + " ORDER BY ULS.STRUCT_ID";
    }

    @Override
    public void afterPropertiesSet() {
        if (databaseMetadata.supportsOuterJoins()) {
            final IJoinQueryString joinQuery = databaseMetadata.getJoinQuery();

            if (joinQuery instanceof DatabaseMetaDataImpl.JdbcDb) {
                joinQuery.addQuery(
                        "layout",
                        "{oj UP_LAYOUT_STRUCT ULS LEFT OUTER JOIN UP_LAYOUT_PARAM USP ON ULS.USER_ID = USP.USER_ID AND ULS.STRUCT_ID = USP.STRUCT_ID} WHERE");
                joinQuery.addQuery(
                        "ss_struct",
                        "{oj UP_SS_STRUCT USS LEFT OUTER JOIN UP_SS_STRUCT_PAR USP ON USS.SS_ID=USP.SS_ID} WHERE");
                joinQuery.addQuery(
                        "ss_theme",
                        "{oj UP_SS_THEME UTS LEFT OUTER JOIN UP_SS_THEME_PARM UTP ON UTS.SS_ID=UTP.SS_ID} WHERE");
            } else if (joinQuery instanceof DatabaseMetaDataImpl.PostgreSQLDb) {
                joinQuery.addQuery(
                        "layout",
                        "UP_LAYOUT_STRUCT ULS LEFT OUTER JOIN UP_LAYOUT_PARAM USP ON ULS.USER_ID = USP.USER_ID AND ULS.STRUCT_ID = USP.STRUCT_ID WHERE");
                joinQuery.addQuery(
                        "ss_struct",
                        "UP_SS_STRUCT USS LEFT OUTER JOIN UP_SS_STRUCT_PAR USP ON USS.SS_ID=USP.SS_ID WHERE");
                joinQuery.addQuery(
                        "ss_theme",
                        "UP_SS_THEME UTS LEFT OUTER JOIN UP_SS_THEME_PARM UTP ON UTS.SS_ID=UTP.SS_ID WHERE");
            } else if (joinQuery instanceof DatabaseMetaDataImpl.OracleDb) {
                joinQuery.addQuery(
                        "layout",
                        "UP_LAYOUT_STRUCT ULS, UP_LAYOUT_PARAM USP WHERE ULS.STRUCT_ID = USP.STRUCT_ID(+) AND ULS.USER_ID = USP.USER_ID(+) AND");
                joinQuery.addQuery(
                        "ss_struct",
                        "UP_SS_STRUCT USS, UP_SS_STRUCT_PAR USP WHERE USS.SS_ID=USP.SS_ID(+) AND");
                joinQuery.addQuery(
                        "ss_theme",
                        "UP_SS_THEME UTS, UP_SS_THEME_PARM UTP WHERE UTS.SS_ID=UTP.SS_ID(+) AND");
            } else {
                throw new RuntimeException("Unknown database driver");
            }
        }
    }

    private final SingletonDoubleCheckedCreator<IPerson> systemPersonCreator =
            new SingletonDoubleCheckedCreator<IPerson>() {
                @Override
                protected IPerson createSingleton(Object... args) {
                    // be sure we only do this once...
                    // Load the "system" user id from the database
                    // USER_ID is the primary key: a row has one, and no row throws (MOD-I225)
                    final int systemUserId =
                            Objects.requireNonNull(
                                    jdbcOperations.queryForObject(
                                            "SELECT USER_ID FROM UP_USER WHERE USER_NAME = 'system'",
                                            Integer.class),
                                    "No USER_ID for the 'system' user in UP_USER");
                    logger.info("Found user id {} for the 'system' user.", systemUserId);
                    return new SystemUser(systemUserId);
                }
            };

    private IPerson getSystemUser() {
        return systemPersonCreator.get();
    }

    /** Add a user profile */
    @Override
    public UserProfile addUserProfile(final IPerson person, final IUserProfile profile) {
        final int userId = person.getID();
        final int layoutId = getLayoutId(person, profile);
        // generate an id for this profile

        return jdbcOperations.execute(
                (ConnectionCallback<UserProfile>)
                        con -> {
                            String sQuery;
                            PreparedStatement pstmt =
                                    con.prepareStatement(
                                            "INSERT INTO UP_USER_PROFILE "
                                                    + "(USER_ID, PROFILE_ID, PROFILE_FNAME, PROFILE_NAME, STRUCTURE_SS_ID, THEME_SS_ID,"
                                                    + "DESCRIPTION, LAYOUT_ID) VALUES (?,?,?,?,?,?,?,?)");
                            int profileId = getNextKey();
                            pstmt.setInt(1, userId);
                            pstmt.setInt(2, profileId);
                            pstmt.setString(3, profile.getProfileFname());
                            pstmt.setString(4, profile.getProfileName());
                            pstmt.setInt(5, profile.getStructureStylesheetId());
                            pstmt.setInt(6, profile.getThemeStylesheetId());
                            pstmt.setString(7, profile.getProfileDescription());
                            pstmt.setInt(8, layoutId);
                            sQuery =
                                    "INSERT INTO UP_USER_PROFILE (USER_ID, PROFILE_ID, PROFILE_FNAME, PROFILE_NAME, STRUCTURE_SS_ID, THEME_SS_ID, DESCRIPTION, LAYOUT_ID) VALUES ("
                                            + userId
                                            + ",'"
                                            + profileId
                                            + ",'"
                                            + profile.getProfileFname()
                                            + "','"
                                            + profile.getProfileName()
                                            + "',"
                                            + profile.getStructureStylesheetId()
                                            + ","
                                            + profile.getThemeStylesheetId()
                                            + ",'"
                                            + profile.getProfileDescription()
                                            + "', "
                                            + profile.getLayoutId()
                                            + ")";
                            logger.debug("addUserProfile(): {}", sQuery);
                            try {
                                pstmt.executeUpdate();

                                UserProfile newProfile = new UserProfile();
                                newProfile.setProfileId(profileId);
                                newProfile.setLayoutId(layoutId);
                                newProfile.setLocaleManager(profile.getLocaleManager());
                                newProfile.setProfileDescription(profile.getProfileDescription());
                                newProfile.setProfileFname(profile.getProfileFname());
                                newProfile.setProfileName(profile.getProfileName());
                                newProfile.setStructureStylesheetId(
                                        profile.getStructureStylesheetId());
                                newProfile.setSystemProfile(false);
                                newProfile.setThemeStylesheetId(profile.getThemeStylesheetId());

                                return newProfile;

                            } finally {
                                pstmt.close();
                            }
                        });
    }

    /*
     * The code currently only supports one instantiated/saved layout for a user's set
     * of profiles.  If the layout hasn't been instantiated/saved for a user the layout id
     * will be zero for all the profiles and if it has been saved it will be one.
     * When more than one layout becomes supported, this logic will need to be reworked to
     * support multiple layouts.  It currently just checks if the layout for the user has
     * been instantiated/saved and sets the new profile to the saved layout id (currently hardcoded
     * elsewhere to always be one)
     */
    private int getLayoutId(final IPerson person, final IUserProfile profile) {
        final Hashtable<Integer, UserProfile> profiles = getUserProfileList(person);
        int layoutId = profile.getLayoutId();
        Set<Integer> layoutIds = getAllNonZeroLayoutIdsFromProfiles(profiles.values());
        if (!layoutIds.isEmpty()) {
            layoutId = layoutIds.iterator().next();
        }
        if (layoutIds.size() > 1) {
            // log that only one non-zero layout id assumption has been broken
            logger.error(UNSUPPORTED_MULTIPLE_LAYOUTS_FOUND, person.getID());
        }
        return layoutId;
    }

    private Set<Integer> getAllNonZeroLayoutIdsFromProfiles(
            final Collection<UserProfile> profiles) {
        Set<Integer> layoutIds = new HashSet<>();
        for (UserProfile profile : profiles) {
            int userProfileLayoutId = profile.getLayoutId();
            if (userProfileLayoutId != 0) {
                layoutIds.add(userProfileLayoutId);
            }
        }
        return layoutIds;
    }

    private int getNextKey() {
        return CounterStoreLocator.getCounterStore().getNextId(PROFILE_TABLE_NAME);
    }

    /** Create a layout */
    private void createLayout(HashMap layoutStructure, Document doc, Element root, int structId) {
        while (structId != 0) {
            LayoutStructure ls = (LayoutStructure) layoutStructure.get(structId);
            // replaced with call to method in containing class to allow overriding
            // by subclasses of RDBMUserLayoutStore.
            // Element structure = ls.getStructureDocument(doc);
            Element structure = getStructure(doc, ls);
            root.appendChild(structure);

            String id = structure.getAttribute("ID");
            if (id != null && !id.equals("")) {
                structure.setIdAttribute("ID", true);
            }

            createLayout(layoutStructure, doc, structure, ls.getChildId());
            structId = ls.getNextId();
        }
    }

    /**
     * convert true/false into Y/N for database
     *
     * @param value to check
     */
    protected static boolean xmlBool(String value) {
        return (value != null && value.equals("true"));
    }

    /**
     * Return the next available channel structure id for a user
     *
     * @return the next available channel structure id
     */
    @Override
    public String generateNewChannelSubscribeId(IPerson person) {
        return getNextStructId(person, CHANNEL_PREFIX);
    }

    /**
     * Return the next available folder structure id for a user
     *
     * @return a <code>String</code> that is the next free structure ID
     */
    @Override
    public String generateNewFolderId(IPerson person) {
        return getNextStructId(person, FOLDER_PREFIX);
    }

    /**
     * Return the next available structure id for a user
     *
     * @return next free structure ID
     */
    protected String getNextStructId(final IPerson person, final String prefix) {
        final int userId = person.getID();
        return nextStructTransactionOperations.execute(
                status ->
                        jdbcOperations.execute(
                                new ConnectionCallback<String>() {
                                    @Override
                                    public String doInConnection(Connection con)
                                            throws SQLException, DataAccessException {

                                        /*
                                         * Increment first, then read: the update locks the row
                                         * until the commit, so two requests of the same user
                                         * never get the same id, and no read comes before the
                                         * write.
                                         */
                                        try (Statement stmt = con.createStatement()) {
                                            String sUpdate =
                                                    "UPDATE UP_USER SET NEXT_STRUCT_ID=NEXT_STRUCT_ID+1"
                                                            + " WHERE USER_ID="
                                                            + userId;
                                            logger.debug("getNextStructId(): {}", sUpdate);
                                            if (stmt.executeUpdate(sUpdate) != 1) {
                                                throw new SQLException(
                                                        "no row updated by [" + sUpdate + "]");
                                            }
                                            String sQuery =
                                                    "SELECT NEXT_STRUCT_ID FROM UP_USER WHERE USER_ID="
                                                            + userId;
                                            logger.debug("getNextStructId(): {}", sQuery);
                                            try (ResultSet rs = stmt.executeQuery(sQuery)) {
                                                rs.next();
                                                return prefix + rs.getInt(1);
                                            }
                                        }
                                    }
                                }));
    }

    /** Marks a document from {@link #getPersonalUserLayout} that has the system's layout */
    private static final String SYSTEM_LAYOUT = "org.apereo.portal.layout.systemLayout";

    /**
     * Whether the user has no nodes of their own for this profile, so that the system's layout was
     * read in place of the user's. That is so for each reason: no layout id, no such layout, or a
     * layout without nodes. A copy of the document doesn't have the mark.
     */
    public static boolean isSystemLayout(final Document layout) {
        return layout.getUserData(SYSTEM_LAYOUT) != null;
    }

    protected static void markSystemLayout(final Document layout) {
        layout.setUserData(SYSTEM_LAYOUT, Boolean.TRUE, null);
    }

    protected Document getPersonalUserLayout(final IPerson person, final IUserProfile profile) {
        final LocaleManager localeManager = profile.getLocaleManager();

        return jdbcOperations.execute(
                (ConnectionCallback<Document>)
                        con -> {
                            ResultSet rs;
                            int userId = person.getID();
                            final int realUserId = userId;
                            Document doc = DocumentFactory.getThreadDocument();
                            Element root = doc.createElement("layout");
                            // A separate statement is needed so as not to interfere with ResultSet
                            // of statements used for queries
                            try (Statement stmt = con.createStatement()) {
                                long startTime = System.currentTimeMillis();
                                // eventually, we need to fix template layout implementations so you
                                // can
                                // just do this:
                                //        int layoutId=profile.getLayoutId();
                                // but for now:
                                final boolean readOnly = isReadOnly(profile);
                                int layoutId =
                                        readOnly
                                                ? profile.getLayoutId()
                                                : getLayoutID(userId, profile.getProfileId());
                                if (layoutId != 0) {
                                    // The profile may have had none, see getLayoutID
                                    profile.setLayoutId(layoutId);
                                }

                                // First time, grab the default layout for this user
                                if (layoutId == 0) {
                                    // The callback always returns a Tuple (MOD-I225)
                                    final Tuple<Integer, Integer> userLayoutIds =
                                            Objects.requireNonNull(
                                                    transactionOperations.execute(
                                                            status ->
                                                                    jdbcOperations.execute(
                                                                            (ConnectionCallback<
                                                                                            Tuple<
                                                                                                    Integer,
                                                                                                    Integer>>)
                                                                                    con1 -> {
                                                                                        int
                                                                                                newUserId =
                                                                                                        getSystemUser()
                                                                                                                .getID();
                                                                                        int
                                                                                                newLayoutId;

                                                                                        String
                                                                                                sQuery =
                                                                                                        "SELECT USER_DFLT_LAY_ID FROM UP_USER WHERE USER_ID="
                                                                                                                + realUserId;
                                                                                        logger
                                                                                                .debug(
                                                                                                        "getUserLayout(): {}",
                                                                                                        sQuery);
                                                                                        ResultSet
                                                                                                rs1 =
                                                                                                        stmt
                                                                                                                .executeQuery(
                                                                                                                        sQuery);
                                                                                        try {
                                                                                            if (rs1
                                                                                                    .next()) {
                                                                                                newLayoutId =
                                                                                                        rs1
                                                                                                                .getInt(
                                                                                                                        1);
                                                                                            } else {
                                                                                                final
                                                                                                String
                                                                                                        msg =
                                                                                                                "Unable to find default user for USER_ID="
                                                                                                                        + realUserId;
                                                                                                throw new SQLException(
                                                                                                        msg);
                                                                                            }
                                                                                        } finally {
                                                                                            rs1
                                                                                                    .close();
                                                                                        }

                                                                                        // Make sure
                                                                                        // the
                                                                                        // next
                                                                                        // struct
                                                                                        // id is set
                                                                                        // in case
                                                                                        // the
                                                                                        // user adds
                                                                                        // a
                                                                                        // channel
                                                                                        sQuery =
                                                                                                "SELECT NEXT_STRUCT_ID FROM UP_USER WHERE USER_ID="
                                                                                                        + newUserId;
                                                                                        logger
                                                                                                .debug(
                                                                                                        "getUserLayout(): {}",
                                                                                                        sQuery);
                                                                                        int
                                                                                                nextStructId;
                                                                                        rs1 =
                                                                                                stmt
                                                                                                        .executeQuery(
                                                                                                                sQuery);
                                                                                        try {
                                                                                            if (rs1
                                                                                                    .next()) {
                                                                                                nextStructId =
                                                                                                        rs1
                                                                                                                .getInt(
                                                                                                                        1);
                                                                                            } else {
                                                                                                final
                                                                                                String
                                                                                                        msg =
                                                                                                                "Unable to find NEXT_STRUCT_ID for USER_ID="
                                                                                                                        + realUserId;
                                                                                                throw new SQLException(
                                                                                                        msg);
                                                                                            }
                                                                                        } finally {
                                                                                            rs1
                                                                                                    .close();
                                                                                        }

                                                                                        int
                                                                                                realNextStructId =
                                                                                                        0;

                                                                                        if (realUserId
                                                                                                != newUserId) {
                                                                                            // But
                                                                                            // never
                                                                                            // make
                                                                                            // the
                                                                                            // existing
                                                                                            // value
                                                                                            // SMALLER,
                                                                                            // change it
                                                                                            // only
                                                                                            // to
                                                                                            // make
                                                                                            // it
                                                                                            // LARGER
                                                                                            // (so,
                                                                                            // get
                                                                                            // existing
                                                                                            // value)
                                                                                            sQuery =
                                                                                                    "SELECT NEXT_STRUCT_ID FROM UP_USER WHERE USER_ID="
                                                                                                            + realUserId;
                                                                                            logger
                                                                                                    .debug(
                                                                                                            "getUserLayout(): {}",
                                                                                                            sQuery);
                                                                                            rs1 =
                                                                                                    stmt
                                                                                                            .executeQuery(
                                                                                                                    sQuery);
                                                                                            try {
                                                                                                if (rs1
                                                                                                        .next()) {
                                                                                                    realNextStructId =
                                                                                                            rs1
                                                                                                                    .getInt(
                                                                                                                            1);
                                                                                                } else {
                                                                                                    final
                                                                                                    String
                                                                                                            msg =
                                                                                                                    "Unable to find NEXT_STRUCT_ID for USER_ID="
                                                                                                                            + realUserId;
                                                                                                    throw new SQLException(
                                                                                                            msg);
                                                                                                }
                                                                                            } finally {
                                                                                                rs1
                                                                                                        .close();
                                                                                            }
                                                                                        }

                                                                                        if (!readOnly
                                                                                                && nextStructId
                                                                                                        > realNextStructId) {
                                                                                            sQuery =
                                                                                                    "UPDATE UP_USER SET NEXT_STRUCT_ID="
                                                                                                            + nextStructId
                                                                                                            + " WHERE USER_ID="
                                                                                                            + realUserId;
                                                                                            logger
                                                                                                    .debug(
                                                                                                            "getUserLayout(): {}",
                                                                                                            sQuery);
                                                                                            stmt
                                                                                                    .executeUpdate(
                                                                                                            sQuery);
                                                                                        }

                                                                                        return new Tuple<>(
                                                                                                newUserId,
                                                                                                newLayoutId);
                                                                                    })),
                                                    "No user and layout ids for the default layout copy");

                                    userId = userLayoutIds.first;
                                    layoutId = userLayoutIds.second;
                                }

                                int firstStructId;

                                // Flags to enable a default layout lookup if it's needed
                                boolean foundLayout;
                                boolean triedDefault = false;

                                // This loop is used to ensure a layout is found for a user. It
                                // tries
                                // looking up the layout for the current userID. If one isn't found
                                // the userID is replaced with the template user ID for this user
                                // and
                                // the layout is searched for again. This loop should only ever loop
                                // once.
                                do {
                                    String sQuery =
                                            "SELECT INIT_STRUCT_ID FROM UP_USER_LAYOUT WHERE USER_ID="
                                                    + userId
                                                    + " AND LAYOUT_ID = "
                                                    + layoutId;
                                    logger.debug("getUserLayout(): {}", sQuery);
                                    rs = stmt.executeQuery(sQuery);
                                    try {
                                        if (rs.next()) {
                                            firstStructId = rs.getInt(1);
                                        } else {
                                            throw new RuntimeException(
                                                    "getUserLayout(): No INIT_STRUCT_ID in UP_USER_LAYOUT for USER_ID: "
                                                            + userId
                                                            + " and LAYOUT_ID: "
                                                            + layoutId);
                                        }
                                    } finally {
                                        rs.close();
                                    }

                                    String sql;
                                    if (localeManagerFactory.isLocaleAware()) {
                                        // This needs to be changed to get the localized strings
                                        sql =
                                                "SELECT ULS.STRUCT_ID,ULS.NEXT_STRUCT_ID,ULS.CHLD_STRUCT_ID,ULS.CHAN_ID,ULS.NAME,ULS.TYPE,ULS.HIDDEN,"
                                                        + "ULS.UNREMOVABLE,ULS.IMMUTABLE";
                                    } else {
                                        sql =
                                                "SELECT ULS.STRUCT_ID,ULS.NEXT_STRUCT_ID,ULS.CHLD_STRUCT_ID,ULS.CHAN_ID,ULS.NAME,ULS.TYPE,ULS.HIDDEN,"
                                                        + "ULS.UNREMOVABLE,ULS.IMMUTABLE";
                                    }
                                    sql += layoutRowsQueryTail(databaseMetadata, userId, layoutId);
                                    logger.debug("getUserLayout(): {}", sql);
                                    rs = stmt.executeQuery(sql);

                                    // check for rows in the result set
                                    foundLayout = rs.next();

                                    if (!foundLayout && !triedDefault && userId == realUserId) {
                                        // If we didn't find any rows and we haven't tried the
                                        // default
                                        // user yet
                                        triedDefault = true;
                                        rs.close();

                                        // Get the default user ID and layout ID
                                        sQuery =
                                                "SELECT USER_DFLT_LAY_ID FROM UP_USER WHERE USER_ID="
                                                        + getSystemUser().getID();
                                        logger.debug("getUserLayout(): {}", sQuery);
                                        rs = stmt.executeQuery(sQuery);
                                        try {
                                            rs.next();
                                            userId = getSystemUser().getID();
                                            layoutId = rs.getInt(1);
                                        } finally {
                                            rs.close();
                                        }
                                    } else {
                                        // We tried the default or actually found a layout
                                        break;
                                    }
                                } while (!foundLayout);
                                if (userId != realUserId) {
                                    markSystemLayout(doc);
                                }

                                HashMap layoutStructure = new HashMap();
                                StringBuilder structChanIds = new StringBuilder();

                                try {
                                    int lastStructId;
                                    LayoutStructure ls;
                                    String sepChar = "";
                                    if (foundLayout) {
                                        int structId = rs.getInt(1);
                                        // Result Set returns 0 by default if structId was null
                                        // Except if you are using poolman 2.0.4 in which case you
                                        // get
                                        // -1 back
                                        if (rs.wasNull()) {
                                            structId = 0;
                                        }
                                        readLayout:
                                        while (true) {

                                            int nextId = rs.getInt(2);
                                            if (rs.wasNull()) {
                                                nextId = 0;
                                            }
                                            int childId = rs.getInt(3);
                                            if (rs.wasNull()) {
                                                childId = 0;
                                            }
                                            int chanId = rs.getInt(4);
                                            if (rs.wasNull()) {
                                                chanId = 0;
                                            }
                                            String temp5 =
                                                    rs.getString(
                                                            5); // Some JDBC drivers require columns
                                            // accessed in order
                                            String temp6 =
                                                    rs.getString(
                                                            6); // Access 5 and 6 now, save till
                                            // needed.

                                            // uPortal i18n
                                            int name_index, value_index;
                                            if (localeManagerFactory.isLocaleAware()) {
                                                List<Locale> locales = localeManager.getLocales();
                                                String locale = locales.get(0).toString();
                                                ls =
                                                        new LayoutStructure(
                                                                structId,
                                                                nextId,
                                                                childId,
                                                                chanId,
                                                                rs.getString(7),
                                                                rs.getString(8),
                                                                rs.getString(9),
                                                                locale);
                                                name_index = 10;
                                                value_index = 11;
                                            } else {
                                                ls =
                                                        new LayoutStructure(
                                                                structId,
                                                                nextId,
                                                                childId,
                                                                chanId,
                                                                rs.getString(7),
                                                                rs.getString(8),
                                                                rs.getString(9));
                                                name_index = 10;
                                                value_index = 11;
                                            }
                                            layoutStructure.put(structId, ls);
                                            lastStructId = structId;
                                            if (!ls.isChannel()) {
                                                ls.addFolderData(
                                                        temp5,
                                                        temp6); // Plug in saved column values
                                            }
                                            if (databaseMetadata.supportsOuterJoins()) {
                                                do {
                                                    String name = rs.getString(name_index);
                                                    String value =
                                                            rs.getString(
                                                                    value_index); // Oracle JDBC
                                                    // requires us to do
                                                    // this for longs
                                                    if (name != null) { // may not be there because
                                                        // of
                                                        // the join
                                                        ls.addParameter(name, value);
                                                    }
                                                    if (!rs.next()) {
                                                        break readLayout;
                                                    }
                                                    structId = rs.getInt(1);
                                                    if (rs.wasNull()) {
                                                        structId = 0;
                                                    }
                                                } while (structId == lastStructId);
                                            } else { // Do second SELECT later on for structure
                                                // parameters
                                                if (ls.isChannel()) {
                                                    structChanIds
                                                            .append(sepChar)
                                                            .append(ls.getChanId());
                                                    sepChar = ",";
                                                }
                                                if (rs.next()) {
                                                    structId = rs.getInt(1);
                                                    if (rs.wasNull()) {
                                                        structId = 0;
                                                    }
                                                } else {
                                                    break readLayout;
                                                }
                                            }
                                        } // while
                                    }
                                } finally {
                                    rs.close();
                                }

                                if (!databaseMetadata.supportsOuterJoins()
                                        && structChanIds.length()
                                                > 0) { // Pick up structure parameters
                                    // first, get the struct ids for the channels
                                    String sql =
                                            "SELECT STRUCT_ID FROM UP_LAYOUT_STRUCT WHERE USER_ID="
                                                    + userId
                                                    + " AND LAYOUT_ID="
                                                    + layoutId
                                                    + " AND CHAN_ID IN ("
                                                    + structChanIds.toString()
                                                    + ") ORDER BY STRUCT_ID";

                                    logger.debug("getUserLayout(): {}", sql);
                                    StringBuilder structIdsSB = new StringBuilder();
                                    String sep = "";
                                    rs = stmt.executeQuery(sql);
                                    try {
                                        // use the results to build a correct list of struct ids to
                                        // look
                                        // for
                                        while (rs.next()) {
                                            structIdsSB.append(sep).append(rs.getString(1));
                                            sep = ",";
                                        } // while
                                    } finally {
                                        rs.close();
                                    } // be a good doobie

                                    sql =
                                            "SELECT STRUCT_ID, STRUCT_PARM_NM,STRUCT_PARM_VAL FROM UP_LAYOUT_PARAM WHERE USER_ID="
                                                    + userId
                                                    + " AND LAYOUT_ID="
                                                    + layoutId
                                                    + " AND STRUCT_ID IN ("
                                                    + structIdsSB.toString()
                                                    + ") ORDER BY STRUCT_ID, STRUCT_PARM_NM";
                                    logger.debug("getUserLayout(): {}", sql);
                                    rs = stmt.executeQuery(sql);
                                    try {
                                        if (rs.next()) {
                                            int structId = rs.getInt(1);
                                            readParm:
                                            while (true) {
                                                LayoutStructure ls =
                                                        (LayoutStructure)
                                                                layoutStructure.get(structId);
                                                int lastStructId = structId;
                                                do {
                                                    ls.addParameter(
                                                            rs.getString(2), rs.getString(3));
                                                    if (!rs.next()) {
                                                        break readParm;
                                                    }
                                                } while ((structId = rs.getInt(1)) == lastStructId);
                                            }
                                        }
                                    } finally {
                                        rs.close();
                                    }
                                }

                                if (layoutStructure.size() > 0) { // We have a layout to work with
                                    createLayout(layoutStructure, doc, root, firstStructId);
                                    layoutStructure.clear();

                                    if (logger.isDebugEnabled()) {
                                        long stopTime = System.currentTimeMillis();
                                        long timeTook = stopTime - startTime;
                                        logger.debug(
                                                "getUserLayout(): Layout document for user {} took {} milliseconds to create",
                                                userId,
                                                timeTook);
                                    }

                                    doc.appendChild(root);
                                }
                            }
                            return doc;
                        });
    }

    private final ThreadLocal<Cache<Tuple<String, String>, UserProfile>> profileCacheHolder =
            new ThreadLocal<>();

    /** Cache used during import/export operations */
    @Override
    public void setProfileImportExportCache(
            Cache<Tuple<String, String>, UserProfile> profileCache) {
        if (profileCache == null) {
            profileCacheHolder.remove();
        } else {
            profileCacheHolder.set(profileCache);
        }
    }

    private Cache<Tuple<String, String>, UserProfile> getProfileImportExportCache() {
        return profileCacheHolder.get();
    }

    @Override
    public UserProfile getUserProfileByFname(final IPerson person, final String profileFname) {
        return getUserProfileByFname(person, profileFname, true);
    }

    @Override
    public UserProfile readUserProfileByFname(final IPerson person, final String profileFname) {
        final UserProfile profile = getReadOnlyProfile(person, profileFname);
        // The profile may be older than the layout, which the user saved under another profile
        if (profile.getLayoutId() == 0) {
            profile.setLayoutId(getLayoutId(person, profile));
        }
        return profile;
    }

    /** The profile that a sign-in would get, for a caller that must not write */
    protected UserProfile getReadOnlyProfile(final IPerson person, final String profileFname) {
        return new ReadOnlyProfile(getUserProfileByFname(person, profileFname, false));
    }

    /** Whether nothing may be stored for this profile, which may not be in the database */
    protected static boolean isReadOnly(final IUserProfile profile) {
        return profile instanceof ReadOnlyProfile;
    }

    private static final class ReadOnlyProfile extends UserProfile {
        private static final long serialVersionUID = 1L;

        ReadOnlyProfile(UserProfile profile) {
            super(profile);
            setLocaleManager(profile.getLocaleManager());
        }
    }

    /**
     * @param store whether a profile the user doesn't have is stored, as a copy of the system
     *     user's; if not, the copy has the id {@link #NOT_STORED}
     */
    private UserProfile getUserProfileByFname(
            final IPerson person, final String profileFname, final boolean store) {
        Tuple<String, String> key = null;
        // The cached profiles are for callers that need a stored one
        final Cache<Tuple<String, String>, UserProfile> profileCache =
                store ? getProfileImportExportCache() : null;
        if (profileCache != null) {
            key = new Tuple<>(person.getUserName(), profileFname);
            final UserProfile profile = profileCache.getIfPresent(key);
            if (profile != null) {
                return profile;
            }
        }

        logger.debug("Getting profile {} for user {}", profileFname, person.getID());
        final int userId = person.getID();
        final UserProfile userProfile =
                jdbcOperations.execute(
                        (ConnectionCallback<UserProfile>)
                                con -> {
                                    String query =
                                            "SELECT USER_ID, PROFILE_ID, PROFILE_NAME, DESCRIPTION, "
                                                    + "LAYOUT_ID, STRUCTURE_SS_ID, THEME_SS_ID FROM UP_USER_PROFILE WHERE "
                                                    + "USER_ID=? AND PROFILE_FNAME=?";
                                    PreparedStatement pstmt = con.prepareStatement(query);
                                    pstmt.setInt(1, userId);
                                    pstmt.setString(2, profileFname);
                                    try {
                                        logger.debug(
                                                "getUserProfileByFname(): {} userId: {} profileFname: {}",
                                                query,
                                                userId,
                                                profileFname);
                                        try (ResultSet rs = pstmt.executeQuery()) {
                                            if (rs.next()) {
                                                int profileId = rs.getInt(2);
                                                String profileName = rs.getString(3);
                                                String profileDesc = rs.getString(4);
                                                int layoutId = rs.getInt(5);
                                                if (rs.wasNull()) {
                                                    layoutId = 0;
                                                }
                                                int structSsId = rs.getInt(6);
                                                if (rs.wasNull()) {
                                                    // This is probably a data issue and probably an
                                                    // export operation;  defer to the system
                                                    // user...
                                                    if (!person.equals(getSystemUser())) {
                                                        structSsId =
                                                                getSystemProfileByFname(
                                                                                profileFname)
                                                                        .getStructureStylesheetId();
                                                    } else {
                                                        String msg =
                                                                "The system user profile has no structure stylesheet Id.";
                                                        throw new IllegalStateException(msg);
                                                    }
                                                }
                                                int themeSsId = rs.getInt(7);
                                                if (rs.wasNull()) {
                                                    // This is probably a data issue and probably an
                                                    // export operation;  defer to the system
                                                    // user...
                                                    if (!person.equals(getSystemUser())) {
                                                        themeSsId =
                                                                getSystemProfileByFname(
                                                                                profileFname)
                                                                        .getThemeStylesheetId();
                                                    } else {
                                                        String msg =
                                                                "The system user profile has no theme stylesheet Id.";
                                                        throw new IllegalStateException(msg);
                                                    }
                                                }
                                                UserProfile userProfile1 =
                                                        new UserProfile(
                                                                profileId,
                                                                profileFname,
                                                                profileName,
                                                                profileDesc,
                                                                layoutId,
                                                                structSsId,
                                                                themeSsId);
                                                final Locale[] userLocales =
                                                        localeStore.getUserLocales(person);
                                                final LocaleManager localeManager =
                                                        localeManagerFactory.createLocaleManager(
                                                                person, Arrays.asList(userLocales));
                                                userProfile1.setLocaleManager(localeManager);
                                                return userProfile1;
                                            }

                                            /* Try to copy the template profile. */
                                            logger.debug(
                                                    "Copying template profile {} to user {}",
                                                    profileFname,
                                                    person.getID());
                                            rs.close();
                                            pstmt.close();

                                            int defaultProfileUser = getSystemUser().getID();
                                            IPerson defaultProfilePerson = new PersonImpl();
                                            defaultProfilePerson.setID(defaultProfileUser);
                                            if (defaultProfilePerson.getID() != person.getID()) {
                                                UserProfile templateProfile =
                                                        getUserProfileByFname(
                                                                defaultProfilePerson, profileFname);
                                                if (templateProfile != null) {
                                                    UserProfile newUserProfile =
                                                            new UserProfile(templateProfile);
                                                    final Locale[] userLocales =
                                                            localeStore.getUserLocales(person);
                                                    newUserProfile.setLayoutId(0);
                                                    if (store) {
                                                        newUserProfile =
                                                                addUserProfile(
                                                                        person, newUserProfile);
                                                    } else {
                                                        newUserProfile.setProfileId(NOT_STORED);
                                                        newUserProfile.setLayoutId(
                                                                getLayoutId(
                                                                        person, newUserProfile));
                                                    }

                                                    final LocaleManager localeManager =
                                                            localeManagerFactory
                                                                    .createLocaleManager(
                                                                            person,
                                                                            Arrays.asList(
                                                                                    userLocales));
                                                    newUserProfile.setLocaleManager(localeManager);
                                                    return newUserProfile;
                                                }
                                            }

                                            throw new RuntimeException(
                                                    "Unable to find User Profile for userId "
                                                            + userId
                                                            + " and profile "
                                                            + profileFname);
                                        }
                                    } finally {
                                        pstmt.close();
                                    }
                                });
        if (profileCache != null) {
            profileCache.put(key, userProfile);
        }
        return userProfile;
    }

    @Override
    public Hashtable<Integer, UserProfile> getUserProfileList(final IPerson person) {
        final int userId = person.getID();

        return jdbcOperations.execute(
                (ConnectionCallback<Hashtable<Integer, UserProfile>>)
                        con -> {
                            Hashtable<Integer, UserProfile> pv = new Hashtable<>();
                            try (Statement stmt = con.createStatement()) {
                                String sQuery =
                                        "SELECT USER_ID, PROFILE_ID, PROFILE_FNAME, PROFILE_NAME, DESCRIPTION, LAYOUT_ID, STRUCTURE_SS_ID, THEME_SS_ID FROM UP_USER_PROFILE WHERE USER_ID="
                                                + userId;
                                logger.debug("getUserProfileList(): {}", sQuery);
                                try (ResultSet rs = stmt.executeQuery(sQuery)) {
                                    while (rs.next()) {
                                        int layoutId = rs.getInt(6);
                                        if (rs.wasNull()) {
                                            layoutId = 0;
                                        }
                                        int structSsId = rs.getInt(7);
                                        if (rs.wasNull()) {
                                            structSsId = 0;
                                        }
                                        int themeSsId = rs.getInt(8);
                                        if (rs.wasNull()) {
                                            themeSsId = 0;
                                        }

                                        UserProfile upl =
                                                new UserProfile(
                                                        rs.getInt(2),
                                                        rs.getString(3),
                                                        rs.getString(4),
                                                        rs.getString(5),
                                                        layoutId,
                                                        structSsId,
                                                        themeSsId);
                                        pv.put(upl.getProfileId(), upl);
                                    }
                                }
                            }
                            return pv;
                        });
    }

    protected abstract Element getStructure(Document doc, LayoutStructure ls);

    protected abstract int saveStructure(
            Node node, PreparedStatement structStmt, PreparedStatement parmStmt)
            throws SQLException;

    /** Save the user layout. */
    @Override
    public void setUserLayout(
            final IPerson person,
            final IUserProfile profile,
            final Document layoutXML,
            final boolean channelsAdded) {
        final long startTime = System.currentTimeMillis();
        final int userId = person.getID();
        final int profileId = profile.getProfileId();

        // don't try to save null layouts.
        if (layoutXML == null) {
            logger.error(
                    "Invalid attempt to save NULL user layout for user "
                            + person.getUserName()
                            + ". Skipping!");
            return;
        }

        transactionOperations.execute(
                status ->
                        jdbcOperations.execute(
                                (ConnectionCallback<Object>)
                                        con -> {
                                            int layoutId;
                                            ResultSet rs;

                                            if (!lockUserProfiles(con, userId)) {
                                                // Such as a user deleted while signed in
                                                logger.warn(
                                                        "No UP_USER_PROFILE row for user id {} to lock; saving the layout"
                                                                + " without the lock",
                                                        userId);
                                            }

                                            // Eventually we want to be able to just get layoutId
                                            // from
                                            // the
                                            // profile, but because of the template user layouts we
                                            // have
                                            // to do this for now ...
                                            layoutId = getLayoutID(userId, profileId);

                                            boolean firstLayout = false;
                                            if (layoutId == 0) {
                                                // First personal layout for this user/profile
                                                layoutId = 1;
                                                firstLayout = true;
                                            }

                                            String sql =
                                                    "DELETE FROM UP_LAYOUT_PARAM WHERE USER_ID=? AND LAYOUT_ID=?";
                                            PreparedStatement pstmt = con.prepareStatement(sql);
                                            try {
                                                pstmt.clearParameters();
                                                pstmt.setInt(1, userId);
                                                pstmt.setInt(2, layoutId);
                                                logger.debug(sql);
                                                pstmt.executeUpdate();
                                            } finally {
                                                pstmt.close();
                                            }

                                            sql =
                                                    "DELETE FROM UP_LAYOUT_STRUCT WHERE USER_ID=? AND LAYOUT_ID=?";
                                            pstmt = con.prepareStatement(sql);
                                            try {
                                                pstmt.clearParameters();
                                                pstmt.setInt(1, userId);
                                                pstmt.setInt(2, layoutId);
                                                logger.debug(sql);
                                                pstmt.executeUpdate();
                                            } finally {
                                                pstmt.close();
                                            }

                                            int firstStructId;
                                            try (PreparedStatement structStmt =
                                                            con.prepareStatement(
                                                                    "INSERT INTO UP_LAYOUT_STRUCT "
                                                                            + "(USER_ID, LAYOUT_ID, STRUCT_ID, NEXT_STRUCT_ID, CHLD_STRUCT_ID,EXTERNAL_ID,CHAN_ID,NAME,TYPE,HIDDEN,IMMUTABLE,UNREMOVABLE) "
                                                                            + "VALUES ("
                                                                            + userId
                                                                            + ","
                                                                            + layoutId
                                                                            + ",?,?,?,?,?,?,?,?,?,?)");
                                                    PreparedStatement parmStmt =
                                                            con.prepareStatement(
                                                                    "INSERT INTO UP_LAYOUT_PARAM "
                                                                            + "(USER_ID, LAYOUT_ID, STRUCT_ID, STRUCT_PARM_NM, STRUCT_PARM_VAL) "
                                                                            + "VALUES ("
                                                                            + userId
                                                                            + ","
                                                                            + layoutId
                                                                            + ",?,?,?)")) {
                                                firstStructId =
                                                        saveStructure(
                                                                layoutXML
                                                                        .getFirstChild()
                                                                        .getFirstChild(),
                                                                structStmt,
                                                                parmStmt);
                                            }

                                            // Check to see if the user has a matching layout
                                            sql =
                                                    "SELECT * FROM UP_USER_LAYOUT WHERE USER_ID=? AND LAYOUT_ID=?";
                                            pstmt = con.prepareStatement(sql);
                                            try {
                                                pstmt.clearParameters();
                                                pstmt.setInt(1, userId);
                                                pstmt.setInt(2, layoutId);
                                                logger.debug(sql);
                                                rs = pstmt.executeQuery();

                                                try {
                                                    if (!rs.next()) {
                                                        /*
                                                         * In ancient times, uPortal had a notion of
                                                         * a "template user," and here we used to
                                                         * set up profiles based on the emplate
                                                         * user.  Now we use the 'system' user.
                                                         */
                                                        final int defaultUserId =
                                                                getSystemUser().getID();

                                                        // Add to UP_USER_LAYOUT
                                                        sql =
                                                                "SELECT USER_ID,LAYOUT_ID,LAYOUT_TITLE,INIT_STRUCT_ID FROM UP_USER_LAYOUT WHERE USER_ID=?";
                                                        try (PreparedStatement pstmt2 =
                                                                con.prepareStatement(sql)) {
                                                            pstmt2.clearParameters();
                                                            pstmt2.setInt(1, defaultUserId);
                                                            logger.debug(sql);
                                                            try (ResultSet rs2 =
                                                                    pstmt2.executeQuery()) {
                                                                if (rs2.next()) {
                                                                    // There is a row for this
                                                                    // user's
                                                                    // template user...
                                                                    sql =
                                                                            "INSERT INTO UP_USER_LAYOUT (USER_ID, LAYOUT_ID, LAYOUT_TITLE, INIT_STRUCT_ID) VALUES (?,?,?,?)";
                                                                    try (PreparedStatement pstmt3 =
                                                                            con.prepareStatement(
                                                                                    sql)) {
                                                                        pstmt3.clearParameters();
                                                                        pstmt3.setInt(1, userId);
                                                                        pstmt3.setInt(
                                                                                2,
                                                                                rs2.getInt(
                                                                                        "LAYOUT_ID"));
                                                                        pstmt3.setString(
                                                                                3,
                                                                                rs2.getString(
                                                                                        "LAYOUT_TITLE"));
                                                                        pstmt3.setInt(
                                                                                4,
                                                                                rs2.getInt(
                                                                                        "INIT_STRUCT_ID"));
                                                                        logger.debug(sql);
                                                                        pstmt3.executeUpdate();
                                                                    }
                                                                } else {
                                                                    // We can't rely on the template
                                                                    // user, but we still need a
                                                                    // row...
                                                                    sql =
                                                                            "INSERT INTO UP_USER_LAYOUT (USER_ID, LAYOUT_ID, LAYOUT_TITLE, INIT_STRUCT_ID) VALUES (?,?,?,?)";
                                                                    try (PreparedStatement pstmt3 =
                                                                            con.prepareStatement(
                                                                                    sql)) {
                                                                        pstmt3.clearParameters();
                                                                        pstmt3.setInt(1, userId);
                                                                        pstmt3.setInt(2, layoutId);
                                                                        pstmt3.setString(
                                                                                3,
                                                                                "default layout");
                                                                        pstmt3.setInt(4, 1);
                                                                        logger.debug(sql);
                                                                        pstmt3.executeUpdate();
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                } finally {
                                                    rs.close();
                                                }
                                            } finally {
                                                pstmt.close();
                                            }

                                            // Update the users layout with the correct inital
                                            // structure
                                            // ID
                                            sql =
                                                    "UPDATE UP_USER_LAYOUT SET INIT_STRUCT_ID=? WHERE USER_ID=? AND LAYOUT_ID=?";
                                            pstmt = con.prepareStatement(sql);
                                            try {
                                                pstmt.clearParameters();
                                                pstmt.setInt(1, firstStructId);
                                                pstmt.setInt(2, userId);
                                                pstmt.setInt(3, layoutId);
                                                logger.debug(sql);
                                                pstmt.executeUpdate();
                                            } finally {
                                                pstmt.close();
                                            }

                                            // Update the last time the user saw the list of
                                            // available
                                            // channels
                                            if (channelsAdded) {
                                                sql =
                                                        "UPDATE UP_USER SET LST_CHAN_UPDT_DT=? WHERE USER_ID=?";
                                                pstmt = con.prepareStatement(sql);
                                                try {
                                                    pstmt.clearParameters();
                                                    pstmt.setDate(
                                                            1,
                                                            new Date(System.currentTimeMillis()));
                                                    pstmt.setInt(2, userId);
                                                    logger.debug(sql);
                                                    pstmt.executeUpdate();
                                                } finally {
                                                    pstmt.close();
                                                }
                                            }

                                            if (firstLayout) {
                                                sql =
                                                        "UPDATE UP_USER_PROFILE SET LAYOUT_ID=1 WHERE USER_ID=?";
                                                pstmt = con.prepareStatement(sql);
                                                try {
                                                    pstmt.clearParameters();
                                                    pstmt.setInt(1, userId);
                                                    logger.debug(sql);
                                                    pstmt.executeUpdate();
                                                } finally {
                                                    pstmt.close();
                                                }
                                            }

                                            return null;
                                        }));
        if (logger.isDebugEnabled()) {
            long stopTime = System.currentTimeMillis();
            long timeTook = stopTime - startTime;
            logger.debug(
                    "setUserLayout(): Layout document for user {} took {} milliseconds to save",
                    userId,
                    timeTook);
        }
    }

    /*
     * Locks the user's profile rows until the save commits, so that two saves of one user run
     * one after the other: the later one reads the layout id and deletes the rows of the earlier
     * one after its commit. Without the lock, both deleted before either inserted (a first
     * layout), or, on PostgreSQL, the later delete waited for the earlier one and then skipped
     * the rows it had inserted. Either way an insert failed on the primary key (MOD-I399).
     *
     * The lock takes every profile row of the user, not only the saved profile's row: a user has
     * a row per profile, such as a desktop and a mobile one, and the profiles share one layout id,
     * so two sessions that save different profiles write the same layout rows. A reset of all
     * profiles (UserLayoutHelperImpl) takes the rows with this same statement first.
     *
     * The profile rows give the layout id. The UP_USER row would order the saves as well, but
     * getNextStructId takes it while the layout manager's monitor is held (updateNode), and a
     * save that joins a caller's transaction keeps its locks after the monitor is released. The
     * two could wait for each other where the database can't see it.
     *
     * Returns false if the user has no such row, so that nothing is locked.
     */
    protected boolean lockUserProfiles(Connection con, int userId) throws SQLException {
        final String sql = "UPDATE UP_USER_PROFILE SET LAYOUT_ID=LAYOUT_ID WHERE USER_ID=?";
        try (PreparedStatement pstmt = con.prepareStatement(sql)) {
            pstmt.setInt(1, userId);
            logger.debug(sql);
            return pstmt.executeUpdate() > 0;
        }
    }

    @Override
    public void updateUserProfile(final IPerson person, final IUserProfile profile) {
        final int userId = person.getID();
        transactionOperations.execute(
                status ->
                        jdbcOperations.execute(
                                new ConnectionCallback<Object>() {
                                    @Override
                                    public Object doInConnection(Connection con)
                                            throws SQLException, DataAccessException {

                                        String query =
                                                "UPDATE UP_USER_PROFILE SET LAYOUT_ID=?, THEME_SS_ID=?, STRUCTURE_SS_ID=?, "
                                                        + "DESCRIPTION=?, PROFILE_NAME=?, PROFILE_FNAME=? WHERE USER_ID=? AND PROFILE_ID=?";
                                        PreparedStatement pstmt = con.prepareStatement(query);
                                        pstmt.setInt(1, profile.getLayoutId());
                                        pstmt.setInt(2, profile.getThemeStylesheetId());
                                        pstmt.setInt(3, profile.getStructureStylesheetId());
                                        pstmt.setString(4, profile.getProfileDescription());
                                        pstmt.setString(5, profile.getProfileName());
                                        pstmt.setString(6, profile.getProfileFname());
                                        pstmt.setInt(7, userId);
                                        pstmt.setInt(8, profile.getProfileId());
                                        try {
                                            if (logger.isDebugEnabled())
                                                logger.debug(
                                                        "updateUserProfile() : {} layout_id: {} theme_ss_id: {} structure_ss_id: {} description: {} name: {} user_id: {} fname: {}",
                                                        query,
                                                        profile.getLayoutId(),
                                                        profile.getThemeStylesheetId(),
                                                        profile.getStructureStylesheetId(),
                                                        profile.getProfileDescription(),
                                                        profile.getProfileName(),
                                                        userId,
                                                        profile.getProfileFname());
                                            pstmt.execute();
                                        } finally {
                                            pstmt.close();
                                        }

                                        return null;
                                    }
                                }));
    }

    @Override
    public IUserProfile getSystemProfileByFname(String profileFname) {
        IUserProfile up = getUserProfileByFname(getSystemUser(), profileFname);
        up.setSystemProfile(true);
        return up;
    }

    @Override
    public Hashtable getSystemProfileList() {
        Hashtable pl = getUserProfileList(getSystemUser());
        for (Enumeration e = pl.elements(); e.hasMoreElements(); ) {
            IUserProfile up = (IUserProfile) e.nextElement();
            up.setSystemProfile(true);
        }
        return pl;
    }

    private static class SystemUser implements IPerson {
        private static final long serialVersionUID = 1L;
        private final int systemUserId;

        /* package-private */ SystemUser(int systemUserId) {
            this.systemUserId = systemUserId;
        }

        @Override
        public void setID(int sID) {}

        @Override
        public int getID() {
            return systemUserId;
        }

        @Override
        public String getUserName() {
            return null;
        }

        @Override
        public void setUserName(String userName) {}

        @Override
        public void setFullName(String sFullName) {}

        @Override
        public String getFullName() {
            return "uPortal System Account";
        }

        @Override
        public Object getAttribute(String key) {
            return null;
        }

        @Override
        public Object[] getAttributeValues(String key) {
            return null;
        }

        @Override
        public Map<String, List<Object>> getAttributeMap() {
            return null;
        }

        @Override
        public void setAttribute(String key, Object value) {}

        @Override
        public void setAttribute(String key, List<Object> values) {}

        @Override
        public void setAttributes(Map attrs) {}

        @Override
        public boolean isGuest() {
            return (false);
        }

        @Override
        public ISecurityContext getSecurityContext() {
            return (null);
        }

        @Override
        public void setSecurityContext(ISecurityContext context) {}

        @Override
        public EntityIdentifier getEntityIdentifier() {
            return null;
        }

        @Override
        public String getName() {
            return null;
        }
    }

    /**
     * The user has a layout with this id, or parts of one. A layout with nodes and without a row in
     * UP_USER_LAYOUT is damaged: reading it fails, and it must not be replaced.
     */
    private static final String LAYOUT_EXISTS =
            "(EXISTS (SELECT 1 FROM UP_USER_LAYOUT UUL "
                    + "WHERE UUL.USER_ID=UUP.USER_ID AND UUL.LAYOUT_ID=UUP.LAYOUT_ID) "
                    + "OR EXISTS (SELECT 1 FROM UP_LAYOUT_STRUCT ULS "
                    + "WHERE ULS.USER_ID=UUP.USER_ID AND ULS.LAYOUT_ID=UUP.LAYOUT_ID))";

    /**
     * Refuses to read the layout of another user, such as a fragment's owner, whose profile was
     * imported and whose layout wasn't yet. The system's layout in its place would make the users
     * of the fragment lose their changes to it.
     *
     * @param profile only its fname counts, as a profile that isn't stored has no id
     */
    protected void requireImportedLayout(IPerson owner, IUserProfile profile) {
        if (!jdbcOperations
                .queryForList(
                        "SELECT UUP.LAYOUT_ID FROM UP_USER_PROFILE UUP WHERE UUP.USER_ID=?"
                                + " AND UUP.PROFILE_FNAME=? AND UUP.LAYOUT_ID<>0 AND NOT "
                                + LAYOUT_EXISTS,
                        Integer.class,
                        owner.getID(),
                        profile.getProfileFname())
                .isEmpty()) {
            throw new PortalException(
                    "User '"
                            + owner.getUserName()
                            + "' has an imported profile and no layout. Import the user's layout");
        }
    }

    /**
     * Returns the current layout ID for the user and profile. A user has one layout for all
     * profiles, so if this one names none, the layout of another profile counts: uPortal 5 wrote
     * the ID only into the profile that saved first, and the first save of the other one replaced
     * the user's layout. If no profile of the user has a layout that exists, 0 is returned. The
     * import of a profile sets the field to 1 before the user's layout is imported, and the user
     * may have none.
     *
     * @param userId The userId for the profile
     * @param profileId The profileId for the profile
     * @return The layout_id field or 0 if it or the layout does not exist
     */
    private int getLayoutID(final int userId, final int profileId) {
        // The callback always returns an int (MOD-I225)
        return Objects.requireNonNull(
                jdbcOperations.execute(
                        (ConnectionCallback<Integer>)
                                con -> {
                                    String query =
                                            "SELECT UUP.LAYOUT_ID FROM UP_USER_PROFILE UUP WHERE UUP.USER_ID=? AND "
                                                    + LAYOUT_EXISTS
                                                    + " ORDER BY CASE WHEN UUP.PROFILE_ID=? THEN 0 ELSE 1 END, UUP.PROFILE_ID";

                                    int layoutId = 0;
                                    PreparedStatement pstmt = con.prepareStatement(query);

                                    logger.debug(
                                            "getLayoutID(userId={}, profileId={} ): {}",
                                            userId,
                                            profileId,
                                            query);

                                    pstmt.setInt(1, userId);
                                    pstmt.setInt(2, profileId);
                                    try {
                                        ResultSet rs = pstmt.executeQuery();
                                        if (rs.next()) {
                                            layoutId = rs.getInt(1);

                                            if (rs.wasNull()) {
                                                layoutId = 0;
                                            }
                                        }
                                    } finally {
                                        pstmt.close();
                                    }
                                    return layoutId;
                                }),
                "No LAYOUT_ID from UP_USER_PROFILE for user " + userId + ", profile " + profileId);
    }
}
