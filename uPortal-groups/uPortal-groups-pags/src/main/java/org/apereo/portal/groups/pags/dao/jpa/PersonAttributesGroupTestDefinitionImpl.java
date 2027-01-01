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
package org.apereo.portal.groups.pags.dao.jpa;

import com.fasterxml.jackson.annotation.JsonBackReference;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.Cacheable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.Objects;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupTestDefinition;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupTestGroupDefinition;
import org.dom4j.DocumentHelper;
import org.dom4j.QName;
import org.hibernate.annotations.Cache;
import org.hibernate.annotations.CacheConcurrencyStrategy;

@EqualsAndHashCode
@ToString
@Entity
@Table(name = "UP_PAGS_TEST")
@SequenceGenerator(name = "UP_PAGS_TEST_GEN", sequenceName = "UP_PAGS_TEST_SEQ", allocationSize = 5)
@Cacheable
@Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
public class PersonAttributesGroupTestDefinitionImpl
        implements IPersonAttributesGroupTestDefinition {
    public PersonAttributesGroupTestDefinitionImpl() {
        super();
    }

    public PersonAttributesGroupTestDefinitionImpl(
            IPersonAttributesGroupTestGroupDefinition testGroup,
            String attributeName,
            String testerClass,
            String testValue) {
        super();
        this.testGroup = testGroup;
        this.attributeName = attributeName;
        this.testerClass = testerClass;
        this.testValue = testValue;
    }

    @Id
    @GeneratedValue(generator = "UP_PAGS_TEST_GEN")
    @Column(name = "PAGS_TEST_ID")
    @EqualsAndHashCode.Exclude
    private long id = -1L;

    @Version
    @EqualsAndHashCode.Exclude
    @Column(name = "ENTITY_VERSION")
    private long entityVersion;

    @Column(name = "ATTRIBUTE_NAME", length = 500, nullable = true)
    private String attributeName;

    @Column(name = "TESTER_CLASS", length = 500, nullable = true)
    private String testerClass;

    @Column(name = "TEST_VALUE", length = 500, nullable = true)
    private String testValue;

    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    @ManyToOne(
            fetch = FetchType.EAGER,
            targetEntity = PersonAttributesGroupTestGroupDefinitionImpl.class)
    @JoinColumn(name = "PAGS_TEST_GROUP_ID", nullable = false)
    @JsonBackReference // Addresses infinite recursion by excluding from serialization
    private IPersonAttributesGroupTestGroupDefinition testGroup;

    @Override
    @JsonIgnore
    public long getId() {
        return id;
    }

    @Override
    public String getAttributeName() {
        return this.attributeName;
    }

    @Override
    public void setAttributeName(String attributeName) {
        this.attributeName = attributeName;
    }

    @Override
    public String getTesterClassName() {
        return this.testerClass;
    }

    @Override
    public void setTesterClassName(String className) {
        this.testerClass = className;
    }

    @Override
    public String getTestValue() {
        return this.testValue;
    }

    @Override
    public void setTestValue(String testValue) {
        this.testValue = testValue;
    }

    @Override
    public IPersonAttributesGroupTestGroupDefinition getTestGroup() {
        return testGroup;
    }

    @Override
    public void setTestGroup(IPersonAttributesGroupTestGroupDefinition testGroup) {
        this.testGroup = testGroup;
    }

    @Override
    public void toElement(org.dom4j.Element parent) {

        if (parent == null) {
            String msg = "Argument 'parent' cannot be null.";
            throw new IllegalArgumentException(msg);
        }

        org.dom4j.Element elementTest = DocumentHelper.createElement(new QName("test"));
        // Oracle reads an empty string back as null; dom4j refuses null text
        elementTest.addElement("attribute-name").addText(Objects.toString(getAttributeName(), ""));
        elementTest.addElement("tester-class").addText(Objects.toString(getTesterClassName(), ""));
        elementTest.addElement("test-value").addText(Objects.toString(getTestValue(), ""));
        parent.add(elementTest);
    }
}
