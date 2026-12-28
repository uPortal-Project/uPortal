# Personal data in uPortal

This page lists where uPortal 6 stores personal data, how long it stays, and how to export or delete it.
It comes from the entity classes and from a running portal with the demo users. The list of all
tables of 5.17 is in uPortal-start, `tests/db/snapshots/5.17/<database>/schema.txt`. CI compares each
build with it, and `intended-changes.txt` in the parent folder has the differences. Look there for a
new table with a user name or a user id when you read this page for a later release.

The configuration of a university sets the user attributes that the portal gets. Names, email addresses and roles are
usual. Don't send attributes that no portlet or group needs.

## Tables of the portal

"Until deleted" means that uPortal has no time limit.

| Table | What it holds about a person | How long |
| --- | --- | --- |
| `UP_USER` | User name and internal id | Until deleted |
| `UP_PERSON_DIR` | The user name and password hash of a local account, with the date of the last password change | Until deleted |
| `UP_PERSON_ATTR`, `UP_PERSON_ATTR_VALUES` | The attributes of a local account, such as name and email, and the token of a password reset | Until deleted. The link of a reset works for `resetTokenLifetime` |
| `UP_USER_PROFILE`, `UP_USER_LAYOUT`, `UP_LAYOUT_STRUCT`, `UP_LAYOUT_PARAM` | Tabs, portlets and favorites that the user chose | Until deleted |
| `UP_USER_LOCALE` | Language choice | Until deleted |
| `UP_SS_USER_PREF` and the tables that start with this name | Theme and layout settings | Until deleted |
| `UP_PROFILE_SELECTION` | User name and chosen profile | Until deleted |
| `UP_PORTLET_ENT`, `UP_PORTLET_PREFS`, `UP_PORTLET_PREF`, `UP_PORTLET_PREF_VALUES` | A user's preferences in each portlet. The content depends on the portlet | Until deleted |
| `UP_PORTLET_RATING` | User name, rating and a review of up to 160 characters | Until deleted |
| `UP_PORTLET_LIST`, `UP_PORTLET_LIST_ITEM` | Lists of portlets, with the user names of the owner, the creator and the last editor | Until deleted |
| `UP_GROUP_MEMBERSHIP` | Membership of a user in a group of the portal | Until deleted |
| `UP_PERMISSION` | Permissions given to a user name | Until deleted |
| `UP_GROUP.CREATOR_ID`, `UP_PORTLET_LIFECYCLE.USER_ID`, `UP_DLM_EVALUATOR.OWNER_ID` | The person who made a group or published a portlet, and the account of a layout fragment | As long as the group, portlet or fragment |
| `UP_TENANT_ATTRIBUTES` | Name and email of the contact of a tenant | Until deleted |
| `UP_PORTAL_COOKIES`, `UP_PORTLET_COOKIES` | A random browser id without a user name, and cookies that portlets set. Their content depends on the portlet | Until the cookie expires, one year after the last visit. The job runs every `purgeExpiredCookiesPeriod` |

## Events and statistics

| Table | What it holds about a person | How long | Setting |
| --- | --- | --- | --- |
| `UP_RAW_EVENTS` | Each sign-in, sign-out, page, portlet call, search and layout change with user name, time, server and an event session id. A sign-in also stores all user attributes and groups. A search stores the search text | About one hour after it was counted, a little more on a quiet portal | `org.apereo.portal.events.aggr.PortalEventPurgerImpl.purgeDelay` |
| `UP_EVENT_SESSION`, `UP_EVENT_SESSION_GROUPS` | Event session id, last use and groups. No user name | One day without use | `org.apereo.portal.events.aggr.session.PortalEventSessionPurgerImpl.eventSessionDuration` |
| `UP_UNIQUE_STR_SEGMENT__UIDS` | User names, to count different users once in each period | Until the period ends. The longest period in uPortal-start's data is a month | The intervals in `data/base/event-aggregation` |
| `UP_LOGIN_EVENT_AGGR`, `UP_CONCURRENT_USER_AGGR`, `UP_PORTLET_EXEC_AGGR`, `UP_PORTLET_LAYOUT_AGGR`, `UP_TAB_RENDER_AGGR` | Counts for each group and period. No user name | Until deleted | The intervals and groups in `data/base/event-aggregation` |
| `UP_SEARCH_REQ_AGGR` | Search texts with counts. A text can contain the name of a person | Until deleted | The same |
| `UP_ANALYTICS_EVENTS` | Clicks with user name, page address and time | Until deleted. uPortal has no job for it | Off by default: `org.apereo.portal.events.aggr.analytics.AnalyticsEventAggregator.status` |

`events.analytics.log.level` says whether clicks are stored as events. The default in uPortal is
`NONE`, and uPortal-start sets `AUTHENTICATED`. With the last table off, clicks stay only in
`UP_RAW_EVENTS`.

To keep attributes out of the sign-in event, set `attributeIncludes` or `attributeExcludes` of
`PortalEventFactoryImpl` in your overlay.

PostgreSQL keeps the event text in large objects outside the table. Whether the purge also removes
them is to be checked. The times above are for the rows.

## Tables of the bundled portlets

uPortal-start deploys portlets that have tables of their own in the same database. These columns can
hold personal data. Their projects document them.

| Tables | Columns with a person |
| --- | --- |
| `FEEDBACK_STORE` | `USER_ID`, `USER_NAME`, `USER_EMAIL`, `USER_ROLE`, `USER_AGENT` |
| `ANNOUNCEMENT`, `SUBSCRIPTION`, `AUTHORS`, `ADMINS`, `MODERATORS`, `AUDIENCE` | Authors, roles and subscriptions |
| `BOOKMARK_STORE`, `BOOKMARK_PREFS` | `OWNER` |
| `CALENDAR_CONFIGURATION`, `CALENDAR_STORE` | `SUBSCRIBE_ID` |
| `NEWS_SET` | `USER_ID` |
| `NOTICE_EVENT`, `NOTICE_RECIPIENT` | `USERNAME` |

## Sessions, caches and the browser

| Store | What it holds | How long |
| --- | --- | --- |
| Session in Tomcat's memory, or in Redis if you turn that on | The user, attributes, groups and the state of portlets | 30 minutes without use, from Tomcat's `conf/web.xml`, or the `MAX_INACTIVE` permission |
| Caches in the memory of each server | Attributes, groups, permissions, layouts and preferences | The lifetime of each cache in [`cache-regions.properties`](../../uPortal-webapp/src/main/resources/properties/cache-regions.properties). User attributes stay 15 minutes |
| Cookie `JSESSIONID` | Session id | Until the browser closes |
| Cookie `org.apereo.portal.PORTLET_COOKIE` | Random browser id. Guests get it too | One year |
| Cookie `org.apereo.portal.SESSION_REPLACED_RETRY` | `1` | 10 seconds |
| Cookie `UrlCanonicalizingFilter.REDIRECT_COUNT` | A number | 30 seconds |
| `UportalSessionTimeoutLogoutTime` in the browser's local storage | Time of the automatic sign-out | Until the browser data is deleted |
| `up-layout-message` in the browser's session storage | A message after a layout change | Until it is shown |

All four cookies have `HttpOnly`. `Secure` depends on your
[setup](secure-setup.md#https-and-cookies). A portlet or Google Analytics can add other cookies.

## Logs

The files are in Tomcat's `logs` folder. uPortal starts a new file each day and never deletes an old one.

| File | What it holds about a person |
| --- | --- |
| `portal/portal.log` | User names, in the name of the thread and in messages about sign-ins, sign-ins as another user, Attribute Swapper, accounts, layouts and errors |
| `portal/portal-events.log`, `portal/portal-tincan-events.log` | Messages of the event jobs. The second has events with names if you turn on the log provider for xAPI |
| `localhost_access_log.<date>.txt` | Address of the client, time, page, referring page and browser. From uPortal-start's `server.xml` |
| One file for each portlet, `catalina.out` | Depends on the portlet and on the errors |

At the level `DEBUG`, some classes also log all attributes of a user. Keep `INFO` in production.

## What goes to other systems

| Receiver | What it gets | When |
| --- | --- | --- |
| Portlets on the same server | The user attributes listed in the portlet's `portlet.xml` | Always |
| Soffits | User name, all attributes, groups and portlet preferences, in signed and encrypted tokens | For each soffit that you publish |
| Applications that call `/api/v5-1/userinfo` | An ID token with name, email, phone, groups and `customClaims`. Signed, readable by its holder | When a page or an application asks for it. Lifetime 300 seconds, `org.apereo.portal.security.oauth.IdTokenFactory.timeoutSeconds` |
| CAS or another sign-on service | The address of the portal page | At sign-in and sign-out |
| LDAP or a database of attributes | The user name | At sign-in and when an attribute is looked up |
| Mail server | Name, email address and a link | Password reset for local accounts |
| Learning record store (xAPI) | Name, email address and activity | Only with `org.apereo.portal.tincan-api.enabled=true` |
| Remote search | The search text. No cookie and no user name | Only for `org.apereo.portal.search.remote.providers` |
| Google Analytics | Page and portlet views, and the browser's address | Only if you configure that portlet |

## Give a user their data

Run these commands in uPortal-start. The `user` file of a local account has the password hash, so
remove that line before you give the file to anyone.

```sh
./gradlew dataExport -Dtype=user -Dsysid=<user name> -Ddir=<folder>
./gradlew dataExport -Dtype=layout -Dsysid=<user name> -Ddir=<folder>
./gradlew dataExport -Dtype=profile "-Dsysid=<user name>|default" -Ddir=<folder>
./gradlew dataExport -Dtype=permission-set -Ddir=<folder>
./gradlew dataExport -Dtype=group-membership -Ddir=<folder>
```

The `user` file is empty except for the name when the attributes come from LDAP. The last two commands export every
user and group, so pick out the lines of one person.

These have no export: ratings and reviews, portlet lists, language, profile choice, events and the
tables of the bundled portlets. Read them with SQL.

## Delete a user

| Way | What it deletes |
| --- | --- |
| User Administration, Remove | The local account with its password and attributes. The page lists what stays |
| `deleteUser` of the portal shell, `portalShellBuildHelper.deleteUser('data-delete', '<user name>')` | The local account, `UP_USER`, layout, profiles, language, portlet preferences, theme settings, permissions, memberships, ratings, portlet lists and profile choice |
| `DELETE /api/entity/user/<user name>`, or `dataDelete` with the type `user` | The same as `deleteUser`. They refuse the owner of a layout fragment |

uPortal-start has no Gradle task for `deleteUser`. After each of the last two, these rows are still
there. Delete them with SQL after a backup:

* `UP_ANALYTICS_EVENTS`, by `USER_NAME`, if you turned it on
* the tables of the bundled portlets

The portal's own jobs delete the rows of raw events and the names kept for the counts after the times in the table of events. Backups and logs
keep the name until you delete them. If the person can still sign in, the portal makes a new user at
the next sign-in.

## Checks made

In December 2026, in a portal built from the code of 6.0 before its release, a user signed in, rated
a portlet, made a list, changed the language and added a favorite. The rows were counted before and
after each way to delete. The first run of the purge, the values of the cookies and the ID token
were read in the same portal. `UP_PROFILE_SELECTION`, the portlet tables, Redis, LDAP, CAS, xAPI and
Google Analytics were only read in the code or the schema. So was the export of permissions and
memberships.
