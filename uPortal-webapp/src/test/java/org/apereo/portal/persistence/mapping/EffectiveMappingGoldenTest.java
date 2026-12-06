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
package org.apereo.portal.persistence.mapping;

import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.UnaryOperator;
import javax.sql.DataSource;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.apereo.portal.test.golden.DatabaseVendor;
import org.apereo.portal.test.golden.GoldenFiles;
import org.hibernate.cache.spi.access.CachedDomainDataAccess;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.id.IdentifierGenerator;
import org.hibernate.id.enhanced.SequenceStyleGenerator;
import org.hibernate.id.enhanced.TableGenerator;
import org.hibernate.persister.collection.CollectionPersister;
import org.hibernate.persister.entity.EntityPersister;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;

/**
 * The mapping Hibernate builds from uPortal's annotations, as Hibernate reports it: for each entity
 * its root, its second-level cache region and access type, its natural id cache, and its id
 * generator with the sequence or table, increment and optimizer; for each collection its cache.
 *
 * <p>A Hibernate upgrade can change these for the same annotations without any test failing:
 * Hibernate 5.6 stopped caching the subclasses of a cached root that had their own {@code @Cache}
 * (MOD-I437), which only the query budgets found, after the landing. With this golden such a change
 * shows as a diff on the topic's own push. Re-record it on purpose as {@link GoldenFiles} says.
 *
 * <p>The lines don't depend on the database: the region names, generator names and increments come
 * from the annotations. Whether a generator is a real sequence or a one-row table depends on the
 * dialect, so it isn't recorded.
 */
@RunWith(SpringJUnit4ClassRunner.class)
@ContextConfiguration(locations = "classpath:jpaPortalSecondLevelCacheTestContext.xml")
public class EffectiveMappingGoldenTest extends BasePortalJpaDaoTest {

    private static final String GOLDEN = "mapping/PortalDb.txt";

    @Autowired
    @Qualifier("PortalDb")
    private DataSource dataSource;

    @Test
    public void theMappingIsTheRecordedOne() {
        final SessionFactoryImplementor sessionFactory =
                getEntityManager()
                        .getEntityManagerFactory()
                        .unwrap(SessionFactoryImplementor.class);
        final List<String> lines = new ArrayList<>();
        for (EntityPersister persister :
                sessionFactory.getMetamodel().entityPersisters().values()) {
            lines.add(entity(persister));
        }
        for (CollectionPersister persister :
                sessionFactory.getMetamodel().collectionPersisters().values()) {
            lines.add(
                    "collection "
                            + persister.getRole()
                            + " cache="
                            + (persister.hasCache()
                                    ? cache(persister.getCacheAccessStrategy())
                                    : "none"));
        }
        Collections.sort(lines);
        assertTrue("Found only " + lines.size() + " entities and collections", lines.size() > 50);

        GoldenFiles.verify(
                GOLDEN,
                lines,
                DatabaseVendor.of(dataSource),
                "Hibernate's mapping of the PortalDb persistence unit",
                UnaryOperator.identity());
    }

    private static String entity(EntityPersister persister) {
        return "entity "
                + persister.getEntityName()
                + " root="
                + persister.getRootEntityName()
                + " cache="
                + (persister.canReadFromCache() && persister.canWriteToCache()
                        ? cache(persister.getCacheAccessStrategy())
                        : "none")
                + " naturalIdCache="
                + (persister.hasNaturalIdCache()
                        ? cache(persister.getNaturalIdCacheAccessStrategy())
                        : "none")
                + " versioned="
                + persister.isVersioned()
                + " mutable="
                + persister.isMutable()
                + " id="
                + generator(persister.getIdentifierGenerator());
    }

    /**
     * The region and the class that implements the access strategy. The class, because Hibernate
     * 5.6's {@code CollectionNonStrictReadWriteAccess.getAccessType()} answers READ_WRITE.
     */
    private static String cache(CachedDomainDataAccess access) {
        return access.getRegion().getName() + "/" + access.getClass().getSimpleName();
    }

    private static String generator(IdentifierGenerator generator) {
        if (generator instanceof SequenceStyleGenerator) {
            final SequenceStyleGenerator sequence = (SequenceStyleGenerator) generator;
            return "sequence-style("
                    + sequence.getDatabaseStructure().getName()
                    + " initial="
                    + sequence.getDatabaseStructure().getInitialValue()
                    + " increment="
                    + sequence.getDatabaseStructure().getIncrementSize()
                    + " optimizer="
                    + sequence.getOptimizer().getClass().getSimpleName()
                    + ")";
        }
        if (generator instanceof TableGenerator) {
            final TableGenerator table = (TableGenerator) generator;
            return "table("
                    + table.getTableName()
                    + " segment="
                    + table.getSegmentValue()
                    + " initial="
                    + table.getInitialValue()
                    + " increment="
                    + table.getIncrementSize()
                    + " optimizer="
                    + table.getOptimizer().getClass().getSimpleName()
                    + ")";
        }
        return generator == null ? "none" : generator.getClass().getSimpleName();
    }
}
