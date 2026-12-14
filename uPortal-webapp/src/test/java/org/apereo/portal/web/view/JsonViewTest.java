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
package org.apereo.portal.web.view;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apereo.portal.portlets.popular.PortletUsage;
import org.junit.BeforeClass;
import org.junit.Test;
import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.JSONCompareMode;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.View;

/**
 * P5-c: the {@code jsonView} bean in mvcViews.xml is a Jackson view. It must write what the
 * json-lib view wrote before 6.0 for the models the layout API and the portlets give it. The
 * expected bodies are json-lib 2.2.3's output for the same models, recorded before the change.
 */
public class JsonViewTest {

    private static View jsonView;

    @BeforeClass
    public static void loadView() {
        final DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        new XmlBeanDefinitionReader(beans)
                .loadBeanDefinitions(
                        new ClassPathResource("properties/contexts/views/mvcViews.xml"));
        jsonView = beans.getBean("jsonView", View.class);
    }

    private static MockHttpServletResponse render(Map<String, ?> model) throws Exception {
        final MockHttpServletResponse response = new MockHttpServletResponse();
        // The portal's CharacterEncodingFilter forces UTF-8 on every response
        response.setCharacterEncoding("UTF-8");
        jsonView.render(new HashMap<>(model), new MockHttpServletRequest(), response);
        return response;
    }

    private static void assertWrites(String jsonLibBody, Map<String, ?> model) throws Exception {
        final MockHttpServletResponse response = render(model);
        assertEquals("application/json;charset=UTF-8", response.getContentType());
        // Spring Security's headers set Cache-Control. The view must not add a second one.
        assertTrue(
                response.getHeaders("Cache-Control").toString(),
                response.getHeaders("Cache-Control").isEmpty());
        JSONAssert.assertEquals(jsonLibBody, response.getContentAsString(), JSONCompareMode.STRICT);
    }

    @Test
    public void layoutApiMessages() throws Exception {
        assertWrites(
                "{\"response\":\"Can't find favorite\"}",
                Collections.singletonMap("response", "Can't find favorite"));
        assertWrites("{\"tabId\":\"u12l1s3\"}", Collections.singletonMap("tabId", "u12l1s3"));
        assertWrites("{}", Collections.emptyMap());
        assertWrites("{\"n\":null}", Collections.singletonMap("n", null));
    }

    @Test
    public void layoutApiFolderAndColumns() throws Exception {
        final Map<String, Object> folder = new HashMap<>();
        folder.put("response", "Added a new folder");
        folder.put("folderId", "u12l1n5");
        folder.put("immutable", false);
        assertWrites(
                "{\"immutable\":false,\"response\":\"Added a new folder\",\"folderId\":\"u12l1n5\"}",
                folder);
        assertWrites(
                "{\"newColumnIds\":[\"u1l1n7\",\"u1l1n8\"]}",
                Collections.singletonMap("newColumnIds", Arrays.asList("u1l1n7", "u1l1n8")));
    }

    /** json-lib would have parsed text that looks like JSON. Neither view does for these. */
    @Test
    public void textIsWrittenAsText() throws Exception {
        assertWrites(
                "{\"error\":\"[bracketed]\"}", Collections.singletonMap("error", "[bracketed]"));
        assertWrites("{\"error\":\"null\"}", Collections.singletonMap("error", "null"));
        assertWrites(
                "{\"success\":\"{\\\"a\\\":1}\"}",
                Collections.singletonMap("success", "{\"a\":1}"));
        // json-lib wrote "<\/script>", which is the same JSON string
        assertWrites(
                "{\"error\":\"<\\/script> \\\"q\\\" – \\\\ /\"}",
                Collections.singletonMap("error", "</script> \"q\" – \\ /"));
    }

    @Test
    public void popularPortletCounts() throws Exception {
        assertWrites(
                "{\"counts\":[{\"count\":0,\"portletDescription\":\"[no description available]\","
                        + "\"portletFName\":\"fname\",\"id\":42,\"portletTitle\":\"Title é\"},"
                        + "{\"count\":0,\"portletDescription\":\"desc\",\"portletFName\":\"f2\","
                        + "\"id\":7,\"portletTitle\":\"T2\"}]}",
                Collections.singletonMap(
                        "counts",
                        Arrays.asList(
                                new PortletUsage(42L, "fname", "Title é", null),
                                new PortletUsage(7L, "f2", "T2", "desc"))));
    }

    public enum Color {
        RED
    }

    public static class Inner {
        public String getX() {
            return null;
        }
    }

    /** Null properties of every kind json-lib treats differently, as the portlet registry has. */
    public static class Bean {
        public String getS() {
            return null;
        }

        public Double getD() {
            return null;
        }

        public Integer getI() {
            return null;
        }

        public Long getL() {
            return null;
        }

        public BigDecimal getBd() {
            return null;
        }

        public Boolean getB() {
            return null;
        }

        public Character getC() {
            return null;
        }

        public List<String> getList() {
            return null;
        }

        public Set<String> getSet() {
            return null;
        }

        public String[] getArr() {
            return null;
        }

        public Map<String, String> getMap() {
            return null;
        }

        public Inner getInner() {
            return null;
        }

        public Object getObj() {
            return null;
        }

        public Color getColor() {
            return null;
        }

        public Date getDate() {
            return null;
        }

        public double getPd() {
            return 1.5;
        }

        public List<Inner> getInners() {
            return Arrays.asList(new Inner(), null);
        }

        public Map<String, Object> getMapWithNull() {
            final Map<String, Object> map = new LinkedHashMap<>();
            map.put("k", null);
            map.put("b", new Inner());
            return map;
        }

        public Color getRed() {
            return Color.RED;
        }

        public String getEmpty() {
            return "";
        }
    }

    /**
     * json-lib wrote a null bean property as "" (text), 0 (number), false (Boolean) or []
     * (collection or array), and kept null for other types, map values and list elements.
     */
    @Test
    public void nullBeanPropertiesAsJsonLibWroteThem() throws Exception {
        final String bean =
                "{\"arr\":[],\"date\":null,\"b\":false,\"bd\":0,\"c\":\"\","
                        + "\"mapWithNull\":{\"k\":null,\"b\":{\"x\":\"\"}},\"set\":[],"
                        + "\"color\":null,\"d\":0,\"i\":0,\"l\":0,\"list\":[],\"inner\":null,"
                        + "\"empty\":\"\",\"red\":\"RED\",\"inners\":[{\"x\":\"\"},null],"
                        + "\"s\":\"\",\"pd\":1.5,\"obj\":null,\"map\":null}";
        final Map<String, Object> model = new LinkedHashMap<>();
        model.put("bean", new Bean());
        model.put("list", Collections.singletonList(new Bean()));
        assertWrites("{\"bean\":" + bean + ",\"list\":[" + bean + "]}", model);
    }
}
