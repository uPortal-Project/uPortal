# LDAP User Attribute Sources

uPortal is capable of retrieving user attributes from an LDAP source. To configure this behavior, you'll need to do the following.

## Step 1:  Configure Ldap Settings

Define your LDAP connection settings in `uPortal.properties` or `global.properties`.

```properties
# LDAP server connection settings (optional)
# NOTE:  ldap.defaultLdapContext.user must be a fully-qualified DN
ldap.defaultLdapContext.url=
ldap.defaultLdapContext.baseDn=
ldap.defaultLdapContext.user=
ldap.defaultLdapContext.password=
# How long to wait for a connection, and for each answer, in milliseconds (0 is no limit)
#ldap.defaultLdapContext.connectTimeout=3000
#ldap.defaultLdapContext.readTimeout=5000
```

Use an address that starts with `ldaps://`, so that the password of the portal's user is encrypted. The Java that
runs Tomcat must trust the certificate of the directory. A new Active Directory on Windows Server 2025 refuses
`ldap://` with a password, and `portal.log` then has this error:

```text
[LDAP: error code 8 - 00002028: LdapErr: ... The server requires binds to turn on integrity checking if SSL\TLS are not already active on the connection
```

## Step 2:  Add an LDAP Attribute source

Define a bean of the class `LdapAttributeSource` in a Spring XML configuration file
within the `overlays/uPortal/src/main/resources/properties/contextOverrides/` directory.

```xml
<bean id="uPortalLdapAttributeSource" class="org.apereo.portal.persondir.source.LdapAttributeSource">
    <property name="contextSource" ref="defaultLdapContext" />

    <!--
     | Enter all keys that you want users to search with in the Directory Search portlet or portal
     | search capability. This should contain values from list directoryQueryAttributes in
     | properties/contexts/userContext.xml.  (Key is internal name, value is ldap attribute name.)
    -->
    <property name="queryAttributeMapping">
        <map>
            <entry key="username" value="uid" /><!-- should match the uid attribute in your directory;  e.g. sAMAccountName for Active Directory. -->
            <entry key="cn"  value="cn" />
            <entry key="givenName" value="givenName"/>
            <entry key="sn" value="sn" />
            <entry key="mail" value="mail" />
        </map>
    </property>
    <property name="queryType" value="OR"/>
    <!-- key is ldap attribute name, values are internal names. -->
    <property name="resultAttributeMapping">
        <map>
            <entry key="uid">
                <set>
                    <value>uid</value>
                    <value>username</value> <!-- UP-4185 populate username in case user hasn't logged in yet -->
                    <value>user.login.id</value>  <!-- UP-4177 LDAP needs to fill in user.login.id -->
                </set>
            </entry>
            <entry key="eduPersonAffiliation">
                <value>eduPersonAffiliation</value>
            </entry>
            <entry key="eduPersonPrimaryAffiliation">
                <value>eduPersonPrimaryAffiliation</value>
            </entry>
            <entry key="eduPersonNickname">
                <set>
                    <value>eduPersonNickname</value>
                    <value>user.name.nickName</value>
                </set>
            </entry>
            <entry key="eduPersonOrgDN">
                <set>
                    <value>eduPersonOrgDN</value>
                    <value>user.employer</value>
                </set>
            </entry>
            <entry key="eduPersonOrgUnitDN">
                <set>
                    <value>eduPersonOrgUnitDN</value>
                    <value>user.department</value>
                </set>
            </entry>
            <entry key="eduPersonPrincipalName">
                <value>eduPersonPrincipalName</value>
            </entry>
            <entry key="c">
                <value>c</value>
            </entry>
            <entry key="cn">
                <value>cn</value>
            </entry>
            <entry key="description">
                <value>description</value>
            </entry>
            <entry key="displayName">
                <value>displayName</value>
            </entry>
            <entry key="givenName">
                <set>
                    <value>givenName</value>
                    <value>user.name.given</value>
                </set>
            </entry>
            <entry key="homePhone">
                <value>homePhone</value>
            </entry>
            <entry key="jpegPhoto">
                <value>jpegPhoto</value>
            </entry>
            <entry key="l">
                <value>l</value>
            </entry>
            <entry key="mail">
                <set>
                    <value>mail</value>
                    <value>user.home-info.online.email</value>
                </set>
            </entry>
            <entry key="o">
                <value>o</value>
            </entry>
            <entry key="ou">
                <value>ou</value>
            </entry>
            <entry key="postalAddress">
                <value>postalAddress</value>
            </entry>
            <entry key="postalCode">
                <value>postalCode</value>
            </entry>
            <entry key="sn">
                <set>
                    <value>sn</value>
                    <value>user.name.family</value>
                </set>
            </entry>
            <entry key="street">
                <value>street</value>
            </entry>
            <entry key="telephoneNumber">
                <value>telephoneNumber</value>
            </entry>
        </map>
    </property>
</bean>
```

Further properties:

| Property | Meaning |
| --- | --- |
| `baseDN` | Where the people are, below the `baseDn` of the connection |
| `queryTemplate` | A filter around the one of the portal, which goes in for `{0}`, such as `(&amp;(objectClass=user){0})` |
| `unmappedUsernameAttribute` | The attribute of the directory with the user name of somebody whom a search has found |
| `order` | If two sources have the same attribute, the one with the lower number decides its value. The default is 0 |
| `pageSize` | How many people a search asks for at a time. The default is 500 |
| `maxSearchResults` | How many people a search reads. The default is 1000, and 0 reads all |

If your configuration is from uPortal 5, see [Move your user attribute sources to
6.0](../../MOVE-ATTRIBUTE-SOURCES.md).
