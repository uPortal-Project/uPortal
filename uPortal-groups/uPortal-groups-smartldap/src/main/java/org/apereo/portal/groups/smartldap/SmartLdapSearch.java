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
package org.apereo.portal.groups.smartldap;

import java.io.IOException;
import java.util.List;
import javax.naming.NamingException;
import javax.naming.directory.DirContext;
import javax.naming.directory.SearchControls;
import javax.naming.ldap.Control;
import javax.naming.ldap.LdapContext;
import javax.naming.ldap.PagedResultsControl;
import javax.naming.ldap.PagedResultsResponseControl;
import org.apache.commons.lang3.ArrayUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ldap.SizeLimitExceededException;
import org.springframework.ldap.core.AttributesMapper;
import org.springframework.ldap.core.AttributesMapperCallbackHandler;
import org.springframework.ldap.core.ContextSource;
import org.springframework.ldap.core.DirContextProcessor;
import org.springframework.ldap.core.LdapTemplate;
import org.springframework.ldap.core.support.SingleContextSource;
import org.springframework.ldap.support.LdapUtils;

/**
 * Reads the groups that one search finds. A directory limits the entries of one answer, so the
 * search asks for pages.
 */
final class SmartLdapSearch {

    /** Active Directory gives at most 1000 entries in one answer. */
    private static final int PAGE_SIZE = 500;

    private static final Logger LOGGER = LoggerFactory.getLogger(SmartLdapSearch.class);

    private final ContextSource contextSource;
    private final String baseDn;
    private final String filter;
    private final AttributesMapper<Object> mapper;

    SmartLdapSearch(
            ContextSource contextSource,
            String baseDn,
            String filter,
            AttributesMapper<Object> mapper) {
        this.contextSource = contextSource;
        this.baseDn = baseDn;
        this.filter = filter;
        this.mapper = mapper;
    }

    /**
     * Reads all groups. If that doesn't work with pages, it asks for all at once. If the directory
     * then stops at its size limit, the result is the part that it gave, and the log says so.
     */
    List<Object> search() {
        final AttributesMapperCallbackHandler<Object> paged =
                new AttributesMapperCallbackHandler<>(mapper);
        try {
            readPages(paged);
            return paged.getList();
        } catch (org.springframework.ldap.NamingException | UnsupportedOperationException e) {
            LOGGER.info(
                    "Can't read the groups of '{}' in pages, so SmartLDAP asks for all at once: {}",
                    baseDn,
                    e.toString());
        }

        final AttributesMapperCallbackHandler<Object> atOnce =
                new AttributesMapperCallbackHandler<>(mapper);
        final LdapTemplate template = new LdapTemplate(contextSource);
        template.setIgnoreSizeLimitExceededException(false);
        try {
            template.search(baseDn, filter, searchControls(), atOnce);
            return atOnce.getList();
        } catch (SizeLimitExceededException e) {
            final List<Object> part =
                    paged.getList().size() > atOnce.getList().size()
                            ? paged.getList()
                            : atOnce.getList();
            LOGGER.warn(
                    "The directory stopped at its size limit after {} groups (base '{}', filter"
                            + " '{}'). SmartLDAP uses these, and the others are missing in the"
                            + " portal. Raise the size limit for the portal's user (in OpenLDAP"
                            + " with 'limits' and size.prtotal), or narrow the base or the"
                            + " filter.",
                    part.size(),
                    baseDn,
                    filter);
            return part;
        }
    }

    private void readPages(AttributesMapperCallbackHandler<Object> result) {
        final DirContext pooledOrNot = contextSource.getReadOnlyContext();
        try {
            final LdapContext context = unwrap(pooledOrNot);
            final Control[] before = context.getRequestControls();
            try {
                final LdapTemplate template = new LdapTemplate(new SingleContextSource(context));
                template.setIgnoreSizeLimitExceededException(false);
                final Pages pages = new Pages(context, before);
                do {
                    template.search(baseDn, filter, searchControls(), result, pages);
                } while (pages.cookie != null);
            } finally {
                // The next user of a pooled connection must not get pages
                context.setRequestControls(before);
            }
        } catch (NamingException e) {
            throw LdapUtils.convertLdapException(e);
        } finally {
            LdapUtils.closeContext(pooledOrNot);
        }
    }

    private static SearchControls searchControls() {
        final SearchControls controls = new SearchControls();
        controls.setSearchScope(SearchControls.SUBTREE_SCOPE);
        return controls;
    }

    /** A context of a pool refuses request controls, so use the one that it stands for. */
    private static LdapContext unwrap(DirContext context) {
        if (context instanceof org.springframework.ldap.pool.DelegatingLdapContext) {
            return ((org.springframework.ldap.pool.DelegatingLdapContext) context)
                    .getInnermostDelegateLdapContext();
        }
        if (context instanceof org.springframework.ldap.pool2.DelegatingLdapContext) {
            return ((org.springframework.ldap.pool2.DelegatingLdapContext) context)
                    .getInnermostDelegateLdapContext();
        }
        if (context instanceof LdapContext) {
            return (LdapContext) context;
        }
        throw new UnsupportedOperationException(context.getClass() + " has no request controls");
    }

    /** Asks for the next page, and notes where the one after it starts. */
    private static final class Pages implements DirContextProcessor {

        private final LdapContext context;
        private final Control[] otherControls;
        private byte[] cookie;

        private Pages(LdapContext context, Control[] otherControls) {
            this.context = context;
            this.otherControls = otherControls == null ? new Control[0] : otherControls;
        }

        @Override
        public void preProcess(DirContext ignored) throws NamingException {
            try {
                // Not critical: a directory that has no pages answers all at once
                context.setRequestControls(
                        ArrayUtils.add(
                                otherControls,
                                new PagedResultsControl(PAGE_SIZE, cookie, Control.NONCRITICAL)));
            } catch (IOException e) {
                throw new IllegalStateException(e); // The control is encoded in memory
            }
        }

        @Override
        public void postProcess(DirContext ignored) throws NamingException {
            cookie = null;
            final Control[] answer = context.getResponseControls();
            if (answer != null) {
                for (Control control : answer) {
                    if (control instanceof PagedResultsResponseControl) {
                        final byte[] next = ((PagedResultsResponseControl) control).getCookie();
                        cookie = next == null || next.length == 0 ? null : next;
                    }
                }
            }
        }
    }
}
