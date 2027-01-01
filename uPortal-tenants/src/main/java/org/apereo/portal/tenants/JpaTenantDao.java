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
package org.apereo.portal.tenants;

import com.google.common.base.Function;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.ParameterExpression;
import jakarta.persistence.criteria.Root;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.apereo.portal.dao.usertype.FunctionalNameType;
import org.apereo.portal.jpa.BasePortalJpaDao;
import org.springframework.stereotype.Repository;

@Repository
/* package-private */ class JpaTenantDao extends BasePortalJpaDao implements ITenantDao {

    private CriteriaQuery<JpaTenant> allTenantsQuery;
    private CriteriaQuery<JpaTenant> tenantByNameQuery;
    private CriteriaQuery<JpaTenant> tenantByFNameQuery;
    private ParameterExpression<String> nameParameter;
    private ParameterExpression<String> fnameParameter;

    @Override
    public void afterPropertiesSet() throws Exception {
        nameParameter = createParameterExpression(String.class, "name");
        fnameParameter = createParameterExpression(String.class, "fname");

        allTenantsQuery =
                createCriteriaQuery(
                        new Function<CriteriaBuilder, CriteriaQuery<JpaTenant>>() {
                            @Override
                            public CriteriaQuery<JpaTenant> apply(CriteriaBuilder cb) {
                                final CriteriaQuery<JpaTenant> result =
                                        cb.createQuery(JpaTenant.class);
                                Root<JpaTenant> root = result.from(JpaTenant.class);
                                result.orderBy(cb.asc(root.get(JpaTenant_.name)));
                                return result;
                            }
                        });
        tenantByNameQuery =
                createCriteriaQuery(
                        new Function<CriteriaBuilder, CriteriaQuery<JpaTenant>>() {
                            @Override
                            public CriteriaQuery<JpaTenant> apply(CriteriaBuilder cb) {
                                final CriteriaQuery<JpaTenant> result =
                                        cb.createQuery(JpaTenant.class);
                                Root<JpaTenant> root = result.from(JpaTenant.class);
                                result.where(cb.equal(root.get(JpaTenant_.name), nameParameter));
                                return result;
                            }
                        });
        tenantByFNameQuery =
                createCriteriaQuery(
                        new Function<CriteriaBuilder, CriteriaQuery<JpaTenant>>() {
                            @Override
                            public CriteriaQuery<JpaTenant> apply(CriteriaBuilder cb) {
                                final CriteriaQuery<JpaTenant> result =
                                        cb.createQuery(JpaTenant.class);
                                Root<JpaTenant> root = result.from(JpaTenant.class);
                                result.where(cb.equal(root.get(JpaTenant_.fname), fnameParameter));
                                return result;
                            }
                        });
    }

    @Override
    public Set<ITenant> getAllTenants() {
        final TypedQuery<JpaTenant> query = createCachedQuery(allTenantsQuery);
        final List<JpaTenant> resultList = query.getResultList();
        return new HashSet<ITenant>(resultList);
    }

    @Override
    public ITenant getTenantByName(String name) {
        final TypedQuery<JpaTenant> query = createCachedQuery(tenantByNameQuery);
        query.setParameter(nameParameter, name);
        final List<JpaTenant> list = query.getResultList();
        if (list.size() == 0) {
            final String msg = "Tenant not found with name:  " + name;
            throw new IllegalArgumentException(msg);
        }
        return list.get(0);
    }

    @Override
    public ITenant getTenantByFName(String fname) {
        // A query with an invalid fname fails with a PersistenceException. No tenant can have one,
        // so the answer is the same as for an fname that no tenant has.
        if (!FunctionalNameType.isValid(fname)) {
            throw tenantNotFound(fname);
        }
        final TypedQuery<JpaTenant> query = createCachedQuery(tenantByFNameQuery);
        query.setParameter(fnameParameter, fname);
        final List<JpaTenant> list = query.getResultList();
        if (list.size() == 0) {
            throw tenantNotFound(fname);
        }
        return list.get(0);
    }

    private static IllegalArgumentException tenantNotFound(String fname) {
        return new IllegalArgumentException("Tenant not found with fname:  " + fname);
    }

    @Override
    public ITenant instantiate() {
        return new JpaTenant();
    }

    @Override
    @PortalTransactional
    public void createOrUpdateTenant(ITenant tenant) {

        EntityManager entityManager = getEntityManager();

        // Assertions
        if (tenant instanceof JpaTenant) {
            final ITenant persistentTenant;
            if (entityManager.contains(tenant)) {
                persistentTenant = tenant;
            } else {
                persistentTenant = entityManager.merge(tenant);
            }
            entityManager.persist(persistentTenant);
        } else {
            // This object is not supported by this DAO
            final String msg =
                    "The specified tenant is not an instanceof JpaTenant:  " + tenant.getFname();
            throw new IllegalArgumentException(msg);
        }
    }

    @Override
    @PortalTransactional
    public void removeTenant(ITenant tenant) {

        // Assertions
        if (tenant.getId() == -1) {
            final String msg = "The specified tenant does not exist:  " + tenant.getFname();
            throw new IllegalArgumentException(msg);
        }

        // The rollback of an earlier step in the same request detaches the tenant
        final EntityManager entityManager = getEntityManager();
        entityManager.remove(entityManager.contains(tenant) ? tenant : entityManager.merge(tenant));
    }
}
