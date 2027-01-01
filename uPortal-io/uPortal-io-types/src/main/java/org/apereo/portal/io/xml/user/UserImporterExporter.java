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
package org.apereo.portal.io.xml.user;

import com.google.common.base.Function;
import com.google.common.collect.ImmutableSet;
import com.google.common.collect.Lists;
import jakarta.annotation.Resource;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;
import org.apereo.portal.ICounterStore;
import org.apereo.portal.IUserIdentityStore;
import org.apereo.portal.InvalidInputException;
import org.apereo.portal.io.xml.AbstractJaxbDataHandler;
import org.apereo.portal.io.xml.IPortalData;
import org.apereo.portal.io.xml.IPortalDataType;
import org.apereo.portal.io.xml.PortalDataKey;
import org.apereo.portal.io.xml.SimpleStringPortalData;
import org.apereo.portal.jpa.BasePortalJpaDao;
import org.apereo.portal.layout.dlm.FragmentDefinition;
import org.apereo.portal.layout.dlm.IFragmentDefinitionDao;
import org.apereo.portal.persondir.ILocalAccountDao;
import org.apereo.portal.persondir.ILocalAccountPerson;
import org.apereo.portal.security.PersonFactory;
import org.apereo.portal.security.SystemPerson;
import org.apereo.portal.utils.SafeFilenameUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.support.DataAccessUtils;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** */
public class UserImporterExporter extends AbstractJaxbDataHandler<UserType> {

    private static final ImmutableSet<PortalDataKey> IMPORT_DATA_KEYS =
            ImmutableSet.of(UserPortalDataType.IMPORT_40_DATA_KEY);

    private JdbcOperations jdbcOperations;

    private UserPortalDataType userPortalDataType;
    private DataSource dataSource;
    private ILocalAccountDao localAccountDao;
    private ICounterStore counterStore;
    private IUserIdentityStore userIdentityStore;
    private IFragmentDefinitionDao fragmentDefinitionDao;

    @Autowired
    public void setFragmentDefinitionDao(IFragmentDefinitionDao fragmentDefinitionDao) {
        this.fragmentDefinitionDao = fragmentDefinitionDao;
    }

    @Autowired
    public void setUserPortalDataType(UserPortalDataType userPortalDataType) {
        this.userPortalDataType = userPortalDataType;
    }

    @Autowired
    public void setCounterStore(ICounterStore counterStore) {
        this.counterStore = counterStore;
    }

    @Autowired
    public void setUserIdentityStore(IUserIdentityStore userIdentityStore) {
        this.userIdentityStore = userIdentityStore;
    }

    @Resource(name = BasePortalJpaDao.PERSISTENCE_UNIT_NAME)
    public void setDataSource(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Autowired
    public void setLocalAccountDao(ILocalAccountDao localAccountDao) {
        this.localAccountDao = localAccountDao;
    }

    @Override
    public void afterPropertiesSet() throws Exception {
        super.afterPropertiesSet();

        this.jdbcOperations = new JdbcTemplate(dataSource);
    }

    @Override
    public Set<PortalDataKey> getImportDataKeys() {
        return IMPORT_DATA_KEYS;
    }

    @Override
    public IPortalDataType getPortalDataType() {
        return this.userPortalDataType;
    }

    @Override
    public Iterable<? extends IPortalData> getPortalData() {
        final List<String> userList =
                this.jdbcOperations.queryForList("SELECT USER_NAME FROM UP_USER", String.class);

        return Lists.transform(
                userList,
                (Function<String, IPortalData>)
                        userName -> new SimpleStringPortalData(userName, null, null));
    }

    /*
     * READ COMMITTED: the import updates the user's row and inserts it when the update matched
     * none. Under REPEATABLE READ, InnoDB (MariaDB, MySQL) locks the gap of UPU_USER_NAME where the
     * missing name would go. The inserts of two imports of new names in the same gap then wait for
     * each other, and one import fails with deadlock error 1213.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    @Override
    public void importData(UserType userType) {
        final String username = userType.getUsername();
        final Long nextStructId = getNextStructId(username);

        // Update or Insert
        final int rowsUpdated =
                this.jdbcOperations.update(
                        "UPDATE UP_USER \n"
                                + "SET USER_DFLT_LAY_ID=1, NEXT_STRUCT_ID=? \n"
                                + "WHERE USER_NAME = ?",
                        nextStructId,
                        username);

        if (rowsUpdated != 1) {
            final int userId = this.counterStore.getNextId("UP_USER");

            this.jdbcOperations.update(
                    "INSERT INTO UP_USER(USER_ID, USER_DFLT_LAY_ID, NEXT_STRUCT_ID, USER_NAME) \n"
                            + "VALUES(?, 1, ?, ?)",
                    userId,
                    nextStructId,
                    username);
        }

        ILocalAccountPerson account = this.localAccountDao.getPerson(username);
        final String password = userType.getPassword();
        final List<Attribute> attributes = userType.getAttributes();
        if (password == null && attributes.isEmpty()) {
            // No local account data, clean up the DB
            if (account != null) {
                this.localAccountDao.deleteAccount(account);
            }
        } else {
            // Create or Update local account info
            if (account == null) {
                account = this.localAccountDao.createPerson(username);
            }
            account.setPassword(password);
            final Calendar lastPasswordChange = userType.getLastPasswordChange();
            account.setLastPasswordChange(
                    lastPasswordChange != null ? lastPasswordChange.getTime() : null);

            // The file has all attributes of the account, as an export writes them
            final Map<String, List<String>> values = new LinkedHashMap<>();
            for (final Attribute attribute : attributes) {
                values.put(attribute.getName(), attribute.getValues());
            }
            account.setAttributes(values);

            this.localAccountDao.updateAccount(account);
        }
    }

    private Long getNextStructId(final String username) {

        final List<Long> maxStructIdResults =
                this.jdbcOperations.queryForList(
                        "SELECT MAX(UPLS.STRUCT_ID) AS MAX_STRUCT_ID "
                                + "FROM UP_USER UPU "
                                + "    LEFT JOIN UP_LAYOUT_STRUCT UPLS ON UPU.USER_ID = UPLS.USER_ID "
                                + "WHERE UPU.USER_NAME = ?",
                        Long.class,
                        username);
        final Long maxStructId = DataAccessUtils.singleResult(maxStructIdResults);

        if (maxStructId != null) {
            return maxStructId + 1;
        }

        return null;
    }

    @Override
    public UserType exportData(String userName) {

        final UserType userType = new ExternalUser();
        userType.setUsername(userName);

        final ILocalAccountPerson localAccountPerson = this.localAccountDao.getPerson(userName);
        if (localAccountPerson != null) {
            userType.setPassword(localAccountPerson.getPassword());

            final Date lastPasswordChange = localAccountPerson.getLastPasswordChange();
            if (lastPasswordChange != null) {
                final Calendar lastPasswordChangeCal = Calendar.getInstance();
                lastPasswordChangeCal.setTime(lastPasswordChange);
                userType.setLastPasswordChange(lastPasswordChangeCal);
            }

            final List<Attribute> externalAttributes = userType.getAttributes();
            for (final Map.Entry<String, List<Object>> attributeEntry :
                    localAccountPerson.getAttributes().entrySet()) {
                final String name = attributeEntry.getKey();
                final List<Object> values = attributeEntry.getValue();

                final Attribute externalAttribute = new Attribute();
                externalAttribute.setName(name);

                final List<String> externalValues = externalAttribute.getValues();
                for (final Object value : values) {
                    if (value != null) {
                        externalValues.add(value.toString());
                    } else {
                        externalValues.add(null);
                    }
                }

                externalAttributes.add(externalAttribute);
            }
            Collections.sort(externalAttributes, AttributeComparator.INSTANCE);
        }

        return userType;
    }

    @Override
    public String getFileName(UserType data) {
        return SafeFilenameUtils.makeSafeFilename(data.getUsername());
    }

    /**
     * Removes the user with everything that {@link IUserIdentityStore#removePortalUID} removes. The
     * portal doesn't work without its guests and its own user, and a fragment not without its
     * owner, so they stay.
     *
     * @param id the name, also in another case if the database finds the user then
     */
    @Transactional
    @Override
    public UserType deleteData(String id) {
        final Integer userId = this.userIdentityStore.getPortalUserId(id);
        if (isUser(SystemPerson.INSTANCE.getUserName(), id, userId)
                || PersonFactory.getGuestUsernames().stream()
                        .anyMatch(guest -> isUser(guest, id, userId))) {
            throw new InvalidInputException("The portal needs the user " + id);
        }
        for (final FragmentDefinition fragment : this.fragmentDefinitionDao.getAllFragments()) {
            if (isUser(fragment.getOwnerId(), id, userId)) {
                throw new InvalidInputException(
                        "The user " + id + " owns the fragment " + fragment.getName());
            }
        }
        final ILocalAccountPerson account = this.localAccountDao.getPerson(id);
        if (userId == null && account == null) {
            return null;
        }

        final String userName =
                userId != null
                        ? this.userIdentityStore.getPortalUserName(userId)
                        : account.getName();
        final UserType user = this.exportData(userName);
        try {
            this.userIdentityStore.removePortalUID(userName);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Can't remove the user " + userName, e);
        }
        return user;
    }

    /** Lets the database compare the names, because some find a name in another case. */
    private boolean isUser(String name, String id, Integer userId) {
        return name.equals(id)
                || userId != null && userId.equals(this.userIdentityStore.getPortalUserId(name));
    }
}
