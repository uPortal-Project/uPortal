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
package org.apereo.portal.properties;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Properties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Test case for PropertiesManager. Exercises property accessor methods against a test properties
 * file.
 */
public class PropertiesManagerTest {

    /**
     * The test properties file is in the properties package of the source tree containing the
     * PropertiesManager itself.
     */
    private static final String TEST_FILE = "./test.properties";

    /** Save a copy of the value of the system property so that we can reset it when we clean up. */
    private String systemPropertyValue;

    @BeforeEach
    public void setUp() throws Exception {
        Properties testProperties = new Properties();
        testProperties.load(PropertiesManagerTest.class.getResourceAsStream(TEST_FILE));
        PropertiesManager.setProperties(testProperties);
    }

    @AfterEach
    public void tearDown() throws Exception {
        if (this.systemPropertyValue != null)
            System.setProperty(
                    PropertiesManager.PORTAL_PROPERTIES_FILE_SYSTEM_VARIABLE,
                    this.systemPropertyValue);
    }

    /**
     * Test the getProperty method. Tests ability to retrieve a property from sample properties
     * file. Tests for proper exception throw when property not found.
     */
    @Test
    public void testGetPropertyString() {
        assertEquals("splat", PropertiesManager.getProperty("simpleProperty"));
        try {
            PropertiesManager.getProperty("missingProperty");
        } catch (MissingPropertyException mpe) {
            // correct
            return;
        }
        fail("Should have thrown an MissingPropertyException because property was missing.");
    }

    /**
     * This test demonstrates that getPropertyUntrimmed does *not* retain leading whitespace on
     * property values.
     */
    @Test
    public void testGetPropertyUntrimmedLeadingWhitespace() {
        assertEquals(
                "twoSpacesBefore", PropertiesManager.getPropertyUntrimmed("leadingWhitespace"));
    }

    /** Test proper retention of trailing whitespace. */
    @Test
    public void testGetPropertyUntrimmedTrailingWhitespace() {
        assertEquals(
                "oneSpaceAfter ", PropertiesManager.getPropertyUntrimmed("trailingWhitespace"));
    }

    /** Test exception throw when property missing. */
    @Test
    public void testGetPropertyUntrimmedMissingProperty() {
        try {
            PropertiesManager.getPropertyUntrimmed("missingProperty");
        } catch (MissingPropertyException mpe) {
            // correct
            return;
        }
        fail("Should have thrown an MissingPropertyException because a property was missing.");
    }

    /**
     * Test getPropertyAsBoolean(). Demonstrates behavior of defaulting to false when property value
     * doesn't "look like" true.
     */
    @Test
    public void testGetPropertyAsBoolean() {
        assertTrue(PropertiesManager.getPropertyAsBoolean("testBooleanTrue"));
        assertFalse(PropertiesManager.getPropertyAsBoolean("testBooleanFalse"));

        // weird (e.g., "wombat") property values evaluate as false
        assertFalse(PropertiesManager.getPropertyAsBoolean("testBadBoolean"));
    }

    /** Test getting a missing property as a boolean: throws proper exception. */
    @Test
    public void testGetPropertyAsBooleanMissingProperty() {
        try {
            PropertiesManager.getPropertyAsBoolean("missingProperty");
        } catch (MissingPropertyException mpe) {
            // correct
            return;
        }
        fail("Should have thrown MissingPropertyException because property was missing.");
    }

    /** Test getPropertyAsByte(). */
    @Test
    public void testGetPropertyAsByte() {
        byte result = PropertiesManager.getPropertyAsByte("testByte");
        assertEquals(3, result);
    }

    /** Test that getPropertyAsByte() throws proper runtime exception when property is missing. */
    @Test
    public void testGetPropertyAsByteMissingProperty() {
        try {
            PropertiesManager.getPropertyAsByte("missingProperty");
        } catch (MissingPropertyException mpe) {
            // correct
            return;
        }
        fail("Should have thrown MissingPropertyException because property was missing.");
    }

    /**
     * Test that getPropertyAsByte() throws proper runtime exception when the property value cannot
     * be parsed as a byte.
     */
    @Test
    public void testGetPropertyAsByteBadValue() {
        try {
            PropertiesManager.getPropertyAsByte("wombatProperty");
        } catch (BadPropertyException pbe) {
            // correct
            return;
        }
        fail(
                "Should have thrown BadPropertyException because the property value 'wombat' cannot be parsed as a byte.");
    }

    /** Test getPropertyAsShort() */
    @Test
    public void testGetPropertyAsShort() {
        short returned = PropertiesManager.getPropertyAsShort("testShort");
        assertEquals(5, returned);
    }

    /** Test proper exception throw from getPropertyAsShort() when property is missing. */
    @Test
    public void testGetPropertyAsShortMissingProperty() {
        try {
            PropertiesManager.getPropertyAsShort("missingProperty");
        } catch (MissingPropertyException mpe) {
            // correct
            return;
        }
        fail("Should have thrown MissingPropertyException because property was missing.");
    }

    /**
     * Test that getPropertyAsShort() throws proper runtime exception when the property value cannot
     * be parsed as a short.
     */
    @Test
    public void testGetPropertyAsShortBadValue() {
        try {
            PropertiesManager.getPropertyAsShort("wombatProperty");
        } catch (BadPropertyException pbe) {
            // correct
            return;
        }
        fail(
                "Should have thrown BadPropertyException because the property value 'wombat' cannot be parsed as a short.");
    }

    /** Test getPropertyAsInt() */
    @Test
    public void testGetPropertyAsInt() {
        int returned = PropertiesManager.getPropertyAsInt("testInt");
        assertEquals(10, returned);
    }

    /**
     * Test getPropertyAsInt() handling of missing property. Verifies that throws
     * UndeclaredPortalException.
     */
    @Test
    public void testGetPropertyAsIntMissingProperty() {
        try {
            PropertiesManager.getPropertyAsInt("missingProperty");
        } catch (MissingPropertyException mpe) {
            // correct
            return;
        }
        fail("Should have thrown MissingPropertyException because property was missing.");
    }

    /**
     * Test that getPropertyAsInt() throws proper runtime exception when the property value cannot
     * be parsed as an int.
     */
    @Test
    public void testGetPropertyAsIntBadValue() {
        try {
            PropertiesManager.getPropertyAsInt("wombatProperty");
        } catch (BadPropertyException pbe) {
            // correct
            return;
        }
        fail(
                "Should have thrown BadPropertyException because the property value 'wombat' cannot be parsed as an int.");
    }

    /** Test getPropertyAsLong() */
    @Test
    public void testGetPropertyAsLong() {
        long result = PropertiesManager.getPropertyAsLong("testLong");
        assertEquals(45, result);
    }

    /**
     * Test proper error handing for getPropertyAsLong() for missing property. In particular, test
     * that throws UndeclaredPortalException when property missing.
     */
    @Test
    public void testGetPropertyAsLongMissingProperty() {
        try {
            PropertiesManager.getPropertyAsLong("missingProperty");
        } catch (MissingPropertyException mpe) {
            // correct
            return;
        }
        fail("Should have thrown MissingPropertyException because property was missing.");
    }

    /**
     * Test that getPropertyAsLong() throws proper runtime exception when the property value cannot
     * be parsed as a byte.
     */
    @Test
    public void testGetPropertyAsLongBadValue() {
        try {
            PropertiesManager.getPropertyAsLong("wombatProperty");
        } catch (BadPropertyException pbe) {
            // correct
            return;
        }
        fail(
                "Should have thrown BadPropertyException because the property value 'wombat' cannot be parsed as a long.");
    }

    /** Test getPropertyAsFloat() */
    @Test
    public void testGetPropertyAsFloat() {
        float result = PropertiesManager.getPropertyAsFloat("testFloat");
        assertEquals(2.718f, result, 0.01);
    }

    /**
     * Test getPropertyAsFloat() for proper handling of missing property. In particular, tests that
     * UndeclaredPortalException thrown in this case.
     */
    @Test
    public void testGetPropertyAsFloatMissingProperty() {
        try {
            PropertiesManager.getPropertyAsFloat("missingProperty");
        } catch (MissingPropertyException mpe) {
            // correct
            return;
        }
        fail("Should have thrown MissingPropertyException because property was missing.");
    }

    /**
     * Test that getPropertyAsFloat() throws proper runtime exception when the property value cannot
     * be parsed as a float.
     */
    @Test
    public void testGetPropertyAsFloatBadValue() {
        try {
            PropertiesManager.getPropertyAsFloat("wombatProperty");
        } catch (BadPropertyException pbe) {
            // correct
            return;
        }
        fail(
                "Should have thrown BadPropertyException because the property value 'wombat' cannot be parsed as a float.");
    }

    /** Test getPropertyAsDouble() */
    @Test
    public void testGetPropertyAsDouble() {
        double result = PropertiesManager.getPropertyAsDouble("testDouble");
        assertEquals(3.1415, result, 0.01);
    }

    /**
     * Test getPropertyAsDouble() for proper handling of missing property. In particular, tests that
     * throws UndeclaredPortalException when property missing.
     */
    @Test
    public void testGetPropertyAsDoubleMissingProperty() {
        try {
            PropertiesManager.getPropertyAsDouble("missingProperty");
        } catch (MissingPropertyException upe) {
            // correct
            return;
        }
        fail("Should have thrown MissingPropertyException because property was missing.");
    }

    /**
     * Test that getPropertyAsDouble() throws proper runtime exception when the property value
     * cannot be parsed as a byte.
     */
    @Test
    public void testGetPropertyAsDoubleBadValue() {
        try {
            PropertiesManager.getPropertyAsDouble("wombatProperty");
        } catch (BadPropertyException pbe) {
            // correct
            return;
        }
        fail(
                "Should have thrown BadPropertyException because the property value 'wombat' cannot be parsed as a double.");
    }

    /** Test getPropertyAsString with default value where property is present. */
    @Test
    public void testGetPropertyWithDefault() {
        String result = PropertiesManager.getProperty("simpleProperty", "defaultValue");
        assertEquals("splat", result);
    }

    /** Test getPropertyAsString with default value where property is missing. */
    @Test
    public void testGetPropertyWithDefaultPropertyMissing() {
        String result = PropertiesManager.getProperty("missingProperty", "defaultValue");
        assertEquals("defaultValue", result);
        // test that we don't trim default values:
        result =
                PropertiesManager.getProperty(
                        "anotherMissingProperty", "defaultWithThreeTrailingSpaces   ");
        assertEquals("defaultWithThreeTrailingSpaces   ", result);
    }

    /** Test getPropertyAsBoolean with default value where property is present. */
    @Test
    public void testGetPropertyAsBooleanWithDefault() {
        assertTrue(PropertiesManager.getPropertyAsBoolean("testBooleanTrue", false));
        assertFalse(PropertiesManager.getPropertyAsBoolean("testBooleanFalse", true));

        // demonstrates behavior when property is present but weird value - returns false.
        assertFalse(PropertiesManager.getPropertyAsBoolean("testBadBoolean", true));
    }

    /** Test getPropertyAsBoolean with default value where property is absent. */
    @Test
    public void testGetPropertyAsBooleanWithDefaultPropertyMissing() {
        assertTrue(PropertiesManager.getPropertyAsBoolean("missingProperty", true));
        assertFalse(PropertiesManager.getPropertyAsBoolean("missingProperty", false));
    }

    /** Test getPropertyAsByte(String, byte) - default specified, property is present. */
    @Test
    public void testGetPropertyAsByteWithDefault() {
        byte returned = PropertiesManager.getPropertyAsByte("testByte", (byte) 12);
        assertEquals(3, returned);
    }

    /** Test getPropertyAsByte with default value where property is missing. */
    @Test
    public void testGetPropertyAsByteWithDefaultPropertyMissing() {
        byte result = PropertiesManager.getPropertyAsByte("missingPropety", (byte) 12);
        assertEquals((byte) 12, result);
    }

    /** Test getPropertyAsByte() with default value where property cannot be parsed as a byte. */
    @Test
    public void testGetPropertyAsByteWithDefaultPropertyBad() {
        byte result = PropertiesManager.getPropertyAsByte("wombatProperty", (byte) 12);
        assertEquals((byte) 12, result);
    }

    /** Test getPropertyAsShort(String, short) - default specified, property present. */
    @Test
    public void testGetPropertyAsShortWithDefault() {
        short result = PropertiesManager.getPropertyAsShort("testShort", (short) 12);
        assertEquals(5, result);
    }

    /** Test getPropertyAsShort(String, short) - default specified, property absent. */
    @Test
    public void testGetPropertyAsShortWithDefaultPropertyMissing() {
        short result = PropertiesManager.getPropertyAsShort("missingProperty", (short) 12);
        assertEquals(12, result);
    }

    /** Test getPropertyAsShort(String, short) - default specified, property bad. */
    @Test
    public void testGetPropertyAsShortWithDefaultPropertyBad() {
        short result = PropertiesManager.getPropertyAsShort("wombatProperty", (short) 12);
        assertEquals(12, result);
    }

    /** Test getPropertyAsInt(String, int) - default specified, property present. */
    @Test
    public void testGetPropertyAsIntWithDefault() {
        int result = PropertiesManager.getPropertyAsInt("testInt", 12);
        assertEquals(10, result);
    }

    /** Test getPropertyAsInt(String, int) - default specified, property absent. */
    @Test
    public void testGetPropertyAsIntWithDefaultPropertyMissing() {
        int result = PropertiesManager.getPropertyAsInt("missingProperty", 12);
        assertEquals(12, result);
    }

    /** Test getPropertyAsInt(String, int) - default specified, property bad. */
    @Test
    public void testGetPropertyAsIntWithDefaultPropertyBad() {
        int result = PropertiesManager.getPropertyAsInt("wombatProperty", 12);
        assertEquals(12, result);
    }

    /** Test getPropertyAsLong(String, long) - default specified, property present. */
    @Test
    public void testGetPropertyAsLongWithDefault() {
        long result = PropertiesManager.getPropertyAsLong("testLong", 42);
        assertEquals(45, result);
    }

    /** Test getPropertyAsLong(String, long) - default specified, property absent. */
    @Test
    public void testGetPropertyAsLongWithDefaultPropertyMissing() {
        long result = PropertiesManager.getPropertyAsLong("missingProperty", 42);
        assertEquals(42, result);
    }

    /** Test getPropertyAsLong(String, long) - default specified, property bad. */
    @Test
    public void testGetPropertyAsLongWithDefaultPropertyBad() {
        long result = PropertiesManager.getPropertyAsLong("wombatProperty", 42);
        assertEquals(42, result);
    }

    /** Test getPropertyAsFloat(String, float) - default specified, property present. */
    @Test
    public void testGetPropertyAsFloatWithDefault() {
        float result = PropertiesManager.getPropertyAsFloat("testFloat", (float) 4.2);
        assertEquals(result, 2.718, 0.01);
    }

    /** Test getPropertyAsFloat(String, float) - default specified, property absent. */
    @Test
    public void testGetPropertyAsFloatWithDefaultPropertyMissing() {
        float result = PropertiesManager.getPropertyAsFloat("missingProperty", (float) 4.2);
        assertEquals(result, 4.2, 0.01);
    }

    /** Test getPropertyAsFloat(String, float) - default specified, property absent. */
    @Test
    public void testGetPropertyAsFloatWithDefaultPropertyBad() {
        float result = PropertiesManager.getPropertyAsFloat("wombatProperty", (float) 4.2);
        assertEquals(result, 4.2, 0.01);
    }

    /** Test getPropertyAsDouble(String, double) - default specified, property present. */
    @Test
    public void testGetPropertyAsDoubleWithDefault() {
        double result = PropertiesManager.getPropertyAsDouble("testDouble", 2.22);
        assertEquals(3.1415, result, 0.01);
    }

    /** Test getPropertyAsDouble(String, double) - default specified, property absent. */
    @Test
    public void testGetPropertyAsDoubleWithDefaultPropertyMissing() {
        double result = PropertiesManager.getPropertyAsDouble("missingProperty", 2.22);
        assertEquals(2.22, result, 0.01);
    }

    /** Test getPropertyAsDouble(String, double) - default specified, property bad. */
    @Test
    public void testGetPropertyAsDoubleWithDefaultPropertyBad() {
        double result = PropertiesManager.getPropertyAsDouble("wombatProperty", 2.22);
        assertEquals(2.22, result, 0.01);
    }

    /** Test that the getMissingProperties() method reports missing properties. */
    @Test
    public void testGetMissingProperties() {
        int prevMissingCount = PropertiesManager.getMissingProperties().size();
        assertEquals(
                "defaultValue",
                PropertiesManager.getProperty("emphaticallyMissing", "defaultValue"));
        assertTrue(PropertiesManager.getMissingProperties().contains("emphaticallyMissing"));
        assertEquals(prevMissingCount + 1, PropertiesManager.getMissingProperties().size());
    }
}
