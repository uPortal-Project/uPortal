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
import java.io.IOException;
import java.util.NoSuchElementException;
import javax.naming.NamingEnumeration;
import javax.naming.NamingException;
import javax.naming.PartialResultException;
import javax.naming.SizeLimitExceededException;
import javax.naming.directory.DirContext;
import javax.naming.directory.SearchControls;
import javax.naming.directory.SearchResult;
import javax.naming.ldap.Control;
import javax.naming.ldap.LdapContext;
import javax.naming.ldap.PagedResultsControl;
import javax.naming.ldap.PagedResultsResponseControl;
import org.apache.commons.lang3.ArrayUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ldap.pool2.DelegatingLdapContext;

/**
 * The entries of a search, which come from the directory in pages. A directory limits the entries
 * of one answer (Active Directory to 1000), and pages get around that. One that has no pages
 * answers all at once.
 */
@SuppressFBWarnings(
        value = "LDAP_INJECTION",
        justification = "LdapAttributeSource encodes what somebody searches for")
final class PagedSearch implements NamingEnumeration<SearchResult> {

    private static final Logger logger = LoggerFactory.getLogger(PagedSearch.class);

    private final DirContext context;
    private final String base;
    private final String filter;
    private final SearchControls searchControls;
    private final int pageSize;
    private final int limit;

    /** Null if the connection has no controls, and then there are no pages. */
    private final @Nullable LdapContext controls;

    private final Control[] controlsBefore;
    private NamingEnumeration<SearchResult> page;
    private @Nullable PartialResultException partialResult;
    private int read;
    private boolean cut;
    private boolean stopped;

    /**
     * @param pageSize zero asks for all entries at once
     * @param limit how many entries to read, or zero for all
     */
    PagedSearch(
            DirContext context,
            String base,
            String filter,
            SearchControls searchControls,
            int pageSize,
            int limit)
            throws NamingException {
        this.context = context;
        this.base = base;
        this.filter = filter;
        this.searchControls = searchControls;
        this.pageSize = pageSize;
        this.limit = limit;
        // A connection of a pool refuses controls, and the one that it stands for takes them
        final DirContext connection =
                context instanceof DelegatingLdapContext pooled
                        ? pooled.getInnermostDelegateLdapContext()
                        : context;
        LdapContext withControls = null;
        Control[] before = null;
        if (pageSize > 0 && connection instanceof LdapContext ldapContext) {
            before = ldapContext.getRequestControls();
            try {
                ldapContext.setRequestControls(before);
                withControls = ldapContext;
            } catch (UnsupportedOperationException e) {
                // Such as one of the older pool, org.springframework.ldap.pool
                logger.debug("The connection {} can't ask for pages", ldapContext.getClass());
            }
        }
        this.controls = withControls;
        this.controlsBefore = before == null ? new Control[0] : before;
        boolean open = false;
        try {
            this.page = ask(null);
            open = true;
        } finally {
            if (!open) {
                resetControls();
            }
        }
    }

    private NamingEnumeration<SearchResult> ask(byte @Nullable [] cookie) throws NamingException {
        if (controls != null) {
            try {
                controls.setRequestControls(
                        ArrayUtils.add(
                                controlsBefore,
                                new PagedResultsControl(pageSize, cookie, Control.NONCRITICAL)));
            } catch (IOException e) {
                throw new IllegalStateException(e); // The control is encoded in memory
            }
        }
        return context.search(base, filter, searchControls);
    }

    /** Whether there are more entries than the limit. */
    boolean isCut() {
        return cut;
    }

    /** Whether the directory has stopped at a limit of its own. */
    boolean isStopped() {
        return stopped;
    }

    @Override
    public boolean hasMore() throws NamingException {
        while (!stopped) {
            try {
                if (page.hasMore()) {
                    cut = limit > 0 && read == limit;
                    return !cut;
                }
            } catch (PartialResultException e) {
                // A referral to another directory, after the entries of the page
                partialResult = e;
            } catch (SizeLimitExceededException e) {
                // The LdapTemplate would hide it, and nobody would know that people are missing
                stopped = true;
                return false;
            }
            final byte[] cookie = nextPage();
            if (cookie == null) {
                if (partialResult != null) {
                    throw partialResult; // The LdapTemplate knows if the site ignores it
                }
                return false;
            }
            page.close();
            page = ask(cookie);
        }
        return false;
    }

    private byte @Nullable [] nextPage() throws NamingException {
        final Control[] answer = controls == null ? null : controls.getResponseControls();
        if (answer != null) {
            for (final Control control : answer) {
                if (control instanceof PagedResultsResponseControl pages) {
                    final byte[] cookie = pages.getCookie();
                    return cookie == null || cookie.length == 0 ? null : cookie;
                }
            }
        }
        return null;
    }

    @Override
    public SearchResult next() throws NamingException {
        read++;
        return page.next();
    }

    @Override
    public void close() throws NamingException {
        try {
            page.close();
        } finally {
            resetControls();
        }
    }

    /** The next user of a connection that stays open must not get pages. */
    private void resetControls() throws NamingException {
        if (controls != null) {
            controls.setRequestControls(controlsBefore);
        }
    }

    @Override
    public boolean hasMoreElements() {
        try {
            return hasMore();
        } catch (NamingException e) {
            return false;
        }
    }

    @Override
    public SearchResult nextElement() {
        try {
            return next();
        } catch (NamingException e) {
            throw new NoSuchElementException(e);
        }
    }
}
