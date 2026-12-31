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

import static org.junit.jupiter.api.Assertions.*;

import org.apereo.portal.layout.dlm.Evaluator;
import org.apereo.portal.layout.dlm.EvaluatorFactory;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.provider.PersonImpl;
import org.dom4j.Element;
import org.junit.jupiter.api.Test;

public class ParenTest {

    @Test
    public void testIsApplicable() {

        IPerson p = new PersonImpl();

        // Paren.Type.OR...
        Paren orParen = new Paren(Paren.Type.OR);
        orParen.addEvaluator(new AllUsersEvaluatorFactory());
        assertTrue(orParen.isApplicable(p), "true should make true");
        orParen.addEvaluator(new NoUsersEvaluatorFactory());
        assertTrue(orParen.isApplicable(p), "true + false should make true");
        orParen = new Paren(Paren.Type.OR);
        orParen.addEvaluator(new NoUsersEvaluatorFactory());
        assertFalse(orParen.isApplicable(p), "false should make false");

        // Paren.Type.AND...
        Paren andParen = new Paren(Paren.Type.AND);
        andParen.addEvaluator(new AllUsersEvaluatorFactory());
        assertTrue(andParen.isApplicable(p), "true should make true");
        andParen.addEvaluator(new NoUsersEvaluatorFactory());
        assertFalse(andParen.isApplicable(p), "true + false should make false");

        // Paren.Type.NOT...
        Paren notParen = new Paren(Paren.Type.NOT);
        notParen.addEvaluator(new AllUsersEvaluatorFactory());
        assertFalse(notParen.isApplicable(p), "true should make false");
        notParen = new Paren(Paren.Type.NOT);
        notParen.addEvaluator(new NoUsersEvaluatorFactory());
        assertTrue(notParen.isApplicable(p), "false should make true");
    }

    /** Databases of uPortal 5 store the type as its position. */
    @Test
    public void testTypeIsStoredAsItsPosition() {
        final Paren.TypeColumnConverter converter = new Paren.TypeColumnConverter();
        assertEquals(Integer.valueOf(0), converter.convertToDatabaseColumn(Paren.Type.OR));
        assertEquals(Integer.valueOf(1), converter.convertToDatabaseColumn(Paren.Type.AND));
        assertEquals(Integer.valueOf(2), converter.convertToDatabaseColumn(Paren.Type.NOT));
        assertNull(converter.convertToDatabaseColumn(null));
        assertEquals(Paren.Type.NOT, converter.convertToEntityAttribute(2));
        assertNull(converter.convertToEntityAttribute(null));
    }

    private static class NoUsersEvaluatorFactory extends Evaluator {

        @Override
        public Class<? extends EvaluatorFactory> getFactoryClass() {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean isApplicable(IPerson person) {
            return false;
        }

        @Override
        public void toElement(Element parent) {
            throw new UnsupportedOperationException();
        }

        @Override
        public String getSummary() {
            return "(NO ONE)";
        }
    }
}
