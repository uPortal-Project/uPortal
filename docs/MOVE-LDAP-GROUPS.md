# Move your groups off the older LDAP group store

uPortal 5.17 had two ways to take groups from an LDAP directory. uPortal 6.0 has one, SmartLDAP. The older
one, `LDAPGroupStore`, is gone. If your portal uses it, move its groups with this guide before or during
the upgrade.

## Do you need this?

Run this in your uPortal-start directory, still on 5.17:

```sh
grep -n "org.apereo.portal.groups.ldap" \
  overlays/uPortal/src/main/resources/properties/groups/compositeGroupServices.xml
```

You can skip this guide if the file doesn't exist, or if it has no match outside a comment
(`<!-- ... -->`).

If there is a match outside a comment, look at the `<name>` in that `<service>`. This guide assumes that it
is `ldap`, as in uPortal's example. If yours is different, use your name wherever the guide says `ldap`.

## What you need

* The file `LDAPGroupStoreConfig.xml`, in the same directory. It defines your old groups.
* An account that can change the portal's database, and a way to back that database up.
* `ldapsearch`, and an account that can read the directory.
* A test copy of your portal. Do the whole move there first, including the upgrade to 6.0.

Users notice a few short restarts of the portal in part 1. Part 2 happens while the portal is down for the
upgrade to 6.0.

## Find what uses your old groups

This only reads. Run these queries in the portal's database, and keep the results. You need them to choose, to
check your work, and to go back.

```sql
-- 1. Permissions of old groups, and permissions on them
SELECT * FROM UP_PERMISSION WHERE PRINCIPAL_KEY LIKE 'ldap.%' OR TARGET LIKE 'ldap.%';
-- 2. Old groups that are in other groups
SELECT * FROM UP_GROUP_MEMBERSHIP WHERE MEMBER_SERVICE = 'ldap';
-- 3. Tabs and other shared layouts (fragments) that an old group receives
SELECT * FROM UP_DLM_EVALUATOR WHERE GROUP_KEY LIKE 'ldap.%';
-- 4. PAGS groups that test for membership in another group. Look for your old names in TEST_VALUE.
SELECT * FROM UP_PAGS_TEST WHERE ATTRIBUTE_NAME IN ('group-member', 'not-group-member');
-- 5. The number of denials
SELECT COUNT(*) FROM UP_PERMISSION WHERE PERMISSION_TYPE = 'DENY';
```

Your files can refer to old groups as well. Search for all old names and old keys, with an `-e` for each:

```sh
grep -rnwF --exclude-dir=build --include="*.xml" --include="*.properties" \
  -e "Chemists" -e "ldap.chem" -e "Library users" -e "ldap.lib" \
  data etc overlays .gradle/tomcat/portal
```

Portlets of your own can also have the name of a group in their preferences or in their `portlet.xml`. Soffits
and other applications can get the names of a person's groups from the portal.

You don't have to replace an old group that you find nowhere, unless your own code uses it. A group that
contains other groups doesn't work without them, so replace those too, even if you find them nowhere else.

Last, write down how the portal looks now, so that you can compare later. For each group that you need, choose a
few members and a few people outside it, also some without the attribute that the group searches for. Sign in as
each of them, and note:

* their tabs
* their groups, from `https://portal.example.edu/uPortal/api/groups`
* something that they may do because of the group, and something that they may not do

## Choose a replacement for each group

Each new group is a PAGS group or a SmartLDAP group. A PAGS group is in the portal's database. Its members are
the people whose attributes pass the group's tests. A SmartLDAP group is an entry in your directory.

For each group that you need, find the first line that fits:

| The old group | The new group |
| --- | --- |
| Searches for attributes of a person, such as `(employeeType=chemist)`, also combined with `union`, `intersection`, `difference` or `subtract` | A PAGS group |
| Searches for `memberOf`, such as `(memberOf=cn=library,ou=groups,dc=example,dc=edu)` | One or two such groups: PAGS groups that test the attribute `memberOf`. More of them: SmartLDAP groups. |
| Finds the same people as an entry in your directory that lists its members | A SmartLDAP group, also if your directory has no `memberOf` |
| Contains only other groups | A PAGS group, if you move all groups in it to PAGS. Otherwise, make a group in your directory that has the other groups as members, and use SmartLDAP. |

Some searches have no safe PAGS form: "not" together with a wildcard, such as `(!(cn=*test*))`, and
approximate matches (`~=`). For these, make a group in your directory and use SmartLDAP.

A PAGS group has no list of its members, so Groups Administration shows none.

Your choice decides which parts you follow:

* **Only PAGS groups:** follow [part 1](#part-1-pags-groups-still-on-517), on 5.17. You can upgrade later.
* **Only SmartLDAP groups:** follow [part 2](#part-2-smartldap-groups-during-the-upgrade), as part of the upgrade
  to 6.0. On 5.17, SmartLDAP needs a directory with the attribute `distinguishedName`, which OpenLDAP doesn't
  have.
* **Both:** follow part 1, and then part 2.

Now make a list like this one, with a line for each group that you need. You use it in every later step.

| Old key | Old name | New key | New name |
| --- | --- | --- | --- |
| `ldap.chem` | Chemists | `pags.Chemistry staff` | Chemistry staff |
| `ldap.lib` | Library users | `smartldap.cn=library,ou=groups,dc=example,dc=edu` | `cn=library,ou=groups,dc=example,dc=edu` |

* The old key is `ldap.`, then the `key` of the group in `LDAPGroupStoreConfig.xml`.
* The key of a PAGS group is `pags.`, then its name.
* The key of a SmartLDAP group is `smartldap.`, then its distinguished name (DN), exactly as your directory
  writes it. Its name in the portal is the DN too.
* The name of a PAGS group and the DN of a SmartLDAP group must not contain a period, such as in `cn=app.staff`. If
  the DN has one, rename the group in your directory, or use a PAGS group that tests `memberOf`.
* Give each old group a new group of its own.
* The name of a PAGS group must differ from all other names, also if you ignore uppercase and lowercase. Otherwise,
  the portal may pick the wrong group. `SELECT GROUP_NAME FROM UP_GROUP` and `SELECT NAME FROM UP_PAGS_GROUP` list
  the names of groups and portlet categories that are in use.

## Part 1: PAGS groups, still on 5.17

### 1. Let the portal read the attributes

A PAGS group can only test attributes that the portal reads for each person. Check that your user attribute
source reads every attribute that your old searches use. For a directory, that is the
`LdapPersonAttributeDao` bean in a file under
`overlays/uPortal/src/main/resources/properties/contextOverrides/`. Each attribute needs a line in its
`resultAttributeMapping`:

```xml
<entry key="employeeType"><value>employeeType</value></entry>
```

If your old searches use `objectClass`, or if one has only a "not", also add a line for `objectClass`.

If you have no such bean, set one up with
[LDAP user attributes](implement/user-attributes/ldap.md). Put the connection in
[`uPortal.properties`](#where-is-uportalproperties):

```properties
ldap.defaultLdapContext.url=ldap://ldap.example.edu
ldap.defaultLdapContext.baseDn=dc=example,dc=edu
ldap.defaultLdapContext.user=cn=portal,dc=example,dc=edu
ldap.defaultLdapContext.password=your password
```

The `<url>` in your `LDAPGroupStoreConfig.xml` has both parts, such as
`ldap://ldap.example.edu/dc=example,dc=edu`. Put the part after the last `/` in `baseDn`, and leave it out of
`url`. In the bean's `queryAttributeMapping`, `username` must point to the attribute in the `<keyfield>` of your
`LDAPGroupStoreConfig.xml`.

### 2. Write a file for each new group

Create a directory for the files, such as `data/ldap-move`, and a file in it for each group. The name of the
file must end with `.pags-group.xml`.

**A plain search.** The old group:

```xml
<group name="Chemists" key="chem">
  <entity-set><filter string="(employeeType=chemist)"/></entity-set>
</group>
```

The new file, `chemistry-staff.pags-group.xml`:

```xml
<?xml version="1.0" encoding="UTF-8"?>
<pags-group script="classpath://org/jasig/portal/io/import-pags-group_v4-1.crn">
  <name>Chemistry staff</name>
  <description>People whose employeeType is chemist</description>
  <selection-test>
    <test-group>
      <test>
        <attribute-name>employeeType</attribute-name>
        <tester-class>org.apereo.portal.groups.pags.testers.StringEqualsIgnoreCaseTester</tester-class>
        <test-value>chemist</test-value>
      </test>
    </test-group>
  </selection-test>
</pags-group>
```

Choose the tester by the form of the search. All of them are in the package
`org.apereo.portal.groups.pags.testers`.

| Search | Tester | Test value |
| --- | --- | --- |
| `(employeeType=chemist)` | `StringEqualsIgnoreCaseTester` | `chemist` |
| `(cn=*smith)` | `RegexTester` | `(?i).*smith` |
| `(employeeType=*)` | `ValueExistsTester` | `*` (not used, but it must be there) |
| `(!(employeeType=chemist))` | `ValueMissingTester` | `chemist` |
| `(objectClass=person)` | `ValueExistsTester` for the attribute `objectClass` | `*` |

In a search such as `(cn=*smith)`, each `*` becomes `.*`. Put a backslash before each of these characters:
`. + ? ( ) [ ] { } ^ $ | \`. In the XML file, write `&` as `&amp;` and `<` as `&lt;`.

`ValueMissingTester` alone also accepts guests and people who aren't in your directory. If your old search has
only a "not", put the test for `objectClass` from the table in the same `<test-group>`.

Don't use `InvertedRegexTester` or `AdHocGroupTester` for this move. Their names fit, but `InvertedRegexTester`
is only for an attribute with exactly one value.

**Combined searches.** A person must pass all the tests in one `<test-group>`. With several `<test-group>`
elements, passing one of them is enough. The examples below combine two searches. In the
table, `(employeeType=chemist)` is A and `(departmentNumber=science)` is B.

| Old element | Who is in it | New form |
| --- | --- | --- |
| `<union>`, or `(\|(A)(B))` in a filter | A or B, or both | The test for A in one `<test-group>`, and the test for B in another |
| `<intersection>`, or `(&(A)(B))` in a filter | A and B | One `<test-group>` with both tests |
| `<subtract>` | The first set, without the people in any later set | One `<test-group>`: the test for A, and a `ValueMissingTester` for each later set |
| `<difference>` | A or B, but not both | In one `<test-group>`, the test for A and `ValueMissingTester` for B. In another, the test for B and `ValueMissingTester` for A |

This old group has the chemists who aren't suspended:

```xml
<group name="Active chemists" key="active">
  <entity-set>
    <subtract>
      <entity-set><filter string="(employeeType=chemist)"/></entity-set>
      <entity-set><filter string="(employeeType=suspended)"/></entity-set>
    </subtract>
  </entity-set>
</group>
```

The new form of its tests:

```xml
<selection-test>
  <test-group>
    <test>
      <attribute-name>employeeType</attribute-name>
      <tester-class>org.apereo.portal.groups.pags.testers.StringEqualsIgnoreCaseTester</tester-class>
      <test-value>chemist</test-value>
    </test>
    <test>
      <attribute-name>employeeType</attribute-name>
      <tester-class>org.apereo.portal.groups.pags.testers.ValueMissingTester</tester-class>
      <test-value>suspended</test-value>
    </test>
  </test-group>
</selection-test>
```

**A group that contains only other groups.** List the names of the new groups instead of tests:

```xml
<?xml version="1.0" encoding="UTF-8"?>
<pags-group script="classpath://org/jasig/portal/io/import-pags-group_v4-1.crn">
  <name>All departments</name>
  <description>The groups of all departments</description>
  <members>
    <member-name>Chemistry staff</member-name>
    <member-name>Active chemistry staff</member-name>
  </members>
</pags-group>
```

### 3. Import the files

In uPortal-start for 5.17.9, first change one line. The import needs it. In
`gradle/tasks/playwright.gradle`, if you have that file, change

```groovy
tasks.getByPath(':overlays:uPortal:prepareSkinResources').mustRunAfter(
```

to

```groovy
tasks.findByPath(':overlays:uPortal:prepareSkinResources')?.mustRunAfter(
```

Then run this in your uPortal-start directory. The portal can run during the import, and it restarts afterwards:

```sh
./gradlew :overlays:uPortal:dataImport -Ddir="$PWD/data/ldap-move"
./gradlew tomcatStop
./gradlew :overlays:uPortal:tomcatDeploy
./gradlew tomcatStart
```

Look for `BUILD SUCCESSFUL` at the end of the first command. If it isn't there, the files in
`overlays/uPortal/build/data-import-reports` say why. The old groups still work, and nothing depends on the new
ones yet.

### 4. Compare the old and new groups

Sign in as the people whose groups you wrote down, and open this page again:

```text
https://portal.example.edu/uPortal/api/groups
```

For each line on your list, the old and the new group must both be there, or both be missing. If they differ,
correct the file, import it, and restart the portal. Don't go on until they agree.

The page shows only the groups that the person is in directly, so a group that contains only other groups isn't
there. You check it in step 8.

### 5. Change the names in your files

Go back to the files in which you [found an old name or key](#find-what-uses-your-old-groups). For each group
that moves to PAGS, change the old name or key to the new one, except in `LDAPGroupStoreConfig.xml`. If you
leave an old name in a file under `data`, a later import of that file fails or brings the old group back.

Don't import these files now. The next step changes the same things in the database.

### 6. Move the groups in the database

> **Take care with `DENY`.** A row in `UP_PERMISSION` whose `PERMISSION_TYPE` is `DENY` keeps people out. If
> the new group takes the place of the old one inside another group, but its `DENY` doesn't move, the members
> get access that they must not have. The statements below move both together. Run all of them for a group, and
> never only some.

First stop the portal on all servers. The portal keeps groups and permissions in memory, so changes in the
database aren't safe while it runs.

```sh
./gradlew tomcatStop
```

Back up the database now, with the tool of your database, such as `pg_dump` or `mysqldump`. For the HSQLDB of
uPortal-start, stop it with `./gradlew hsqlStop`, copy the directory `.gradle/hsqldb`, and start it with
`./gradlew hsqlStart`. This is **backup 1**.

Then run these five statements for each group on your list that moves to PAGS. Replace:

* `ldap.chem` with the old key, and `chem` with the old key without `ldap.`
* `Chemists` with the old name
* `Chemistry staff` with the new name, everywhere

```sql
UPDATE UP_PERMISSION SET PRINCIPAL_KEY = 'pags.Chemistry staff' WHERE PRINCIPAL_KEY = 'ldap.chem';

UPDATE UP_PERMISSION SET TARGET = 'pags.Chemistry staff' WHERE TARGET = 'ldap.chem';

UPDATE UP_GROUP_MEMBERSHIP SET MEMBER_SERVICE = 'pags', MEMBER_KEY = 'Chemistry staff'
WHERE MEMBER_SERVICE = 'ldap' AND MEMBER_KEY = 'chem' AND MEMBER_IS_GROUP = 'T';

UPDATE UP_DLM_EVALUATOR SET GROUP_KEY = 'pags.Chemistry staff', GROUP_NAME = 'Chemistry staff'
WHERE GROUP_KEY = 'ldap.chem';

UPDATE UP_PAGS_TEST SET TEST_VALUE = 'Chemistry staff'
WHERE TEST_VALUE = 'Chemists' AND ATTRIBUTE_NAME IN ('group-member', 'not-group-member');
```

The statements are the same on every database that uPortal supports. Some details depend on yours:

* Write an apostrophe in a name twice: `'Dean''s office'`.
* On MySQL and MariaDB, also write a backslash twice.
* On Oracle, run `SET DEFINE OFF;` first if a name has an `&`, and `COMMIT;` at the end.

Many of the statements don't change any row. That is normal, because most groups aren't used in all five places.

Now run the [five queries](#find-what-uses-your-old-groups) again. The groups that you moved must not appear
with their old key or name, and the number of denials must be the same as before.

### 7. Switch the old service off, or wait

If your list has only PAGS groups, delete the whole `<service>` element named `ldap` from
`compositeGroupServices.xml`, and delete `LDAPGroupStoreConfig.xml`. Keep a copy of both files.

If some groups on your list become SmartLDAP groups, leave the service on until part 2.

### 8. Start the portal and check

```sh
./gradlew :overlays:uPortal:tomcatDeploy
./gradlew tomcatStart
```

Sign in as the same people again. Compare their tabs with what you wrote down. They must be allowed to do
the same things as before, but nothing more. Check something for each group on your list that moved.

If you switched the old service off, you have finished on 5.17. When you upgrade, 6.0 needs the same user
attributes: follow "The user attributes" in [step 4 of part 2](#4-prepare-your-overlay-for-60), and put the
`ldap.defaultLdapContext` settings in its `uPortal.properties`. Without them, your PAGS groups don't have any
members in 6.0.

## Part 2: SmartLDAP groups, during the upgrade

Do steps 1 and 2 some days before the upgrade. They only read. Practice all steps on a copy of your portal
first, because you can't see the new groups before 6.0 runs.

### 1. Find your groups in the directory

Set these variables to your own values. `USER` is the account that the portal uses.

```sh
URL=ldap://ldap.example.edu
USER="cn=portal,dc=example,dc=edu"
BASE="dc=example,dc=edu"
GROUPS_BASE="ou=groups,dc=example,dc=edu"
GROUPS_FILTER="(objectClass=groupOfNames)"
```

In Active Directory, the filter is `(objectCategory=group)`. Now list the groups:

```sh
ldapsearch -x -LLL -o ldif-wrap=no -E pr=500/noprompt -H "$URL" -D "$USER" -W \
  -b "$GROUPS_BASE" "$GROUPS_FILTER" dn
```

Each SmartLDAP group on your list must be there, and its DN must not contain a period. A line
`# pagedresults: cookie=` at the end is normal.
Copy the text after `dn: ` to your list. If the command ends with
`Size limit exceeded`, see
[Check the size limit of your directory first](UPGRADING-6.0.md#check-the-size-limit-of-your-directory-first).
OpenLDAP counts all pages together, so you must set `size.prtotal` there too.
If a line starts with `dn:: ` with two colons, the DN has letters outside ASCII and is in Base64. Decode it
with `echo "the text" | base64 -d`.

### 2. Compare the old and new groups

You can skip this step for a group whose old search is just `(memberOf=...)` with the DN of the new group.

For each other SmartLDAP group on your list, get the people that the old search finds. Copy the search from
`LDAPGroupStoreConfig.xml`, and use its `<keyfield>` instead of `uid`:

```sh
ldapsearch -x -LLL -o ldif-wrap=no -E pr=500/noprompt -H "$URL" -D "$USER" -W \
  -b "$BASE" "(&(ou=library)(title=librarian))" uid | grep '^uid:' | sort > old.txt
```

Then get the people in the new group:

```sh
ldapsearch -x -LLL -o ldif-wrap=no -E pr=500/noprompt -H "$URL" -D "$USER" -W \
  -b "$BASE" "(memberOf=cn=library,ou=groups,dc=example,dc=edu)" uid | grep '^uid:' | sort > new.txt
diff old.txt new.txt
```

If `diff` prints a line, the people differ: correct the group in the directory, and compare again.

If your directory has no `memberOf`, read the members from the group itself, and
compare them with `old.txt` by hand:

```sh
ldapsearch -x -LLL -o ldif-wrap=no -H "$URL" -D "$USER" -W \
  -b "cn=library,ou=groups,dc=example,dc=edu" -s base "(objectClass=*)" member memberUid
```

### 3. Stop 5.17 and move the groups

Read the warning about `DENY` in [step 6 of part 1](#6-move-the-groups-in-the-database). It applies here too.

In your files, change the old names and keys of these groups to the new ones, as in
[step 5 of part 1](#5-change-the-names-in-your-files).

Then stop the portal on all servers, and back up the database as in
[step 6 of part 1](#6-move-the-groups-in-the-database). This is **backup 2**. Don't delete your
5.17 uPortal-start directory. You need it and the backup if you have to go back.

Run these five statements for each SmartLDAP group on your list, in the 5.17 database. Replace:

* `ldap.lib` with the old key, and `lib` with the old key without `ldap.`
* `Library users` with the old name
* `cn=library,ou=groups,dc=example,dc=edu` with the DN of the new group, everywhere

```sql
UPDATE UP_PERMISSION SET PRINCIPAL_KEY = 'smartldap.cn=library,ou=groups,dc=example,dc=edu'
WHERE PRINCIPAL_KEY = 'ldap.lib';

UPDATE UP_PERMISSION SET TARGET = 'smartldap.cn=library,ou=groups,dc=example,dc=edu'
WHERE TARGET = 'ldap.lib';

UPDATE UP_GROUP_MEMBERSHIP
SET MEMBER_SERVICE = 'smartldap', MEMBER_KEY = 'cn=library,ou=groups,dc=example,dc=edu'
WHERE MEMBER_SERVICE = 'ldap' AND MEMBER_KEY = 'lib' AND MEMBER_IS_GROUP = 'T';

UPDATE UP_DLM_EVALUATOR
SET GROUP_KEY = 'smartldap.cn=library,ou=groups,dc=example,dc=edu',
    GROUP_NAME = 'cn=library,ou=groups,dc=example,dc=edu'
WHERE GROUP_KEY = 'ldap.lib';

UPDATE UP_PAGS_TEST SET TEST_VALUE = 'cn=library,ou=groups,dc=example,dc=edu'
WHERE TEST_VALUE = 'Library users' AND ATTRIBUTE_NAME IN ('group-member', 'not-group-member');
```

The notes for your database are the same as in part 1. `MEMBER_KEY` has room for a DN of 200 characters.

Run the [five queries](#find-what-uses-your-old-groups) again. The first three must not find any row now. If
they do, a group is missing from your list. The number of denials must be the same as before.

### 4. Prepare your overlay for 6.0

**The group services.** Start with the new
[`compositeGroupServices.xml` of uPortal 6.0](../uPortal-webapp/src/main/resources/properties/groups/compositeGroupServices.xml),
and add your own changes to it again. It has no service named `ldap`. Delete the `<!--` and the `-->` around the
`<service>` named `smartldap`, and leave the other comments as they are. Delete `LDAPGroupStoreConfig.xml`.

**The user attributes.** 6.0 needs the same `LdapPersonAttributeDao` bean as 5.17. Copy its file to
`overlays/uPortal/src/main/resources/properties/contextOverrides/`. If 6.0 already has a file with that name, such as
`overridesContext.xml`, don't replace it: copy only your `<bean>` into it. Without the bean, your PAGS groups and
your SmartLDAP groups don't have any members. SmartLDAP finds a person's groups in the attribute `memberOf`, so the
`resultAttributeMapping` must have this line:

```xml
<entry key="memberOf"><value>memberOf</value></entry>
```

If you have no such bean, set one up as in [step 1 of part 1](#1-let-the-portal-read-the-attributes).

**The settings.** Put these in the [`uPortal.properties`](#where-is-uportalproperties) of 6.0:

```properties
ldap.defaultLdapContext.url=ldap://ldap.example.edu
ldap.defaultLdapContext.baseDn=dc=example,dc=edu
ldap.defaultLdapContext.user=cn=portal,dc=example,dc=edu
ldap.defaultLdapContext.password=your password

ldap.smartLdap.baseGroupDn=ou=groups
ldap.smartLdap.filter=(objectClass=groupOfNames)
```

Leave the part that is already in `baseDn` out of `baseGroupDn`: `ou=groups`, and not
`ou=groups,dc=example,dc=edu`.

**If your directory has no `memberOf`,** leave the `memberOf` line out, and add the settings in
[Directories without memberOf](UPGRADING-6.0.md#directories-without-memberof). That section also has the
setting for a directory that doesn't answer, `ldap.smartLdap.personFailurePauseSeconds`. Read there what can
happen during an outage if you give a login to somebody else.

### 5. Upgrade, start and check

Copy the database as in [Database servers](UPGRADING-6.0.md#database-servers) and [Timestamps are stored in
UTC](UPGRADING-6.0.md#timestamps-are-stored-in-utc), and start 6.0. For a test with the HSQLDB of uPortal-start,
stop it in both directories, copy `.gradle/hsqldb` from the 5.17 directory to the 6.0 one, and start it there.
Then sign in as an administrator, and open this page with a part of the name of your group instead of `library`:

```text
https://portal.example.edu/uPortal/api/entities.json?entityType%5B%5D=group&q=library
```

The `id` of the group must be the new key on your list, letter for letter. If it differs, see
[Problems and solutions](#problems-and-solutions).

Last, sign in as the people whose tabs and groups you wrote down. In `/uPortal/api/groups`, they must have the
new group in place of each old one. SmartLDAP adds a group named `SmartLdap ROOT`, which is normal. Their
tabs must be the same. They must be allowed to do the same things as before, but nothing more. Try something
that an old group had `DENY` for.

**Check these after the first load.** People can be in more groups than before, because SmartLDAP also counts
the groups that contain their group. A group can also take access away from the people in it:

* if the group, or a group that contains it, has a `DENY`
* if a PAGS group has a `not-group-member` test for it

Queries 1, 4 and 5 of the [five queries](#find-what-uses-your-old-groups) show whether you have any. If so,
sign in as a person in each of these groups, and check that they can still do what they should.

## Where is uPortal.properties?

The portal reads the file in its home directory. With uPortal-start, that is
`.gradle/tomcat/portal/uPortal.properties`. The file `etc/portal/uPortal.properties` is only copied there when
Tomcat is installed, and not by `tomcatDeploy`. Change both, so that a new installation has the settings too.

## If you need to go back

**In part 1, or in part 2 before you start 6.0:**

1. Stop the portal.
2. Restore the backup from before the move: backup 1 to undo part 1, or backup 2 to undo only part 2. For the HSQLDB
   of uPortal-start, stop it, replace `.gradle/hsqldb` with your copy, and start it.
3. In `compositeGroupServices.xml`, put the `ldap` service back, and put `LDAPGroupStoreConfig.xml` back next to it.
4. Undo the changes in your files.
5. Deploy, and start the portal.

A backup doesn't have what people changed since then, such as their layouts. If you must keep that, don't
restore the backup in step 2. Make a new one, and run the five statements the other way round, for every group
that you moved. For the group `ldap.chem`, that is:

```sql
UPDATE UP_PERMISSION SET PRINCIPAL_KEY = 'ldap.chem' WHERE PRINCIPAL_KEY = 'pags.Chemistry staff';

UPDATE UP_PERMISSION SET TARGET = 'ldap.chem' WHERE TARGET = 'pags.Chemistry staff';

UPDATE UP_GROUP_MEMBERSHIP SET MEMBER_SERVICE = 'ldap', MEMBER_KEY = 'chem'
WHERE MEMBER_SERVICE = 'pags' AND MEMBER_KEY = 'Chemistry staff' AND MEMBER_IS_GROUP = 'T';

UPDATE UP_DLM_EVALUATOR SET GROUP_KEY = 'ldap.chem', GROUP_NAME = 'Chemists'
WHERE GROUP_KEY = 'pags.Chemistry staff';

UPDATE UP_PAGS_TEST SET TEST_VALUE = 'Chemists'
WHERE TEST_VALUE = 'Chemistry staff' AND ATTRIBUTE_NAME IN ('group-member', 'not-group-member');
```

This also moves permissions and memberships that you gave the new group later. At the end, the five queries must
give the rows that you kept at the beginning.

**After you start 6.0:** stop 6.0, restore backup 2, undo the changes in your files, and start 5.17 from the directory
that you kept. You lose what people changed in 6.0. A later copy of the database already has SmartLDAP groups, which
5.17 can't find.

## Problems and solutions

**The log says "The server requires binds to turn on integrity checking".** A new Active Directory on Windows Server
2025 refuses a password without encryption. Use `ldaps://` in `ldap.defaultLdapContext.url`, as in
[LDAP user attributes](implement/user-attributes/ldap.md). For the older LDAP group store on 5.17, change the `<url>`
in `LDAPGroupStoreConfig.xml`.

**Every page of 6.0 says "An Error Has Occurred", with the status 500.** The old service is still in
`compositeGroupServices.xml`. `portal.log` then has this error for every page:

```text
Failed to instantiate group store (ldap): java.lang.ClassNotFoundException: org.apereo.portal.groups.ldap.LDAPGroupStoreFactory. uPortal doesn't have this class.
```

Stop the portal soon, because each page adds about 100 KB to the log. The portal doesn't start without the
missing groups on purpose: one of them could have a `DENY`. If you haven't moved the groups yet, go back to
5.17. Otherwise, delete the `<service>`, deploy, and start.

**`portal.log` says "SmartLdapGroupStore failed to build the groups tree".** SmartLDAP has no groups until this
is solved, so people miss their tabs and permissions. The reason is in a line further down that starts with
`Caused by: java.lang.IllegalStateException`. The text `The directory has no entry
'ou=groups,dc=example,dc=edu' where SmartLDAP should search` means that `baseGroupDn` repeats the `baseDn`.

**A SmartLDAP group has another `id` than on your list.** The portal compares the letters exactly, also
uppercase and lowercase. Stop the portal, and run the five statements again: from the key on your list to the
key that the page shows.

**A person's tab is missing.** Open `/uPortal/api/groups` as that person. If the new group isn't there, check that
the portal reads the attributes. The `LdapPersonAttributeDao` bean must be in this overlay and have a line for each
attribute that you use. SmartLDAP uses `memberOf`. If the bean is missing, the log doesn't have an error. If the
group is there, look at its row in `UP_DLM_EVALUATOR`.

**An import stops with "Error looking up the specified group".** Check that the group exists. If a portlet
category has the same name, give the group another name.

**Statistics start again for the new groups.** The numbers from before the move stay under the old names.
