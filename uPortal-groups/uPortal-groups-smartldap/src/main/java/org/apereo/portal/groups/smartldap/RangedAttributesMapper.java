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

import java.util.Collections;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.naming.NamingEnumeration;
import javax.naming.NamingException;
import javax.naming.directory.Attribute;
import javax.naming.directory.Attributes;
import javax.naming.directory.BasicAttribute;
import javax.naming.directory.DirContext;
import javax.naming.ldap.LdapName;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ldap.core.AttributesMapper;
import org.springframework.ldap.core.ContextSource;
import org.springframework.ldap.core.LdapTemplate;

/**
 * Gives another mapper all values of an attribute. Active Directory gives at most 1500 members in
 * one answer. It then names the attribute <code>member;range=0-1499</code>, and the rest has to be
 * asked for.
 */
final class RangedAttributesMapper implements AttributesMapper<Object> {

    /** Active Directory has the DN of each entry in this attribute. */
    private static final String DN_ATTRIBUTE = "distinguishedName";

    private static final Pattern RANGE =
            Pattern.compile("(.+);range=(\\d+)-(\\d+|\\*)", Pattern.CASE_INSENSITIVE);

    private static final Logger LOGGER = LoggerFactory.getLogger(RangedAttributesMapper.class);

    private final AttributesMapper<?> mapper;
    private final ContextSource contextSource;

    RangedAttributesMapper(AttributesMapper<?> mapper, ContextSource contextSource) {
        this.mapper = mapper;
        this.contextSource = contextSource;
    }

    @Override
    public Object mapFromAttributes(Attributes attributes) throws NamingException {
        for (String id : Collections.list(attributes.getIDs())) {
            final Matcher range = RANGE.matcher(id);
            if (range.matches()) {
                final Attribute all = new BasicAttribute(range.group(1), true);
                addAll(all, attributes.remove(id));
                if (!"*".equals(range.group(3))) {
                    readRest(attributes.get(DN_ATTRIBUTE), all);
                }
                attributes.put(all);
            }
        }
        return mapper.mapFromAttributes(attributes);
    }

    /** Uses another connection, because the search still reads from its own. */
    private void readRest(Attribute dn, Attribute all) throws NamingException {
        try {
            if (dn == null) {
                throw new NamingException("The group has no " + DN_ATTRIBUTE);
            }
            final LdapName name = new LdapName((String) dn.get());
            new LdapTemplate(contextSource)
                    .executeReadOnly(
                            context -> {
                                readRest(context, name, all);
                                return null;
                            });
        } catch (NamingException | org.springframework.ldap.NamingException e) {
            LOGGER.warn(
                    "SmartLDAP has only the first {} values of '{}' of the group '{}', because the"
                            + " directory didn't give the rest: {}",
                    all.size(),
                    all.getID(),
                    dn == null ? null : dn.get(),
                    e.toString());
        }
    }

    private static void readRest(DirContext context, LdapName dn, Attribute all)
            throws NamingException {
        final LdapName base = new LdapName(context.getNameInNamespace());
        final LdapName relativeDn = dn.startsWith(base) ? (LdapName) dn.getSuffix(base.size()) : dn;
        String last;
        do {
            // All values up to here came in ranges without a gap
            final int next = all.size();
            final Attributes more =
                    context.getAttributes(
                            relativeDn, new String[] {all.getID() + ";range=" + next + "-*"});
            last = null;
            for (String id : Collections.list(more.getIDs())) {
                final Matcher range = RANGE.matcher(id);
                if (range.matches()
                        && range.group(1).equalsIgnoreCase(all.getID())
                        && range.group(2).equals(String.valueOf(next))) {
                    addAll(all, more.get(id));
                    last = range.group(3);
                }
            }
            if (last == null || all.size() == next) {
                throw new NamingException("No answer for the values from " + next);
            }
        } while (!"*".equals(last));
    }

    private static void addAll(Attribute target, Attribute source) throws NamingException {
        final NamingEnumeration<?> values = source.getAll();
        while (values.hasMore()) {
            target.add(values.next());
        }
    }
}
