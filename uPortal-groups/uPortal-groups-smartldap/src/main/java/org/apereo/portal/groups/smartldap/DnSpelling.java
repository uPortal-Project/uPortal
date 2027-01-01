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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.naming.InvalidNameException;
import javax.naming.NamingEnumeration;
import javax.naming.NamingException;
import javax.naming.directory.Attribute;
import javax.naming.ldap.LdapName;
import javax.naming.ldap.Rdn;
import org.apache.commons.lang3.StringUtils;

/**
 * Gives every spelling of a DN the same text. Directories compare most names without regard to case
 * and to extra spaces, and a group's DN in <code>memberOf</code> or <code>member</code> can be
 * spelled in another way than in the group's own entry.
 */
@SuppressFBWarnings(
        value = "LDAP_INJECTION",
        justification = "The DN is only compared with others, and no search uses it")
final class DnSpelling {

    private static final Pattern FIRST_WORD = Pattern.compile("^[^=]+= *([\\p{L}\\p{N}]+)");

    private DnSpelling() {}

    /**
     * Whether a DN has the other one in it, in any spelling. Most members of a group are somewhere
     * else, and parsing the DN of each takes long, so the first word of the base sorts them out. A
     * backslash can hide that word.
     */
    static Predicate<String> contains(String baseDn) {
        final String base = normalize(baseDn);
        final Matcher firstWord = FIRST_WORD.matcher(base);
        final String word = firstWord.find() ? firstWord.group(1) : "";
        return dn ->
                dn.contains(baseDn)
                        || (dn.indexOf('\\') >= 0 || StringUtils.containsIgnoreCase(dn, word))
                                && normalize(dn).contains(base);
    }

    /** One spelling for the DN, or the value as it is when it isn't a DN. */
    static String normalize(String value) {
        final String dn = normalizeDn(value);
        return dn != null ? dn : value;
    }

    /** One spelling for the DN, or null when the value isn't a DN. */
    static String normalizeDn(String value) {
        if (value.indexOf('=') < 0) {
            return null;
        }
        try {
            final List<Rdn> rdns = new LdapName(value).getRdns();
            final StringBuilder result = new StringBuilder(value.length());
            // LdapName counts from the right
            for (int i = rdns.size() - 1; i >= 0; i--) {
                result.append(normalize(rdns.get(i)));
                if (i > 0) {
                    result.append(',');
                }
            }
            return result.toString();
        } catch (InvalidNameException e) {
            return null;
        }
    }

    private static String normalize(Rdn rdn) {
        if (rdn.size() == 1) {
            return normalize(rdn.getType(), rdn.getValue());
        }
        // cn=a+uid=b is the same as uid=b+cn=a
        final Map<String, String> parts = new TreeMap<>();
        try {
            final NamingEnumeration<? extends Attribute> attributes = rdn.toAttributes().getAll();
            while (attributes.hasMore()) {
                final Attribute attribute = attributes.next();
                parts.put(
                        attribute.getID().toLowerCase(Locale.ROOT),
                        normalize(attribute.getID(), attribute.get()));
            }
        } catch (NamingException e) {
            throw new IllegalStateException(e); // the attributes are in memory
        }
        return parts.values().stream().collect(Collectors.joining("+"));
    }

    private static String normalize(String type, Object value) {
        final Object comparable =
                value instanceof String
                        ? StringUtils.normalizeSpace((String) value).toLowerCase(Locale.ROOT)
                        : value;
        return type.toLowerCase(Locale.ROOT) + '=' + Rdn.escapeValue(comparable);
    }
}
