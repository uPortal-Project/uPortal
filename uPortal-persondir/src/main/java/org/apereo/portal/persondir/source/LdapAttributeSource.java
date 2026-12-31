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
package org.apereo.portal.persondir.source;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import javax.naming.NameClassPair;
import javax.naming.NamingException;
import javax.naming.directory.Attribute;
import javax.naming.directory.Attributes;
import javax.naming.directory.SearchControls;
import javax.naming.directory.SearchResult;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.ldap.core.AttributesMapper;
import org.springframework.ldap.core.ContextSource;
import org.springframework.ldap.core.LdapTemplate;
import org.springframework.ldap.filter.AndFilter;
import org.springframework.ldap.filter.BinaryLogicalFilter;
import org.springframework.ldap.filter.EqualsFilter;
import org.springframework.ldap.filter.LikeFilter;
import org.springframework.ldap.filter.OrFilter;

/**
 * People from an LDAP directory. docs/implement/user-attributes/ldap.md shows how to configure it.
 *
 * @since 6.0
 */
@SuppressFBWarnings(
        value = {"LDAP_INJECTION", "AT_STALE_THREAD_WRITE_OF_PRIMITIVE"},
        justification =
                "The filter encodes what somebody searches for, and the rest of it is a setting of"
                        + " the site. Spring sets the properties before it shares the bean")
public class LdapAttributeSource extends MappedAttributeSource implements InitializingBean {

    private static final AttributesMapper<Entry> ENTRY =
            attributes -> new Entry(null, valuesOf(attributes));

    private @Nullable LdapTemplate ldapTemplate;
    private String baseDN = "";
    private @Nullable String queryTemplate;
    private SearchControls searchControls = new SearchControls();
    private int pageSize = 500;
    private int maxSearchResults = 1000;

    public LdapAttributeSource() {
        searchControls.setSearchScope(SearchControls.SUBTREE_SCOPE);
        searchControls.setReturningObjFlag(false);
    }

    @Override
    public void afterPropertiesSet() {
        if (ldapTemplate == null) {
            throw new IllegalStateException("The LDAP source needs its contextSource");
        }
        final Set<String> wanted = getWantedAttributes();
        if (wanted != null) {
            // Some attributes, such as memberOf in OpenLDAP, only come if they are asked for
            searchControls.setReturningAttributes(wanted.toArray(new String[0]));
        }
    }

    @Override
    protected List<Entry> read(List<Criterion> criteria, @Nullable String username) {
        final String filter = filter(criteria);
        logger.debug("Looking in '{}' for {}", baseDN, filter);
        return template().search(baseDN, filter, searchControls, ENTRY);
    }

    @Override
    protected Answer readSome(List<Criterion> criteria, @Nullable String username) {
        final String filter = filter(criteria);
        logger.debug("Searching '{}' for {}", baseDN, filter);
        final List<Entry> entries = new ArrayList<>();
        final AtomicReference<PagedSearch> asked = new AtomicReference<>();
        template()
                .search(
                        context -> {
                            asked.set(
                                    new PagedSearch(
                                            context,
                                            baseDN,
                                            filter,
                                            searchControls,
                                            pageSize,
                                            maxSearchResults));
                            return asked.get();
                        },
                        (NameClassPair result) ->
                                entries.add(
                                        ENTRY.mapFromAttributes(
                                                ((SearchResult) result).getAttributes())));
        // Null if the template has ignored an error, such as a limit of the directory
        final PagedSearch search = asked.get();
        final boolean stopped = search == null || search.isStopped();
        if (stopped) {
            logger.info(
                    "The directory gives the account of the portal only {} of the people who match"
                            + " a search",
                    entries.size());
        } else if (search.isCut()) {
            logger.info(
                    "More people match a search than the maxSearchResults of the source, {}",
                    maxSearchResults);
        }
        return new Answer(entries, !stopped && !search.isCut());
    }

    private LdapTemplate template() {
        if (ldapTemplate == null) {
            throw new IllegalStateException("The LDAP source needs its contextSource");
        }
        return ldapTemplate;
    }

    private String filter(List<Criterion> criteria) {
        final BinaryLogicalFilter all =
                getQueryType() == QueryType.OR ? new OrFilter() : new AndFilter();
        for (final Criterion criterion : criteria) {
            final String value = criterion.value();
            all.append(
                    criterion.wildcards() && value.contains(WILDCARD)
                            ? new LikeFilter(criterion.name(), value)
                            : new EqualsFilter(criterion.name(), value));
        }
        return queryTemplate == null ? all.encode() : queryTemplate.replace("{0}", all.encode());
    }

    private static Map<String, List<Object>> valuesOf(Attributes attributes)
            throws NamingException {
        final Map<String, List<Object>> values = Entry.attributesInAnyCase();
        for (final Attribute attribute : Collections.list(attributes.getAll())) {
            values.put(attribute.getID(), new ArrayList<>(Collections.list(attribute.getAll())));
        }
        return values;
    }

    /** The connections to the directory. */
    public void setContextSource(ContextSource contextSource) {
        ldapTemplate = new LdapTemplate(contextSource);
    }

    /** In place of {@link #setContextSource(ContextSource)}. */
    public void setLdapTemplate(LdapTemplate ldapTemplate) {
        this.ldapTemplate = ldapTemplate;
    }

    /** Where the search begins, below the base of the {@link ContextSource}. */
    public void setBaseDN(@Nullable String baseDN) {
        this.baseDN = baseDN == null ? "" : baseDN;
    }

    /** A filter that has {0} in the place of the part for the person or the search. */
    public void setQueryTemplate(@Nullable String queryTemplate) {
        this.queryTemplate = queryTemplate;
    }

    /** The scope and the limits of a search. The default searches the whole subtree. */
    public void setSearchControls(SearchControls searchControls) {
        this.searchControls = searchControls;
    }

    /**
     * How many entries a search asks for at a time. The default is 500, and Active Directory allows
     * 1000. Zero asks for all at once.
     */
    public void setPageSize(int pageSize) {
        this.pageSize = pageSize;
    }

    /**
     * How many people a search reads. If more match, it finds these and says that there are more.
     * The default is 1000, and zero reads all.
     */
    public void setMaxSearchResults(int maxSearchResults) {
        this.maxSearchResults = maxSearchResults;
    }
}
