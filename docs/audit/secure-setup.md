# Guide for a secure setup

The defaults of uPortal and uPortal-start suit a demo on one computer. This page lists the settings
to check before production. It has only settings that exist in the 6.0 code.

Put your values in `uPortal.properties` or `global.properties` in `portal.home`. They replace the
defaults in `portal.properties`, `security.properties` and `rdbm.properties`
(`uPortal-webapp/src/main/resources/properties`). In uPortal-start, edit `etc/portal`. Restart the
portal after a change.

## Secrets

Give each environment its own values. Keep them out of a public repository.

| Setting | Default | In production |
| --- | --- | --- |
| `org.apereo.portal.soffit.jwt.signatureKey` | Set in the code. Change it | A random Base64 key of at least 32 bytes |
| `org.apereo.portal.soffit.jwt.encryptionPassword` | `CHANGEME`. Change it | A long random value, the same in your soffits |
| `org.apereo.portal.portlets.passwordEncryptionKey` | `changeme`. Change it | A long random value |
| `uPortal.cacheManager.jgroups.tls.keystore_path`, `uPortal.cacheManager.jgroups.tls.keystore_password` | Empty | Needed only with the transport `jgroups`. A key for each cluster, in a file that only the portal can read |
| `hibernate.connection.username`, `hibernate.connection.password` | `sa`, empty | A database account of its own for the portal |
| `ldap.defaultLdapContext.password` | Empty | The password of an account that may only read |

`etc/portal/uPortal.properties` in uPortal-start has commands that make the first two values.

Put them in environment variables or in files outside of the configuration. [Passwords and keys of the
portal](../sysadmin/secrets.md) says how, and how to encrypt a value that has to stay in a properties file.

## Demo data and accounts

* `dataInit` and `portalInit` replace the whole database. Never run them on a production portal.
* Leave the demo accounts in `data/quickstart` out of production. Give `admin` (`data/base/user`) a
  password of your own, or remove the account.
* Delete Tomcat's `manager` and `host-manager` applications if you don't use them.

## Sign-in

| Setting | Default | In production |
| --- | --- | --- |
| `org.apereo.portal.security.provider.cas.CasAssertionSecurityContextFactory.enabled` | `false` | `true` if you use CAS. For SAML, see [REMOTE_USER](../implement/authentication/REMOTE_USER.md) |
| `cas.protocol`, `cas.server` | `http`, `localhost:8080` | `https` and your server |
| `org.apereo.portal.security.provider.SimpleSecurityContextFactory.enabled` | `false`, but `true` in uPortal-start | `false` if nobody signs in with a password stored in the portal |
| `org.apereo.portal.security.passwordHash` | `pbkdf2` | `pbkdf2` |
| `org.apereo.portal.portlets.account.resetTokenLifetime` | `PT1H` | One hour or less |
| `org.apereo.portal.services.Authentication.autoCreateUsers` | `true` | `true` makes a portal user at the first sign-in. Use `false` if you create them yourself |

Use your sign-on service in production. It is the place for multi-factor sign-in, password rules and
limits on attempts. uPortal has no multi-factor sign-in of its own.

If you use `REMOTE_USER`, let users reach Tomcat only through the web server that sets it.

## HTTPS and cookies

uPortal-start's Tomcat listens on plain HTTP. Put TLS on a proxy in front of it or on a Tomcat
connector. [Encrypted connections (TLS)](../sysadmin/tls.md) has an example, and what Java 21 and 25 do.

| Setting | Default | In production |
| --- | --- | --- |
| `portal.protocol`, `portal.server`, `portal.allServerNames` | `http`, `localhost:8080` | `https` and your names |
| `<secure>` under `session-config` in `web.xml` | `false` | `true` |
| `org.apereo.portal.portlet.container.services.PortletCookieServiceImpl.portalCookieAlwaysSecure` | `false` | `true`, the same as `<secure>` |
| `sec.hsts.enabled` | `false`, but Spring Security sends `Strict-Transport-Security` for a year and all subdomains on HTTPS | Check your subdomains before you use HTTPS. Set `true` to choose the values yourself, with `sec.hsts.maxage.seconds=0` to withdraw the header |

Behind a proxy, set `scheme`, `secure` and `proxyPort` on the Tomcat connector, or use Tomcat's
`RemoteIpValve`. Without it the access log has the address of the proxy.

## Browser headers and other sites

Spring Security already sends `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff` and
`Cache-Control` for portal pages. The `sec.*` settings in `security.properties` add more. The
`sec.anti.click.jacking.*` settings have no effect: no other page can show the portal in a frame.

| Setting | Default | In production |
| --- | --- | --- |
| `sec.referrer.policy.enabled` | `false` | `true` with a value for `sec.referrer.policy` |
| `sec.content.sec.policy.enabled` | `false` | Try it on a test portal first. Portlets with inline scripts can break |
| `cors.allowed.origins` | Empty | Only the origins that need it, with the protocol. Never `*` |

## Sessions

| Setting | Default | In production |
| --- | --- | --- |
| `session-timeout` in Tomcat's `conf/web.xml` | 30 minutes | Your policy |
| Permission `MAX_INACTIVE` of the owner `UP_SYSTEM` | Not set | Another time in seconds for a group, such as administrators |
| `org.apereo.portal.PortalSessionManager.unauthenticatedUserSessionTimeout` | `0`, the same as other sessions | A shorter time in seconds for guests |

## Permissions

Members of the group Portal Administrators have every right. Limit it to a few people and review it. The
permission `IMPERSONATE` of the owner `UP_USERS` lets its holder sign in as another user. Give it to few people.
Permissions Administration shows who has a permission.

## Statistics and logs

| Setting | Default | In production |
| --- | --- | --- |
| `events.analytics.log.level` | `NONE`, but `AUTHENTICATED` in uPortal-start | `NONE` unless you need the clicks of users |
| `org.apereo.portal.events.aggr.PortalEventPurgerImpl.purgeDelay` | `PT1H` | One hour or less |
| `org.apereo.portal.tincan-api.enabled` | `false` | `false` unless you send events to a learning record store |
| `logback.xml` | A new file each day, and old files stay | Add a `maxHistory`, or delete old files yourself |

Send the logs to a system that portal administrators can't change. [Personal
data](personal-data.md#logs) lists what each file has.

## Network

* Encrypt the connections to the database, Redis and the mail server. [Encrypted connections
  (TLS)](../sysadmin/tls.md#the-portal-to-other-systems) has the settings.
* Use `ldaps` in `ldap.defaultLdapContext.url`.
* Keep the ports of Redis, the database and Tomcat's shutdown port on a private network. The same
  goes for the port of JGroups (7800, or one of the 50 that follow if it is taken), which a server
  opens only with `org.apereo.portal.cache.cluster.transport=jgroups`.
* Allow outgoing connections only to the systems that the portal and its portlets use.

## Check the result

* `curl -sI https://portal.example.edu/uPortal/f/welcome/normal/render.uP` shows the headers and
  whether each cookie has `Secure` and `HttpOnly`.
* The demo accounts can't sign in.
* Each setting under [Secrets](#secrets) has a value of your own.
