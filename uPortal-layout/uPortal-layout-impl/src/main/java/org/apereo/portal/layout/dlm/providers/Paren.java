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
package org.apereo.portal.layout.dlm.providers;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Converter;
import jakarta.persistence.Entity;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.apereo.portal.layout.dlm.Evaluator;
import org.apereo.portal.layout.dlm.EvaluatorFactory;
import org.apereo.portal.layout.dlm.FragmentDefinition;
import org.apereo.portal.layout.dlm.MissingGroupException;
import org.apereo.portal.security.IPerson;
import org.dom4j.DocumentHelper;
import org.dom4j.Element;
import org.dom4j.QName;

/**
 * @since 2.5
 */
@Entity
public class Paren extends EvaluatorGroup {
    public enum Type {
        OR,
        AND,
        NOT;
    }

    /**
     * Keeps {@code PAREN_TYPE} an integer column with the position of the type. Hibernate gives an
     * enum without a converter a smaller column type.
     */
    @Converter
    public static class TypeColumnConverter implements AttributeConverter<Type, Integer> {
        @Override
        public Integer convertToDatabaseColumn(Type type) {
            return type == null ? null : type.ordinal();
        }

        @Override
        public Type convertToEntityAttribute(Integer position) {
            return position == null ? null : Type.values()[position];
        }
    }

    // Static Members.
    private static Log LOG = LogFactory.getLog(Paren.class);

    // Instance Members.
    @Column(name = "PAREN_TYPE")
    @Convert(converter = TypeColumnConverter.class)
    private Type type = null;

    public Paren() {}

    public Paren(Type t) {
        type = t;
    }

    @Override
    public boolean isApplicable(IPerson toPerson) {
        boolean result = false;
        if (LOG.isDebugEnabled())
            LOG.debug(" >>>> calling paren[" + this + ", op=" + type + "].isApplicable()");

        switch (this.type) {
            case OR:
                result = hasAnswer(toPerson, true);
                break;

            case AND:
                result = !hasAnswer(toPerson, false);
                break;

            case NOT:
                result = !hasAnswer(toPerson, true);
                break;
        }

        if (LOG.isDebugEnabled())
            LOG.debug(" ---- paren[" + this + ", op=" + type + "].isApplicable()=" + result);
        return result;
    }

    /**
     * Whether one of the evaluators gives that answer, which decides the result.
     *
     * @throws MissingGroupException if none does, and some can't tell because their groups are
     *     missing. It names all of these groups.
     */
    private boolean hasAnswer(IPerson person, boolean answer) {
        MissingGroupException missing = null;
        for (Evaluator v : this.evaluators) {
            try {
                if (v.isApplicable(person) == answer) {
                    return true;
                }
            } catch (MissingGroupException e) {
                missing = e.and(missing);
            }
        }
        if (missing != null) {
            throw missing;
        }
        return false;
    }

    @Override
    public void toElement(Element parent) {

        // Assertions.
        if (parent == null) {
            String msg = "Argument 'parent' cannot be null.";
            throw new IllegalArgumentException(msg);
        }

        // NB:  This method behaves vastly different depending on whether
        // the parent of this Paren is an instance of FragmentDefinition.
        Element result = null;
        if (parent.getName().equals("fragment")) {

            // The parent is a fragment, so we render as a <dlm:audience> element...
            QName q = new QName("audience", FragmentDefinition.NAMESPACE);
            result = DocumentHelper.createElement(q);

            // Discover the EvaluatorFactory class...
            result.addAttribute("evaluatorFactory", this.getFactoryClass().getName());

        } else {

            // The parent is *not* a fragment, so we render as a <paren> element...
            result = DocumentHelper.createElement("paren");
            result.addAttribute("mode", this.type.toString());
        }

        // Serialize our children...
        for (Evaluator v : this.evaluators) {
            v.toElement(result);
        }

        // Append ourself...
        parent.add(result);
    }

    @Override
    public Class<? extends EvaluatorFactory> getFactoryClass() {
        return this.evaluators.get(0).getFactoryClass();
    }

    @Override
    public String getSummary() {

        StringBuilder result = new StringBuilder();

        switch (type) {
            case AND:
            case OR:
                String operator = type.equals(Type.AND) ? " && " : " || ";
                for (int i = 0; i < evaluators.size(); i++) {
                    if (i > 0) {
                        result.append(operator);
                    }
                    Evaluator ev = evaluators.get(i);
                    result.append(ev.getSummary());
                }
                if (evaluators.size() > 1) {
                    result.insert(0, "(").append(")");
                }
                break;
            case NOT:
                result.append("!");
                if (!evaluators.isEmpty()) {
                    result.append(evaluators.get(0).getSummary());
                } else {
                    result.append("()");
                }
                break;
            default:
                throw new RuntimeException("Unrecognized Type: " + type);
        }

        return result.toString();
    }
}
