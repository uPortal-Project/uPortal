## Next Release

- A user who has no saved layout, but whose `*.profile.xml` file was imported, no longer gets error 500 at sign-in. The
  user gets the default layout, and the first change is saved. An export writes such a file for every stored profile,
  so the import of a complete export could shut out many users. This also helps users whose profiles you imported
  before. For the owner of a fragment, import the `*.fragment-layout.xml` file as well as the profile. Until then, the
  owner and the people in the fragment's audience still can't sign in, and the log has the owner's name. If you import
  the layout while the portal runs, it can take 10 minutes until they can.
- All profiles of a user, such as the desktop and the mobile one, now use the user's one layout. This has a side effect
  for a user who chose _Reset My Layout_ before this release and has made no change since: if another profile of the
  user still has the old layout, the user gets it back. The user can reset the layout again, which now covers all
  profiles. To keep the resets, run this query before the first start of this release:
    ```sql
    SELECT DISTINCT U.USER_ID, U.USER_NAME
      FROM UP_USER U
      JOIN UP_USER_PROFILE P ON P.USER_ID = U.USER_ID
      JOIN UP_USER_PROFILE O ON O.USER_ID = U.USER_ID
     WHERE P.PROFILE_FNAME = 'default' AND COALESCE(P.LAYOUT_ID, 0) = 0 AND O.LAYOUT_ID <> 0
    ```
  It also finds users who never reset anything, such as those who changed their layout only in another profile. The
  database doesn't tell them apart, so don't change all of them. For a user who wants the reset, run
  `UPDATE UP_USER_PROFILE SET LAYOUT_ID = 0 WHERE USER_ID = ?` with the user's id. Don't run it after the first start,
  because the layout can have new changes by then.
- users can sign in to a local account with their name in another case on MariaDB, MySQL and SQL Server,
  such as `Student` for the account `student`. Those databases find the account, but users got the
  sign-in page again, although the password was right. The session has the name of the account, so
  groups and permissions need that spelling. A name in another case that CAS or `REMOTE_USER` gives
  still fails if that user has a local account.

## v5.17.3

- substantial frontend modernization landed in [#2915](https://github.com/uPortal-Project/uPortal/pull/2915):
  Bootstrap 3 → 5, jQuery upgraded, LESS → SCSS, and Fluid Infusion
  removed from the `respondr` skin. **Customized skins will need
  updating** — review your overrides under
  `uPortal-webapp/src/main/webapp/media/skins/` for `.less` files
  (now `.scss`), Bootstrap 3/4 class names, and any direct uses of the
  Fluid library.

## v5.17.2

- **Java 11 is now the minimum required version.** `sourceCompatibility`
  was bumped from `1.8` to `11` in `build.gradle`. Deployers running
  Java 8 must upgrade their JVM before deploying this release. The
  bump was driven by a CVE fix in a transitive dependency that
  required Java 11; uPortal-start's Tomcat runtime should already be
  on Java 11.

## v5.15.2

- new external storage option (Redis) for sessions; see `README.md` under new uPortal-session submodule

## v5.15.0

- new cache, org.apereo.portal.i18n.RDBMLocaleStore.userLocales in `ehcache.xml`/`ehcache-no-jgroups.xml`
    ```xml
         <!--
         | Caches Window State Collection -
         | - Many-to-One join of StyleSheet and Window State
         | - not replicated - represents local file system data
         +-->
        <cache name="org.apereo.portal.portlet.registry.PersistentPortletEntityWrapper.windowStates"
            eternal="false" maxElementsInMemory="50" overflowToDisk="false" diskPersistent="false"
            timeToIdleSeconds="0" timeToLiveSeconds="1800" memoryStoreEvictionPolicy="LRU" statistics="true" />

        <!--
         | Caches search results from findParentGroups() in RDBMEntityGroupStore.
         | - 1 x search criteria
         +-->
        <cache name="org.apereo.portal.groups.RDBMEntityGroupStore.parentGroupEntity"
            eternal="false" maxElementsInMemory="500" overflowToDisk="false" diskPersistent="false"
            timeToIdleSeconds="0" timeToLiveSeconds="300" memoryStoreEvictionPolicy="LRU" statistics="true" >
            <cacheEventListenerFactory class="org.apereo.portal.utils.cache.SpringCacheEventListenerFactory" properties="beanName=insufficientSizeCacheEventListener" listenFor="local" />
        </cache>

        <!--
         | Caches search results from findParentGroups() in RDBMEntityGroupStore.
         | - 1 x search criteria
         +-->
        <cache name="org.apereo.portal.groups.RDBMEntityGroupStore.parentGroupEntityGroup"
            eternal="false" maxElementsInMemory="500" overflowToDisk="false" diskPersistent="false"
            timeToIdleSeconds="0" timeToLiveSeconds="300" memoryStoreEvictionPolicy="LRU" statistics="true" >
            <cacheEventListenerFactory class="org.apereo.portal.utils.cache.SpringCacheEventListenerFactory" properties="beanName=insufficientSizeCacheEventListener" listenFor="local" />
        </cache>

        <!--
         | Caches person locale
         | - 1 per person
         +-->
        <cache name="org.apereo.portal.i18n.RDBMLocaleStore.userLocales"
               eternal="false" maxElementsInMemory="2000" overflowToDisk="false" diskPersistent="false"
               timeToIdleSeconds="0" timeToLiveSeconds="600" memoryStoreEvictionPolicy="LRU" statistics="true"/>
    ```

- new property, org.apereo.portal.rest.search.PortletsSearchStrategy.displayFavoriteFlag in `portal.properties`
    ```properties
    ##
    ## Flag to enable or disable the display of the favorite flag in the results
    ##
    org.apereo.portal.rest.search.PortletsSearchStrategy.displayFavoriteFlag:true
    ```

## v5.14.0

- new properties, HTTP Security Headers in `security.properties`
    ```properties
    ##
    ## Tomcat HTTP Security Headers
    ##

    # antiClickJackingEnabled:  X-Frame-Options header
    sec.anti.click.jacking.enabled=false
    # X-Frame-Options: deny, sameorigin, allow-from
    sec.anti.click.jacking.options=sameorigin
    # If allow-from is selected above, add URI
    sec.anti.click.jacking.uri=

    # Content-Security-Policy: default-src, script-src, style-src, img-src
    # See more details at: https://content-security-policy.com/
    sec.content.sec.policy.enabled=false
    sec.content.sec.policy=default-src 'self'

    # Strict-Transport-Security: max-age=###; includeSubDomains; preload
    sec.hsts.enabled=false
    sec.hsts.maxage.seconds=31536000
    sec.hsts.include.subdomains=true
    sec.hsts.preload=false

    # X-Content-Type-Options: "nosniff" will be used if enabled is set to true
    sec.x.content.type.enabled=false

    # Referrer-Policy available directives to pass include:
    # See more details at: https://developer.mozilla.org/en-US/docs/Web/HTTP/Headers/Referrer-Policy
    sec.referrer.policy.enabled=false
    sec.referrer.policy=no-referrer
    ```

v5.13.1
- N/A

v5.13.0 - Portlet List, Analytics Event
- new table, UP_PORTLET_LIST for PortletList.java in uPortal-api-rest module
- new table, UP_PORTLET_LIST_ITEM for PortletListItem.java in uPortal-api-rest module
- new property, events.analytics.log.level in `portal.properties`
    ```properties
    ##
    ## Configure which analytics events (e.g. link clicks) are saved based on the the following:
    ## - NONE - no events are recorded
    ## - AUTHENTICATED - only record events from known users
    ## - ALL - record events from all users, including guest/anonymous users
    #events.analytics.log.level:NONE
    ```
- new property, org.apereo.portal.events.LoginEvent.captureUserIpAddresses in `portal.properties`
    ```properties
    ##
    ## Configure Login Events (raw) to capture user IP addresses. This is not included in aggregation.
    ## N.B. This raises privacy concerns and should only be enabled after very careful consideration.
    org.apereo.portal.events.LoginEvent.captureUserIpAddresses=false
    ```

v5.12.0
- N/A

v5.11.1
- new property, org.apereo.portal.ehcache.filename in `portal.properties`
    ```properties
    ##
    ## Configure which file in the properties/ directory in the classpath for ehcache.
    ## This is often used to selected between the default ehcache.xml file with JGroups
    ## vs. the ehache-no-jgroups.xml file that has JGroups removed.
    #
    #org.apereo.portal.ehcache.filename:ehcache.xml
    ```

v5.11.0
- fixed table reference, UP_PORTLET_MDATA -> UP_PORTLET_DEF_MDATA for PortletLocalizationData.java in uPortal-content-portlet module

v5.10.0
- new properties, PersonalizationFilter in `portal.properties`
    ```properties
    # Personalization
    # ---------------
    # Disabled by default
    #
    # org.apereo.portal.utils.web.PersonalizationFilter.enable=false

    # `prefix` and `pattern` are combined to define how the placement tokens
    # appear in the portlet-definitions, such as:
    #   `<desc>Bookmarks for @up@apereo.displayName@up@</desc>`
    #
    # org.apereo.portal.utils.personalize.PersonalizerImpl.prefix=apereo.
    # org.apereo.portal.utils.personalize.PersonalizerImpl.pattern=@up@(.*?)@up@
    ```

v5.9.0
- new property, org.apereo.portal.portlet.worker.threadPool.queueSize in `portal.properties`
    ```properties
    ##
    ## Portlet worker thread pool queue max size
    ##
    #org.apereo.portal.portlet.worker.threadPool.queueSize=0
    ```

v5.8.2
- replace property, cas.authenticationFilter.service with portal.allServerNames in `security.properties`
    ```properties
    # All server names values for multi server name management, separator is a space
    # This property should be set/overridden in PORTAL_HOME/uPortal.properties
    # Example: portal1.univ.edu portal2.univ.edu
    portal.allServerNames=${portal.server}
    ```
- new property, org.apereo.portal.index.relativePath in `portal.properties`
    ```properties
    # Search Indexing
    # ---------------
    # Search indexing was introduced in v5.5.0. To disable indexing, uncomment
    # and set the value of this property to "#{null}" (without double quotes)
    #
    #org.apereo.portal.index.relativePath=/WEB-INF/index
    ```

v5.8.1
- new cache, org.apereo.portal.groups.RDBMEntityGroupStore.search in `ehcache.xml`/`ehcache-no-jgroups.xml`
    ```xml
        <!--
         | Caches search results from searchForGroups() in RDBMEntityGroupStore.
         | - 1 x search criteria
         +-->
        <cache name="org.apereo.portal.groups.RDBMEntityGroupStore.search"
            eternal="false" maxElementsInMemory="500" overflowToDisk="false" diskPersistent="false"
            timeToIdleSeconds="0" timeToLiveSeconds="300" memoryStoreEvictionPolicy="LRU" statistics="true" >
            <cacheEventListenerFactory class="org.apereo.portal.utils.cache.SpringCacheEventListenerFactory" properties="beanName=insufficientSizeCacheEventListener" listenFor="local" />
        </cache>
    ```

v5.8.0
- new property, cas.ticketValidationFilter.encodeServiceUrl in `security.properties`
    ```properties
    ## Some CAS servers, like the CAS server in uPortal-start can not handle encoded service URLs.
    ## Set the following property to false to disable encoding of service URLs.
    ## See https://groups.google.com/a/apereo.org/d/msg/uportal-user/44Uw1YP8_Mg/hLaTlEVZFAAJ
    ## for the discussion regarding this property
    #
    #cas.ticketValidationFilter.encodeServiceUrl=true
    ```
- new property, org.apereo.portal.rest.search.PortletsSearchStrategy.displayScore in `portal.properties`
    ```properties
    ##
    ## Flag to enable or disable the display the the search strategy score of the results
    ##
    org.apereo.portal.rest.search.PortletsSearchStrategy.displayScore:true
    ```

v5.7.1
- N/A

v5.7.0
- N/A

v5.6.1
- N/A




