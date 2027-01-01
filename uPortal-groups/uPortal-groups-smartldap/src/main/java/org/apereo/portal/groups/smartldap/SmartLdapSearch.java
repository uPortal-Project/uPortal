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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.naming.CommunicationException;
import javax.naming.NameNotFoundException;
import javax.naming.NamingEnumeration;
import javax.naming.NamingException;
import javax.naming.ServiceUnavailableException;
import javax.naming.SizeLimitExceededException;
import javax.naming.directory.Attribute;
import javax.naming.directory.Attributes;
import javax.naming.directory.BasicAttribute;
import javax.naming.directory.DirContext;
import javax.naming.directory.SearchControls;
import javax.naming.directory.SearchResult;
import javax.naming.ldap.Control;
import javax.naming.ldap.LdapContext;
import javax.naming.ldap.LdapName;
import javax.naming.ldap.PagedResultsControl;
import javax.naming.ldap.PagedResultsResponseControl;
import org.apache.commons.lang3.ArrayUtils;
import org.springframework.ldap.core.ContextSource;
import org.springframework.ldap.core.DirContextAdapter;
import org.springframework.ldap.pool2.DelegatingLdapContext;
import org.springframework.ldap.support.LdapUtils;

/**
 * Reads all groups that one search finds, however many there are and however many members they
 * have.
 *
 * <p>A directory limits the entries of one answer, so the search asks for pages. Active Directory
 * also limits the values of one attribute. It names the attribute <code>member;range=0-1499</code>
 * then, and the rest has to be asked for. An answer that is still not complete is an error: a
 * missing group would look like a group that the directory doesn't have.
 */
@SuppressFBWarnings(
        value = "LDAP_INJECTION",
        justification =
                "The base and the filter are settings of the site or DNs of the directory, and the"
                        + " store encodes what else goes into a filter")
final class SmartLdapSearch {

    /** Active Directory has the DN of an entry in this attribute, and other directories don't. */
    private static final String DN_ATTRIBUTE = "distinguishedName";

    private static final Pattern RANGE =
            Pattern.compile("(.+);range=(\\d+)-(\\d+|\\*)", Pattern.CASE_INSENSITIVE);

    /** Turns the entry of a group into what the caller wants. */
    interface EntryMapper {
        Object map(DirContextAdapter entry) throws NamingException;
    }

    private interface Cleanup extends AutoCloseable {
        @Override
        void close() throws NamingException;
    }

    private final ContextSource contextSource;
    private final int pageSize;
    private int read;

    /**
     * @param pageSize how many entries to ask for at a time; zero or less asks for all at once
     */
    SmartLdapSearch(ContextSource contextSource, int pageSize) {
        this.contextSource = contextSource;
        this.pageSize = pageSize;
    }

    List<Object> search(String baseDn, String filter, EntryMapper mapper) {
        final DirContext pooledOrNot = contextSource.getReadOnlyContext();
        final DirContext context = unwrap(pooledOrNot);
        try {
            // All pages first: another request in between takes the place of the answer that says
            // where the next page starts, and the groups after it would be missing
            return map(context, readAll(context, baseDn, filter), mapper);
        } catch (SizeLimitExceededException e) {
            throw new IllegalStateException(
                    "The directory stopped at its size limit after "
                            + read
                            + " groups (base '"
                            + baseDn
                            + "', filter '"
                            + filter
                            + "'), so SmartLDAP doesn't use them. Raise the size limit for the"
                            + " portal's user, in OpenLDAP with 'limits' and size.prtotal, or"
                            + " narrow the base or the filter.",
                    e);
        } catch (NameNotFoundException e) {
            throw missingBase(baseDn, e);
        } catch (IOException e) {
            throw new IllegalStateException(e); // the control is encoded in memory
        } catch (NamingException e) {
            noticeIfBroken(context, e);
            throw LdapUtils.convertLdapException(e);
        } finally {
            LdapUtils.closeContext(pooledOrNot);
        }
    }

    /** The DNs of the entries that match: none, one, or two when there are more than one. */
    List<String> findDns(String baseDn, String filter) {
        final SearchControls controls = new SearchControls();
        controls.setSearchScope(SearchControls.SUBTREE_SCOPE);
        controls.setReturningAttributes(new String[] {"1.1"}); // no attributes
        final DirContext context = contextSource.getReadOnlyContext();
        try {
            final List<String> dns = new ArrayList<>();
            final NamingEnumeration<SearchResult> answer = context.search(baseDn, filter, controls);
            try {
                while (dns.size() < 2 && answer.hasMore()) {
                    dns.add(answer.next().getNameInNamespace());
                }
            } finally {
                answer.close();
            }
            return dns;
        } catch (NameNotFoundException e) {
            throw missingBase(baseDn, e);
        } catch (NamingException e) {
            throw LdapUtils.convertLdapException(e);
        } finally {
            LdapUtils.closeContext(context);
        }
    }

    private static IllegalStateException missingBase(String baseDn, NameNotFoundException e) {
        return new IllegalStateException(
                "The directory has no entry '"
                        + baseDn
                        + "' where SmartLDAP should search. It is relative to the base of the"
                        + " connection (ldap.defaultLdapContext.baseDn), so leave that part out: "
                        + e.getMessage(),
                e);
    }

    /**
     * The pool only sees errors of calls to the context, and reading an answer isn't one. Another
     * call shows it that the connection is broken, so it doesn't give it to anybody else.
     */
    private static void noticeIfBroken(DirContext context, NamingException failure) {
        if (failure instanceof CommunicationException
                || failure instanceof ServiceUnavailableException) {
            try {
                context.getAttributes("", new String[] {"1.1"});
            } catch (NamingException e) {
                failure.addSuppressed(e);
            }
        }
    }

    /** A context of a pool refuses request controls, so use the one that it stands for. */
    private static DirContext unwrap(DirContext context) {
        return context instanceof DelegatingLdapContext
                ? ((DelegatingLdapContext) context).getInnermostDelegateLdapContext()
                : context;
    }

    private List<SearchResult> readAll(DirContext context, String baseDn, String filter)
            throws NamingException, IOException {
        if (pageSize > 0 && context instanceof LdapContext) {
            try {
                return readPages((LdapContext) context, baseDn, filter);
            } catch (UnsupportedOperationException e) {
                // A context of the older pool, org.springframework.ldap.pool, refuses controls
            }
        }
        return readPage(context, baseDn, filter);
    }

    private List<SearchResult> readPages(LdapContext context, String baseDn, String filter)
            throws NamingException, IOException {
        final Control[] before = context.getRequestControls();
        // The next user of a pooled connection must not get pages. As a resource, this doesn't hide
        // the error of a search if it fails too.
        try (Cleanup ignored = () -> context.setRequestControls(before)) {
            final List<SearchResult> result = new ArrayList<>();
            byte[] cookie = null;
            do {
                // Not critical: a directory that has no pages answers all at once
                context.setRequestControls(
                        ArrayUtils.add(
                                before == null ? new Control[0] : before,
                                new PagedResultsControl(pageSize, cookie, Control.NONCRITICAL)));
                result.addAll(readPage(context, baseDn, filter));
                cookie = nextPage(context.getResponseControls());
            } while (cookie != null);
            return result;
        }
    }

    private static byte[] nextPage(Control[] controls) {
        if (controls != null) {
            for (final Control control : controls) {
                if (control instanceof PagedResultsResponseControl) {
                    final byte[] cookie = ((PagedResultsResponseControl) control).getCookie();
                    return cookie == null || cookie.length == 0 ? null : cookie;
                }
            }
        }
        return null;
    }

    private List<SearchResult> readPage(DirContext context, String baseDn, String filter)
            throws NamingException {
        final SearchControls controls = new SearchControls();
        controls.setSearchScope(SearchControls.SUBTREE_SCOPE);
        final List<SearchResult> entries = new ArrayList<>();
        final NamingEnumeration<SearchResult> answer = context.search(baseDn, filter, controls);
        try (Cleanup ignored = answer::close) {
            while (answer.hasMore()) {
                entries.add(answer.next());
                read++;
            }
        }

        return entries;
    }

    private static List<Object> map(
            DirContext context, List<SearchResult> entries, EntryMapper mapper)
            throws NamingException {
        final LdapName base = new LdapName(context.getNameInNamespace());
        final List<Object> result = new ArrayList<>(entries.size());
        for (final SearchResult entry : entries) {
            final LdapName dn = new LdapName(entry.getNameInNamespace());
            final LdapName relativeDn =
                    dn.startsWith(base) ? (LdapName) dn.getSuffix(base.size()) : dn;
            final Attributes attributes = entry.getAttributes();
            readRanges(context, relativeDn, attributes);
            if (attributes.get(DN_ATTRIBUTE) == null) {
                attributes.put(DN_ATTRIBUTE, entry.getNameInNamespace());
            }
            result.add(mapper.map(new DirContextAdapter(attributes, relativeDn, base)));
        }
        return result;
    }

    /** Replaces each attribute that came with a range by one with all values. */
    private static void readRanges(DirContext context, LdapName dn, Attributes attributes)
            throws NamingException {
        for (final String id : Collections.list(attributes.getIDs())) {
            final Matcher first = RANGE.matcher(id);
            if (!first.matches()) {
                continue;
            }
            final String name = first.group(1);
            final Attribute all = new BasicAttribute(name, true);
            Attribute part = attributes.remove(id);
            Matcher range = first;
            addAll(all, part);
            while (!"*".equals(range.group(3))) {
                final long next = Long.parseLong(range.group(3)) + 1;
                part = null;
                final Attributes more =
                        context.getAttributes(dn, new String[] {name + ";range=" + next + "-*"});
                for (final String moreId : Collections.list(more.getIDs())) {
                    range = RANGE.matcher(moreId);
                    if (range.matches()
                            && range.group(1).equalsIgnoreCase(name)
                            && Long.parseLong(range.group(2)) == next) {
                        part = more.get(moreId);
                        break;
                    }
                }
                if (part == null) {
                    throw new NamingException(
                            "No answer for the values of " + name + " from " + next + " of " + dn);
                }
                addAll(all, part);
            }
            attributes.put(all);
        }
    }

    private static void addAll(Attribute target, Attribute source) throws NamingException {
        final NamingEnumeration<?> values = source.getAll();
        while (values.hasMore()) {
            target.add(values.next());
        }
    }
}
