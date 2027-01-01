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
package org.apereo.portal.layout.dlm;

import jakarta.persistence.Cacheable;
import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorColumn;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.apereo.portal.security.IPerson;
import org.dom4j.Element;
import org.hibernate.annotations.Cache;
import org.hibernate.annotations.CacheConcurrencyStrategy;

/**
 * @since 2.5
 */
@Entity
@Table(name = "UP_DLM_EVALUATOR")
@SequenceGenerator(
        name = "UP_DLM_EVALUATOR_GEN",
        sequenceName = "UP_DLM_EVALUATOR_SEQ",
        allocationSize = 1)
@Cacheable
@Cache(usage = CacheConcurrencyStrategy.NONSTRICT_READ_WRITE)
@Inheritance(strategy = InheritanceType.SINGLE_TABLE)
@DiscriminatorColumn(name = "EVALUATOR_TYPE")
public abstract class Evaluator {

    /**
     * The id of an evaluator that isn't stored. It has to be the default of a long: this class is
     * abstract, so Hibernate can't create one to see which id a new object has, and takes one with
     * another id for a detached object.
     */
    private static final long UNSAVED_ID = 0L;

    @Id
    @GeneratedValue(generator = "UP_DLM_EVALUATOR_GEN")
    @Column(name = "EVALUATOR_ID")
    private final long evaluatorId;

    @Version
    @Column(name = "ENTITY_VERSION")
    private final long entityVersion;

    public Evaluator() {
        evaluatorId = UNSAVED_ID;
        entityVersion = -1;
    }

    /**
     * @return the id, or -1 if the evaluator isn't stored
     */
    public long getId() {
        return evaluatorId == UNSAVED_ID ? -1L : evaluatorId;
    }

    public abstract boolean isApplicable(IPerson person);

    /**
     * Serializes this {@link Evaluator} into the same XML format supported by dlm.xml. <b>NOTE:</b>
     * this method will only yield usable XML if invoked on an instance of {@link
     * FragmentDefinition}; all other subclasses will return only XML fragments.
     *
     * @param parent The XML structure (starting with &lt;dlm:fragment&gt;) so far
     */
    public abstract void toElement(Element parent);

    public abstract Class<? extends EvaluatorFactory> getFactoryClass();

    /**
     * Provides a one-line, human-readable description of the users who are members of the fragment
     * audience based on this {@link Evaluator}.
     *
     * @return A short description of what this {@link Evaluator} does
     */
    public abstract String getSummary();
}
