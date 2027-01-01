# `REMOTE_USER` Authentication

uPortal can authenticate users based on the value of `HttpServletRequest.getRemoteUser()`, which
will be non-null if the user has logged in _via_ some form of container-managed authentication.
uPortal can support a wide variety of authentication providers in this way, both commercial and open
source.  Some examples are [Shibboleth][]/SAML (using `mod_shib` in Apache HTTPD) and [CoSign][]
(using `mod_cosign` in Apache HTTPD).

## Note on `RemoteUserPersonManager`

:notebook: Beginning with uPortal 5.0.5, explicitly configuring `RemoteUserPersonManager` in Spring
is not required.  uPortal will automatically apply the behavior of `RemoteUserPersonManager`
whenever `RemoteUserSecurityContextFactory` is enabled.

## Shibboleth with Apache httpd

This setup has Apache httpd with `mod_shib` in front of Tomcat. uPortal-start's
[tests with Shibboleth](https://github.com/uPortal-Project/uPortal-start/blob/master/docs/shibboleth-tests.md)
use it. Replace the names with your own.

### 1. Connect httpd and Tomcat with AJP

uPortal reads the user from the connector, and not from a request header. `mod_proxy_ajp` sends the
user that way. With `mod_proxy_http` the user doesn't reach uPortal.

In httpd:

```apache
<Location /uPortal>
  AuthType shibboleth
  ShibRequestSetting requireSession 1
  Require shibboleth
</Location>

ProxyPass /Shibboleth.sso !
ProxyPass / ajp://127.0.0.1:8009/ secret=CHANGE-ME
```

Everybody has to sign in before httpd passes a request on to uPortal.

In Tomcat's `conf/server.xml`:

```xml
<Connector protocol="AJP/1.3" address="127.0.0.1" port="8009"
           secret="CHANGE-ME" tomcatAuthentication="false"
           allowedRequestAttributesPattern="Shib-.*|uid|displayName|mail|unscoped-affiliation" />
```

- `tomcatAuthentication="false"` makes Tomcat take the user from httpd.
- `allowedRequestAttributesPattern` has to match every attribute that `mod_shib` sends. Tomcat answers
  403 to a request with any other attribute.
- Open this port to httpd only. Whoever can use it can sign in as anybody. Close Tomcat's HTTP port to
  the outside too, or keep it for health checks inside your network.

### 2. Choose the user name

In `shibboleth2.xml`, `REMOTE_USER` lists the attributes that can be the user name, and the first one
that a person has counts. `attributePrefix` lets `mod_proxy_ajp` pass the attributes on.

```xml
<ApplicationDefaults entityID="https://portal.example.edu/shibboleth"
    REMOTE_USER="uid" attributePrefix="AJP_">
```

### 3. Set up uPortal

In `uPortal.properties`:

```properties
org.apereo.portal.security.provider.RemoteUserSecurityContextFactory.enabled=true
logout.redirect=/Shibboleth.sso/Logout?return=${portal.context}/
```

- `logout.redirect` ends the sessions of the service provider and the identity provider. Without it,
  a person who signs out is signed in again at the next visit.
- A person who has no account gets one at the first sign-in, unless
  `org.apereo.portal.services.Authentication.autoCreateUsers` is `false`.

### 4. Use the attributes

Attributes of the identity provider become person attributes when you map them. Add a file such as
`shibbolethContext.xml` to `properties/contextOverrides`. An entry's key is the `id` in the service
provider's `attribute-map.xml`, and its value is the name of the person attribute.

```xml
<bean id="requestAttributeSourceFilter" class="org.apereo.portal.persondir.support.RequestAttributeSourceFilter">
    <property name="additionalDescriptors" ref="requestAdditionalDescriptors" />
    <property name="usernameAttribute" value="remoteUser" />
    <property name="remoteUserAttribute" value="remoteUser" />
    <property name="serverNameAttribute" value="serverName" />
    <property name="processingPosition" value="BOTH" />
    <property name="headerAttributeMapping">
        <map><entry key="User-Agent" value="agentDevice" /></map>
    </property>
    <property name="requestAttributeMapping">
        <map>
            <entry key="displayName" value="displayName" />
            <entry key="mail" value="mail" />
            <entry key="unscoped-affiliation" value="eduPersonAffiliation" />
        </map>
    </property>
</bean>
```

This replaces uPortal's own bean, so keep the other properties. PAGS groups can use the attributes. An
attribute that another source has too, such as a local account or LDAP, keeps the value of that source.
Don't use `headerAttributeMapping` for them, because a browser can send any header.

uPortal reads the attributes in `requestAttributeMapping` as UTF-8. It doesn't do this for the user name
itself, so choose an attribute with ASCII values for `REMOTE_USER`.

[Shibboleth]:https://www.shibboleth.net/
[CoSign]:http://weblogin.org/
