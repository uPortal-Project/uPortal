# Move your user attribute sources to 6.0

uPortal 6.0 reads the attributes of people with classes of its own. The library Person Directory, which 5.17
used for this, is archived by its maintainers and isn't part of 6.0. **Most sites with an LDAP or a database
source don't have to change anything for the upgrade.** This guide says who does, and how to write the
configuration for later versions.

## What do you have?

Run this in your uPortal-start directory:

```sh
grep -rn "services.persondir" overlays --include="*.xml" --include="*.java" --include="*.groovy"
```

| You have | For 6.0 |
| --- | --- |
| Nothing | Nothing to do |
| `LdapPersonAttributeDao`, `SingleRowJdbcPersonAttributeDao`, `MultiRowJdbcPersonAttributeDao` or `MergingPersonAttributeDaoImpl` in XML | They work, and the log names the new class. [Change the names](#new-names-in-your-xml) when it suits you |
| `ComplexStubPersonAttributeDao` | It works, and the log asks for [a class of your own](#sources-that-are-gone) in its place |
| `CachingPersonAttributeDaoImpl` | Remove it. The portal caches the attributes from all sources |
| `LdaptivePersonAttributeDao` | [Use the LDAP source](#ldap-active-directory) |
| Your own Java source | [See below](#your-own-java-source) |
| Another class of `org.apereo.services.persondir` | It is gone. [Write a small source](#sources-that-are-gone) |

If the grep shows `org.jasig.services.persondir`, your configuration is from uPortal 4 and hasn't worked in 5.17.

## New names in your XML

Only the class changes. The properties are the same, and `usernameAttributeProvider` can go.

| 5.17, in `org.apereo.services.persondir.support` | 6.0, in `org.apereo.portal.persondir.source` |
| --- | --- |
| `ldap.LdapPersonAttributeDao` | `LdapAttributeSource` |
| `jdbc.SingleRowJdbcPersonAttributeDao` | `JdbcAttributeSource` |
| `jdbc.MultiRowJdbcPersonAttributeDao` | `NameValueJdbcAttributeSource` |
| `MergingPersonAttributeDaoImpl` | `MergingAttributeSource`, with other properties ([see below](#merged-sources)) |

Two enums have new names in the same package: `QueryType`, and `CaseMode` in place of `CaseCanonicalizationMode`.
Texts in XML such as `value="OR"` stay as they are. Change a `util:constant` and Java code.

### LDAP: people with a `uid`

<table>
<tr><th>5.17</th><th>6.0</th></tr>
<tr><td>

```xml
<bean id="uPortalLdapAttributeSource"
    class="org.apereo.services.persondir.support.ldap.LdapPersonAttributeDao">
  <property name="contextSource" ref="defaultLdapContext"/>
  <property name="usernameAttributeProvider"
      ref="usernameAttributeProvider"/>
  <property name="queryType" value="OR"/>
  <!-- the two mappings -->
</bean>
```

</td><td>

```xml
<bean id="uPortalLdapAttributeSource"
    class="org.apereo.portal.persondir.source.LdapAttributeSource">
  <property name="contextSource" ref="defaultLdapContext"/>
  <property name="queryType" value="OR"/>
  <!-- the two mappings, unchanged -->
</bean>
```

</td></tr>
</table>

The connection stays in `uPortal.properties` (`ldap.defaultLdapContext.*`), also for `ldaps://`.

### LDAP: Active Directory

<table>
<tr><th>5.17</th><th>6.0</th></tr>
<tr><td>

```xml
<bean id="adSource"
    class="org.apereo.services.persondir.support.ldap.LdapPersonAttributeDao">
  <property name="contextSource" ref="defaultLdapContext"/>
  <property name="queryTemplate"
      value="(&amp;(objectClass=user){0})"/>
  <property name="unmappedUsernameAttribute"
      value="sAMAccountName"/>
  <property name="queryAttributeMapping">
    <map>
      <entry key="username" value="sAMAccountName"/>
      <entry key="sn" value="sn"/>
    </map>
  </property>
  <!-- resultAttributeMapping -->
</bean>
```

</td><td>

```xml
<bean id="adSource"
    class="org.apereo.portal.persondir.source.LdapAttributeSource">
  <property name="contextSource" ref="defaultLdapContext"/>
  <property name="queryTemplate"
      value="(&amp;(objectClass=user){0})"/>
  <property name="unmappedUsernameAttribute"
      value="sAMAccountName"/>
  <property name="queryAttributeMapping">
    <map>
      <entry key="username" value="sAMAccountName"/>
      <entry key="sn" value="sn"/>
    </map>
  </property>
  <!-- resultAttributeMapping, unchanged -->
</bean>
```

</td></tr>
</table>

If you come from `LdaptivePersonAttributeDao`, start with the right side. Your `searchFilter` with `{user}`
becomes the entry for `username` in `queryAttributeMapping`, and what else is in the filter goes into
`queryTemplate`.

### Database

<table>
<tr><th>5.17</th><th>6.0</th></tr>
<tr><td>

```xml
<bean id="hrSource"
    class="org.apereo.services.persondir.support.jdbc.SingleRowJdbcPersonAttributeDao">
  <constructor-arg index="0" ref="PersonDB"/>
  <constructor-arg index="1"
      value="SELECT * FROM PEOPLE WHERE {0}"/>
  <!-- the two mappings -->
</bean>
```

</td><td>

```xml
<bean id="hrSource"
    class="org.apereo.portal.persondir.source.JdbcAttributeSource">
  <constructor-arg index="0" ref="PersonDB"/>
  <constructor-arg index="1"
      value="SELECT * FROM PEOPLE WHERE {0}"/>
  <!-- the two mappings, unchanged -->
</bean>
```

</td></tr>
</table>

The portal puts the condition in the place of `{0}`, in parentheses.

### Merged sources

You don't need a merging bean to combine your sources. The portal finds each source and merges them: its own
accounts first, then yours in the order of their definition or of their property `order`. The first source that
has an attribute decides its value. If that source has the attribute without a value, such as a column that is
`NULL`, the later ones don't fill it, and the portal leaves the attribute out. All of these take the place of
an attribute that came with the sign-in, such as from CAS.

If you have a merging bean for another reason, `personAttributeDaos` becomes `sources`, and `merger` becomes
`sameAttribute`:

| 5.17, `merger` | 6.0, `sameAttribute` |
| --- | --- |
| none, or `MultivaluedAttributeMerger` | `ALL_COUNT` |
| `NoncollidingAttributeAdder` | `FIRST_COUNTS`, which is the default |
| `ReplacingAttributeAdder` | `LAST_COUNTS` |

## What the old names don't take

With one of these, the portal doesn't start, and the log has `Invalid property '...' of bean class`:

| Property | In its place |
| --- | --- |
| `enabled` | Remove the bean |
| `id` | Nothing. The log uses the `id` of the bean |
| `timeLimit` | `searchControls` |
| `useAllQueryAttributes` | `queryAttributeMapping` |
| `dataAttributeCaseCanonicalizationFunctions` | `caseInsensitiveDataAttributes`, which uses `lower` or `upper` |
| `recoverExceptions`, `stopOnSuccess`, and `distinctValues` of a merger | Nothing |

A `*` stands for any text only in a search. In a lookup of one person, the LDAP and database sources take it as part
of the name.

`usernameAttributeProvider` has no effect. The attribute with the user name is always `username`.

If your overlay adds a `person-directory` jar, remove it. Its classes have the same names as those in 6.0.

## Large directories

A search for people asks the directory for pages of 500, so the limit of 1000 entries in Active Directory
doesn't cut it. It stops after 1000 people. If the Directory portlet shows somebody, it then says that more people match. Change both
numbers with the properties `pageSize` and `maxSearchResults` of `LdapAttributeSource`. A search in a database
or in the portal's own accounts has no such limit and reads everybody who matches.

If everybody found has a `displayName`, the portal checks at most 260 of them, in the order of these names, for
whom the user may see. That is ten times `org.apereo.portal.portlets.lookup.PersonLookup.maxResults` + 1. The page
can be empty although the user may see somebody further down. A longer search term finds them.

If your own `ldapContext.xml` has a `PoolingContextSource` from `org.springframework.ldap.pool`, [copy the pool of
6.0](UPGRADING-6.0.md#a-directory-that-doesnt-answer-is-given-up). The old one works only if your overlay adds
`commons-pool:commons-pool:1.6`, and it searches without pages.

## Your own Java source

A source that implements `IPersonAttributeDao`, or that extends `AbstractDefaultAttributePersonAttributeDao`,
compiles and works unchanged. So does code that makes a `NamedPersonImpl`. Other classes of the library are gone,
such as `AbstractQueryPersonAttributeDao` and `AttributeNamedPersonImpl`.

Code that asks the portal for attributes needs a change. `personAttributeDao` is a `PersonAttributeSource` now:

<table>
<tr><th>5.17</th><th>6.0</th></tr>
<tr><td>

```java
@Autowired
private IPersonAttributeDao personAttributeDao;

IPersonAttributes amy =
    personAttributeDao.getPerson("amy", null);
```

</td><td>

```java
@Autowired
private PersonAttributeSource personAttributeDao;

PersonAttributes amy =
    personAttributeDao.getPerson("amy");
```

</td></tr>
</table>

To move a source to the new interface:

<table>
<tr><th>5.17</th><th>6.0</th></tr>
<tr><td>

```java
public class LockerSource
    extends AbstractDefaultAttributePersonAttributeDao {

  public Set<IPersonAttributes>
      getPeopleWithMultivaluedAttributes(
          Map<String, List<Object>> query,
          IPersonAttributeDaoFilter filter) {
    String name = getUsernameAttributeProvider()
        .getUsernameFromQuery(query);
    String locker = name == null ? null : find(name);
    return locker == null ? null
        : Collections.singleton(new NamedPersonImpl(
            name, Map.of("locker", List.of(locker))));
  }

  public Set<String> getPossibleUserAttributeNames(
      IPersonAttributeDaoFilter filter) {
    return Set.of("locker");
  }

  public Set<String> getAvailableQueryAttributes(
      IPersonAttributeDaoFilter filter) {
    return null;
  }
}
```

</td><td>

```java
public class LockerSource
    implements PersonAttributeSource {

  public PersonAttributes getPerson(String username) {
    String locker = find(username);
    return locker == null ? null
        : new SimplePersonAttributes(
            username,
            Map.of("locker", List.of(locker)));
  }

  public PeopleFound search(
      Map<String, List<Object>> query) {
    return PeopleFound.nobody();
  }

  public Set<String> getAttributeNames() {
    return Set.of("locker");
  }

  public Set<String> getSearchableNames() {
    return Set.of();
  }
}
```

</td></tr>
</table>

A source that can't answer has to throw an exception, and it needs a timeout. The portal then goes on without it.

## Sources that are gone

These have no class in 6.0: Groovy and other scripts, REST, Grouper attributes, XML files, regular expressions
(`RegexGatewayPersonAttributeDao`), message formats, rules, cascading, Microsoft Graph and
`StubPersonAttributeDao`. Groups from Grouper aren't affected.

`StubPersonAttributeDao` has the same person for every username. The portal can't merge that person with others,
so nobody else could sign in with it in 5.17 either. A class of your own gives the fixed values to the person
who is asked for: `new SimplePersonAttributes(username, Map.of("campus", List.of("North")))`.

In place of `ComplexStubPersonAttributeDao`, which has values for each username, keep the map in a class of your own.
Its `getPerson` looks the username up there, and returns `null` for a person who isn't in the map.

Write a class for it, and define a bean of the class in your overlay, as for any other source. This one reads
from a REST service:

```java
/** GET https://hr.example.edu/people/amy answers {"title": "Dean", "office": "B-12"}. */
public class HrServiceSource implements PersonAttributeSource {

    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final ObjectMapper json = new ObjectMapper();

    @Override
    public PersonAttributes getPerson(String username) {
        String name = URLEncoder.encode(username, StandardCharsets.UTF_8).replace("+", "%20");
        HttpRequest request =
                HttpRequest.newBuilder(URI.create("https://hr.example.edu/people/" + name))
                        .timeout(Duration.ofSeconds(5))
                        .build();
        try {
            HttpResponse<String> answer =
                    http.send(request, HttpResponse.BodyHandlers.ofString());
            if (answer.statusCode() == 404) {
                return null; // Nobody with this name
            }
            if (answer.statusCode() != 200) {
                throw new IllegalStateException("HR service: " + answer.statusCode());
            }
            JsonNode person = json.readTree(answer.body());
            return new SimplePersonAttributes(
                    username,
                    Map.of(
                            "title", List.of(person.path("title").asText()),
                            "office", List.of(person.path("office").asText())));
        } catch (IOException e) {
            throw new IllegalStateException("The HR service doesn't answer", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    @Override
    public PeopleFound search(Map<String, List<Object>> query) {
        return PeopleFound.nobody(); // Nobody can search in this source
    }

    @Override
    public Set<String> getAttributeNames() {
        return Set.of("title", "office");
    }

    @Override
    public Set<String> getSearchableNames() {
        return Set.of();
    }
}
```

This one takes the place of `CascadingPersonAttributeDao`. It looks somebody up in one source, and uses what it
finds to look in another one:

```java
public class BuildingSource implements PersonAttributeSource {

    private final PersonAttributeSource directory;
    private final PersonAttributeSource departments;

    public BuildingSource(PersonAttributeSource directory, PersonAttributeSource departments) {
        this.directory = directory;
        this.departments = departments;
    }

    @Override
    public PersonAttributes getPerson(String username) {
        PersonAttributes person = directory.getPerson(username);
        Object number = person == null ? null : person.getAttributeValue("departmentNumber");
        PersonAttributes department =
                number == null ? null : departments.getPerson(number.toString());
        return department == null
                ? null
                : new SimplePersonAttributes(username, department.getAttributes());
    }

    @Override
    public PeopleFound search(Map<String, List<Object>> query) {
        return PeopleFound.nobody();
    }

    @Override
    public Set<String> getAttributeNames() {
        return departments.getAttributeNames();
    }

    @Override
    public Set<String> getSearchableNames() {
        return Set.of();
    }
}
```

Write the two sources as inner beans. The portal would take a bean with an `id` for a source of its own:

```xml
<bean id="buildings" class="edu.example.BuildingSource">
  <constructor-arg>
    <bean class="org.apereo.portal.persondir.source.LdapAttributeSource"><!-- ... --></bean>
  </constructor-arg>
  <constructor-arg>
    <bean class="org.apereo.portal.persondir.source.JdbcAttributeSource">
      <!-- its username is the number of the department -->
    </bean>
  </constructor-arg>
</bean>
```

## Check the result

1. Start a test copy of the portal. `portal.log` has no error for your beans. It has a warning for each old name.
2. Sign in as an administrator, open User Administration and look somebody up who is in your directory. The page
   has the names on the right side of your `resultAttributeMapping`, with their values.
3. Compare this address before and after the upgrade, as an administrator:
   `https://portal.example.edu/uPortal/api/people/<user name>.json`
4. Search for a last name in the Directory portlet, once complete and once with a `*`, such as `Smi*`.

If it isn't right:

| You see | Look at |
| --- | --- |
| No attributes from the directory at all | The warning "The source '...' didn't answer" in `portal.log`: the address, the account or the certificate |
| One attribute is missing | `resultAttributeMapping` needs an entry for it, also for `memberOf`. The portal's account has to be allowed to read it |
| The wrong value | An earlier source has the attribute too. Set `order` |
| A search finds nobody | `queryAttributeMapping` needs `givenName` and `sn`, and `queryType` has to be `OR` |
| A search by name leaves people out, and the log says "without a username" | `resultAttributeMapping` needs an entry for `username`, or set `unmappedUsernameAttribute`. The query of a database source has to select that column |
| Another user name than at the sign-in after a search | `unmappedUsernameAttribute` |
