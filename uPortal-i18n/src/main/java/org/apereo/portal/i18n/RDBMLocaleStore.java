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
package org.apereo.portal.i18n;

import jakarta.annotation.Resource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.sql.DataSource;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.apereo.portal.jpa.BasePortalJpaDao;
import org.apereo.portal.security.IPerson;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

/** Database implementation of locale storage interface. */
@Repository("localeStore")
public class RDBMLocaleStore implements ILocaleStore {

    protected final Log logger = LogFactory.getLog(this.getClass());

    protected TransactionOperations transactionOperations;
    protected JdbcOperations jdbcOperations;
    private LocaleManagerFactory localeManagerFactory;

    @Autowired
    public void setPlatformTransactionManager(
            @Qualifier(BasePortalJpaDao.PERSISTENCE_UNIT_NAME)
                    PlatformTransactionManager platformTransactionManager) {
        final TransactionTemplate localeTransactionTemplate =
                new TransactionTemplate(platformTransactionManager);
        /*
         * A save locks the user's UP_USER row, then deletes the user's locales and inserts the
         * new ones. A second save of the same user waits for the lock and then has to see, and
         * delete, the rows the first one committed. READ COMMITTED gives that on every database,
         * whatever isolation it defaults to, as for the layout store.
         */
        localeTransactionTemplate.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.transactionOperations = localeTransactionTemplate;
    }

    @Resource(name = BasePortalJpaDao.PERSISTENCE_UNIT_NAME)
    public void setDataSource(DataSource dataSource) {
        this.jdbcOperations = new JdbcTemplate(dataSource);
    }

    @Autowired
    public void setLocaleManagerFactory(LocaleManagerFactory localeManagerFactory) {
        this.localeManagerFactory = localeManagerFactory;
    }

    @Override
    @Cacheable(
            key = "#person.ID",
            cacheNames = "org.apereo.portal.i18n.RDBMLocaleStore.userLocales")
    public Locale[] getUserLocales(final IPerson person) {
        return jdbcOperations.execute(
                new ConnectionCallback<Locale[]>() {
                    @Override
                    public Locale[] doInConnection(Connection con)
                            throws SQLException, DataAccessException {

                        final List<Locale> localeList = new ArrayList<Locale>();
                        final String query =
                                "SELECT * FROM UP_USER_LOCALE WHERE USER_ID=? ORDER BY PRIORITY, LOCALE";
                        final PreparedStatement pstmt = con.prepareStatement(query);
                        try {
                            pstmt.clearParameters();
                            pstmt.setInt(1, person.getID());
                            logger.debug(query);
                            final ResultSet rs = pstmt.executeQuery();
                            try {
                                while (rs.next()) {
                                    final String localeString = rs.getString("LOCALE");
                                    final Locale locale =
                                            localeManagerFactory.parseLocale(localeString);
                                    localeList.add(locale);
                                }
                            } finally {
                                rs.close();
                            }
                        } finally {
                            pstmt.close();
                        }

                        return localeList.toArray(new Locale[localeList.size()]);
                    }
                });
    }

    @Override
    @CachePut(key = "#person.ID", cacheNames = "org.apereo.portal.i18n.RDBMLocaleStore.userLocales")
    public Locale[] updateUserLocales(final IPerson person, final Locale[] locales) {
        this.transactionOperations.execute(
                new TransactionCallback<Object>() {
                    @Override
                    public Object doInTransaction(TransactionStatus status) {
                        return jdbcOperations.execute(
                                new ConnectionCallback<Object>() {
                                    @Override
                                    public Object doInConnection(Connection con)
                                            throws SQLException, DataAccessException {

                                        /*
                                         * Lock the user's row until the commit, so that two
                                         * saves of one user run one after the other and the
                                         * later one replaces the rows of the earlier one.
                                         * Without it both deleted, then both inserted: the
                                         * same locale twice violated the primary key, and two
                                         * different ones both stayed.
                                         */
                                        final String lock =
                                                "UPDATE UP_USER SET USER_DFLT_LAY_ID=USER_DFLT_LAY_ID"
                                                        + " WHERE USER_ID=?";
                                        PreparedStatement pstmt = con.prepareStatement(lock);
                                        try {
                                            pstmt.setInt(1, person.getID());
                                            logger.debug(lock);
                                            if (pstmt.executeUpdate() == 0) {
                                                // Such as a user deleted while signed in: the
                                                // save goes on, without the lock
                                                logger.warn(
                                                        "No UP_USER row for user id "
                                                                + person.getID()
                                                                + " to lock; saving the locales"
                                                                + " without the lock");
                                            }
                                        } finally {
                                            pstmt.close();
                                        }

                                        // Delete the existing list of locales
                                        final String delete =
                                                "DELETE FROM UP_USER_LOCALE WHERE USER_ID=?";
                                        pstmt = con.prepareStatement(delete);
                                        try {
                                            pstmt.clearParameters();
                                            pstmt.setInt(1, person.getID());
                                            logger.debug(delete);
                                            pstmt.executeUpdate();

                                        } finally {
                                            pstmt.close();
                                        }
                                        // Insert the new list of locales
                                        final String insert =
                                                "INSERT INTO UP_USER_LOCALE VALUES (?, ?, ?)";
                                        pstmt = con.prepareStatement(insert);
                                        try {
                                            for (int i = 0; i < locales.length; i++) {
                                                pstmt.clearParameters();
                                                pstmt.setInt(1, person.getID());
                                                pstmt.setString(2, locales[i].toString());
                                                pstmt.setInt(3, i);
                                                logger.debug(insert);
                                                pstmt.executeUpdate();
                                            }

                                        } finally {
                                            pstmt.close();
                                        }

                                        return null;
                                    }
                                });
                    }
                });
        return locales;
    }
}
