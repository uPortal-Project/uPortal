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
package org.apereo.portal.utils.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;

import jakarta.persistence.EntityManagerFactory;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectOutputStream;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.apereo.portal.cache.hibernate.InvalidatingRegionFactory;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.apereo.portal.cache.invalidation.ReplicationMode;
import org.apereo.portal.cache.invalidation.TwoLinkedServers;
import org.apereo.portal.dao.portletlist.IPortletListDao;
import org.apereo.portal.events.aggr.dao.DateDimensionDao;
import org.apereo.portal.events.aggr.dao.IEventAggregationManagementDao;
import org.apereo.portal.events.aggr.dao.TimeDimensionDao;
import org.apereo.portal.events.aggr.groups.AggregatedGroupLookupDao;
import org.apereo.portal.events.aggr.login.LoginPortalEventAggregator;
import org.apereo.portal.events.aggr.portlets.AggregatedPortletLookupDao;
import org.apereo.portal.events.aggr.tabs.AggregatedTabLookupDao;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupDefinition;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupDefinitionDao;
import org.apereo.portal.i18n.dao.IMessageDao;
import org.apereo.portal.layout.dao.IStylesheetDescriptorDao;
import org.apereo.portal.layout.dao.IStylesheetUserPreferencesDao;
import org.apereo.portal.layout.dlm.IFragmentDefinitionDao;
import org.apereo.portal.layout.om.IStylesheetDescriptor;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.persondir.ILocalAccountDao;
import org.apereo.portal.persondir.LocalAccountQuery;
import org.apereo.portal.portlet.dao.IMarketplaceRatingDao;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.dao.IPortletEntityDao;
import org.apereo.portal.portlet.dao.IPortletTypeDao;
import org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.tenants.ITenant;
import org.apereo.portal.test.golden.PersistenceUnits;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.support.GenericXmlApplicationContext;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Every key that a replicated Hibernate region holds can be serialized.
 *
 * <p>A removal whose key can't be serialized is sent as a clear, so it empties the whole cache on
 * the other servers. The key of a cached query holds the Hibernate type of each of the query's
 * parameters, and the type of an attribute with a JPA converter can't be serialized.
 *
 * <p>The portal's DAOs run here with the query cache on, on the caches of cache-regions.properties
 * on one server.
 */
public class ReplicatedKeySerializationTest {

    /** Entity manager factory bean -> hibernate.cache.region_prefix */
    private static final Map<String, String> UNITS = new HashMap<>();

    static {
        UNITS.put("PortalDbEntityManagerFactory", "");
        UNITS.put("AggrEventsDbEntityManagerFactory", "AggrEvents");
    }

    /** The caches with a key, and those with a key that can't be serialized and why. */
    private final Set<String> withKeys = new TreeSet<>();

    private final Map<String, String> notSerializable = new TreeMap<>();

    @Test
    public void everyKeyOfAReplicatedRegionCanBeSerialized() throws IOException {
        run("goldenDaoTestContext.xml", "PortalDbEntityManagerFactory", this::portal);
        run(
                "goldenAggregationTestContext.xml",
                "AggrEventsDbEntityManagerFactory",
                this::aggregation);

        // Guard: each region of a cached query was filled, so none is skipped unseen
        final Set<String> unused = new TreeSet<>();
        for (final String root : HibernateCacheRegionsTest.rootsOfCachedQueries()) {
            if (withKeys.stream().noneMatch(name -> name.endsWith("." + root + ".Query"))) {
                unused.add(root);
            }
        }
        assertEquals(
                new TreeSet<String>(),
                unused,
                "Query roots without a query here. Call their DAO's cached queries in this test");

        assertEquals(
                "",
                String.join("\n", notSerializable.values()),
                "Replicated caches with a key that can't be serialized. A removal of such a key"
                        + " empties the cache on the other servers. Set cluster=local in"
                        + " cache-regions.properties, or make the key serializable");
    }

    /** Runs each cached query of the PortalDb DAOs, and stores entities with natural ids. */
    private void portal(GenericXmlApplicationContext ctx) {
        final IPortletTypeDao types = ctx.getBean(IPortletTypeDao.class);
        final IPortletDefinitionDao definitions = ctx.getBean(IPortletDefinitionDao.class);
        final IPortletEntityDao entities = ctx.getBean(IPortletEntityDao.class);
        final IPortletDefinition weather =
                definitions.savePortletDefinition(
                        new PortletDefinitionImpl(
                                types.createPortletType("Portlet", "/portlet.cpd.xml"),
                                "weather",
                                "Weather",
                                "Weather",
                                "/weather",
                                "weather-portlet",
                                false));
        types.getPortletTypes();
        types.getPortletType("Portlet");
        definitions.getPortletDefinitions();
        definitions.getPortletDefinitionByFname("weather");
        definitions.getPortletDefinitionByName("Weather");
        definitions.searchForPortlets("wea", IPortletDefinitionDao.SearchMatch.STARTS_WITH);
        entities.createPortletEntity(weather.getPortletDefinitionId(), "n10", 1);
        entities.getPortletEntity("n10", 1);
        entities.getPortletEntities(weather.getPortletDefinitionId());
        entities.getPortletEntitiesForUser(1);
        ctx.getBean(IMarketplaceRatingDao.class).getAllRatings();

        final IMessageDao messages = ctx.getBean(IMessageDao.class);
        messages.createMessage("greeting", Locale.ENGLISH, "Hello");
        messages.getMessage("greeting", Locale.ENGLISH);
        messages.getMessagesByCode("greeting");
        messages.getMessagesByLocale(Locale.ENGLISH);
        messages.getCodes();

        final IStylesheetDescriptorDao descriptors = ctx.getBean(IStylesheetDescriptorDao.class);
        final IStylesheetUserPreferencesDao preferences =
                ctx.getBean(IStylesheetUserPreferencesDao.class);
        final IStylesheetDescriptor descriptor =
                descriptors.createStylesheetDescriptor("Respondr", "classpath:/respondr.xsl");
        descriptors.getStylesheetDescriptors();
        descriptors.getStylesheetDescriptorByName("Respondr");
        preferences.createStylesheetUserPreferences(descriptor, 7, 1);
        preferences.getStylesheetUserPreferences();
        preferences.getStylesheetUserPreferencesForUser(7);
        preferences.getStylesheetUserPreferences(descriptor, 7, 1);

        final IFragmentDefinitionDao fragments = ctx.getBean(IFragmentDefinitionDao.class);
        fragments.getAllFragments();
        fragments.getFragmentDefinition("News");
        fragments.getFragmentDefinitionByOwner("news-lo");

        final ILocalAccountDao accounts = ctx.getBean(ILocalAccountDao.class);
        accounts.createPerson("alice");
        accounts.getPerson("alice");
        accounts.getAllAccounts();
        accounts.getCurrentAttributeNames();
        final LocalAccountQuery query = new LocalAccountQuery();
        query.setUserName("alice");
        query.setAttribute("mail", Collections.singletonList("example"));
        accounts.getPeople(query);

        final IPermissionOwnerDao owners = ctx.getBean(IPermissionOwnerDao.class);
        owners.getOrCreatePermissionOwner("uPortal", "UP_PORTAL");
        owners.getPermissionOwner("UP_PORTAL");
        owners.getAllPermissionOwners();

        // ITenantDao isn't public
        final Object tenants = ctx.getBean("tenantDao");
        final ITenant tenant = ReflectionTestUtils.invokeMethod(tenants, "instantiate");
        tenant.setName("Default");
        tenant.setFname("default");
        ReflectionTestUtils.invokeMethod(tenants, "createOrUpdateTenant", tenant);
        ReflectionTestUtils.invokeMethod(tenants, "getAllTenants");
        ReflectionTestUtils.invokeMethod(tenants, "getTenantByName", "Default");
        ReflectionTestUtils.invokeMethod(tenants, "getTenantByFName", "default");

        final IPersonAttributesGroupDefinitionDao groups =
                ctx.getBean(IPersonAttributesGroupDefinitionDao.class);
        final IPersonAttributesGroupDefinition students =
                groups.createPersonAttributesGroupDefinition("Students", "All students");
        groups.getPersonAttributesGroupDefinitions();
        groups.getPersonAttributesGroupDefinitionByName("Students");
        groups.getParentPersonAttributesGroupDefinitions(students);

        final IPortletListDao lists = ctx.getBean(IPortletListDao.class);
        lists.getPortletLists();
        lists.getPortletLists("alice");
        lists.getPortletList("no-such-id");
    }

    /** Runs each cached query of the AggrEventsDb DAOs, and stores entities with natural ids. */
    private void aggregation(GenericXmlApplicationContext ctx) {
        final DateDimensionDao dates = ctx.getBean(DateDimensionDao.class);
        final LocalDate day = LocalDate.of(2026, 1, 31);
        dates.createDateDimension(day, 0, null);
        dates.getDateDimensionByDate(day);
        dates.getDateDimensions();
        dates.getDateDimensionsBetween(day, day.plusDays(1));
        dates.getNewestDateDimension();
        dates.getOldestDateDimension();

        final TimeDimensionDao times = ctx.getBean(TimeDimensionDao.class);
        times.createTimeDimension(LocalTime.NOON);
        times.getTimeDimensionByTime(LocalTime.NOON);
        times.getTimeDimensions();

        final IEventAggregationManagementDao settings =
                ctx.getBean(IEventAggregationManagementDao.class);
        settings.getAggregatedGroupConfigs();
        settings.getAggregatedGroupConfig(LoginPortalEventAggregator.class);
        settings.getAggregatedIntervalConfigs();
        settings.getAggregatedIntervalConfig(LoginPortalEventAggregator.class);
        settings.getQuartersDetails();
        settings.getAcademicTermDetails();

        ctx.getBean(AggregatedGroupLookupDao.class).getGroupMappings();
        ctx.getBean(AggregatedPortletLookupDao.class).getPortletMappings();
        ctx.getBean(AggregatedTabLookupDao.class).getTabMappings();
    }

    private interface Queries {
        void run(GenericXmlApplicationContext ctx);
    }

    /**
     * Runs the queries in the context, on the portal's caches, and tries to serialize every key
     * they left. The keys are read before the context closes, because a session factory removes its
     * caches when it closes.
     */
    private void run(String context, String entityManagerFactory, Queries queries) {
        final InvalidatingCacheManager cacheManager = TwoLinkedServers.singleServer();
        try (GenericXmlApplicationContext ctx = new GenericXmlApplicationContext()) {
            ctx.load("classpath:" + context);
            ctx.addBeanFactoryPostProcessor(
                    beanFactory ->
                            beanFactory.addBeanPostProcessor(new SecondLevelCacheOn(cacheManager)));
            ctx.refresh();
            final EntityManagerFactory emf =
                    ctx.getBean(entityManagerFactory, EntityManagerFactory.class);
            PersistenceUnits.deleteAll(emf);
            try {
                queries.run(ctx);
                serializeKeys(cacheManager);
            } finally {
                PersistenceUnits.deleteAll(emf);
            }
        } finally {
            cacheManager.close();
        }
    }

    private void serializeKeys(InvalidatingCacheManager cacheManager) {
        for (final String name : cacheManager.getCacheNames()) {
            for (final Object key : cacheManager.getCache(name).getNativeCache().asMap().keySet()) {
                withKeys.add(name);
                try (ObjectOutputStream out = new ObjectOutputStream(new ByteArrayOutputStream())) {
                    out.writeObject(key);
                } catch (IOException e) {
                    if (cacheManager.getCache(name).getRegion().getReplication()
                            == ReplicationMode.LOCAL) {
                        continue;
                    }
                    notSerializable.put(name, name + ": " + e + " in " + key);
                }
            }
        }
    }

    /** The cache settings of persistenceContext.xml and eventPersistenceContext.xml. */
    private static final class SecondLevelCacheOn implements BeanPostProcessor {
        private final InvalidatingCacheManager cacheManager;

        SecondLevelCacheOn(InvalidatingCacheManager cacheManager) {
            this.cacheManager = cacheManager;
        }

        @Override
        public Object postProcessBeforeInitialization(Object bean, String name) {
            final String prefix = UNITS.get(name);
            if (prefix != null) {
                final Map<String, Object> properties =
                        ((LocalContainerEntityManagerFactoryBean) bean).getJpaPropertyMap();
                properties.put("hibernate.cache.use_second_level_cache", "true");
                properties.put("hibernate.cache.use_query_cache", "true");
                properties.put(
                        "hibernate.cache.region.factory_class",
                        new InvalidatingRegionFactory(cacheManager));
                properties.put("hibernate.cache.region_prefix", prefix);
            }
            return bean;
        }
    }
}
