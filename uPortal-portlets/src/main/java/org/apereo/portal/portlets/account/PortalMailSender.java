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
package org.apereo.portal.portlets.account;

import java.net.InetAddress;
import java.net.UnknownHostException;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/**
 * Sends the portal's mail with the {@code org.apereo.portal.email.*} settings. The connection is
 * encrypted with the protocol {@code smtps}, or with {@code smtp} and STARTTLS. Both check that the
 * server's certificate is one that the JVM trusts, and is for the host.
 *
 * @since 6.0
 */
public class PortalMailSender extends JavaMailSenderImpl implements InitializingBean {

    private static final Logger log = LoggerFactory.getLogger(PortalMailSender.class);

    private boolean startTls;

    /** Whether to encrypt the connection with STARTTLS. No mail is sent if the server can't. */
    public void setStartTls(boolean startTls) {
        this.startTls = startTls;
    }

    @Override
    public void afterPropertiesSet() {
        setUsername(StringUtils.trimToNull(getUsername()));
        setPassword(StringUtils.isEmpty(getPassword()) ? null : getPassword());
        if ((getUsername() == null) != (getPassword() == null)) {
            throw new IllegalArgumentException(
                    "org.apereo.portal.email.username and org.apereo.portal.email.password have to"
                            + " be set together");
        }
        final boolean smtps = "smtps".equals(getProtocol());
        if (startTls) {
            if (smtps) {
                throw new IllegalArgumentException(
                        "org.apereo.portal.email.starttls is for the protocol smtp. smtps is"
                                + " encrypted without it");
            }
            getJavaMailProperties().setProperty("mail.smtp.starttls.enable", "true");
            // Or the mail is sent without TLS when the server doesn't offer it
            getJavaMailProperties().setProperty("mail.smtp.starttls.required", "true");
        }
        if (getUsername() != null && !smtps && !startTls && !isThisComputer(getHost())) {
            log.warn(
                    "The user name and password for the mail server {} are sent without encryption."
                            + " Set org.apereo.portal.email.starttls=true or"
                            + " org.apereo.portal.email.protocol=smtps",
                    getHost());
        }
    }

    private static boolean isThisComputer(String host) {
        try {
            return InetAddress.getByName(host).isLoopbackAddress();
        } catch (UnknownHostException e) {
            return false;
        }
    }
}
