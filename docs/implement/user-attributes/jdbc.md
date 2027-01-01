# JDBC User Attribute Sources

Define a bean for each query in a Spring XML file in
`overlays/uPortal/src/main/resources/properties/contextOverrides/`. The portal finds it, caches its answers and
merges them with those of the other sources.

## A row for each person

The portal puts the condition for a person or a search in the place of `{0}`.

```xml
<bean id="hrAttributeSource" class="org.apereo.portal.persondir.source.JdbcAttributeSource">
    <constructor-arg ref="PersonDB" />
    <constructor-arg value="SELECT NETID, FIRST_NAME, LAST_NAME, EMAIL FROM PERSON_DIRECTORY_VIEW WHERE {0}" />
    <!-- What the portal can search by: its name, and the column -->
    <property name="queryAttributeMapping">
        <map>
            <entry key="username" value="NETID" />
            <entry key="givenName" value="FIRST_NAME" />
            <entry key="sn" value="LAST_NAME" />
        </map>
    </property>
    <!-- What the portal takes: the column, and one or more names -->
    <property name="resultAttributeMapping">
        <map>
            <entry key="NETID">
                <set>
                    <value>username</value>
                    <value>uid</value>
                    <value>user.login.id</value>
                </set>
            </entry>
            <entry key="FIRST_NAME" value="givenName" />
            <entry key="LAST_NAME" value="sn" />
            <entry key="EMAIL" value="mail" />
        </map>
    </property>
</bean>
```

## A row for each attribute

For a table with a column for the name of an attribute and one for its value, use
`NameValueJdbcAttributeSource`. An attribute with several rows has several values.

```xml
<bean id="detailsAttributeSource" class="org.apereo.portal.persondir.source.NameValueJdbcAttributeSource">
    <constructor-arg ref="PersonDB" />
    <constructor-arg value="SELECT ATTR_NAME, ATTR_VALUE FROM PERSON_DETAILS WHERE {0}" />
    <property name="nameValueColumnMappings">
        <map><entry key="ATTR_NAME" value="ATTR_VALUE" /></map>
    </property>
    <property name="queryAttributeMapping">
        <map><entry key="username" value="NETID" /></map>
    </property>
</bean>
```

## Any case

To find `Amy` for `amy`, compare the column in lower case:

```xml
<property name="caseInsensitiveQueryAttributesAsCollection"><list><value>username</value></list></property>
<property name="caseInsensitiveDataAttributesAsCollection"><list><value>NETID</value></list></property>
```

The properties `queryType`, `unmappedUsernameAttribute` and `order` work as for an [LDAP source](ldap.md). If your
configuration is from uPortal 5, see [Move your user attribute sources to
6.0](../../MOVE-ATTRIBUTE-SOURCES.md).
