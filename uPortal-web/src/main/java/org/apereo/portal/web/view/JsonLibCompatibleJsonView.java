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

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.BeanPropertyWriter;
import com.fasterxml.jackson.databind.ser.BeanSerializerModifier;
import java.io.IOException;
import java.util.Collection;
import java.util.List;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.web.servlet.view.json.MappingJackson2JsonView;

/**
 * The JSON view that replaced json-lib's {@code JsonView} in 6.0 (P5-c). It writes what json-lib
 * wrote: a null property of a bean becomes {@code ""} for text, {@code 0} for a number, {@code
 * false} for a Boolean and {@code []} for a collection or an array. Other null properties, and null
 * map values and list elements, stay null. The layout API's portlet registry depends on this.
 */
public class JsonLibCompatibleJsonView extends MappingJackson2JsonView {

    public JsonLibCompatibleJsonView() {
        super(createObjectMapper());
    }

    static ObjectMapper createObjectMapper() {
        final SimpleModule module = new SimpleModule("JsonLibNullDefaults");
        module.setSerializerModifier(new NullDefaultsModifier());
        return Jackson2ObjectMapperBuilder.json().modulesToInstall(module).build();
    }

    private static final class NullDefaultsModifier extends BeanSerializerModifier {
        @Override
        public List<BeanPropertyWriter> changeProperties(
                SerializationConfig config,
                BeanDescription beanDesc,
                List<BeanPropertyWriter> beanProperties) {
            for (final BeanPropertyWriter property : beanProperties) {
                final JsonSerializer<Object> nullValue =
                        nullValueFor(property.getType().getRawClass());
                if (nullValue != null) {
                    property.assignNullSerializer(nullValue);
                }
            }
            return beanProperties;
        }
    }

    private static JsonSerializer<Object> nullValueFor(Class<?> type) {
        if (CharSequence.class.isAssignableFrom(type) || type == Character.class) {
            return new NullAs() {
                @Override
                void write(JsonGenerator gen) throws IOException {
                    gen.writeString("");
                }
            };
        }
        if (Number.class.isAssignableFrom(type)) {
            return new NullAs() {
                @Override
                void write(JsonGenerator gen) throws IOException {
                    gen.writeNumber(0);
                }
            };
        }
        if (type == Boolean.class) {
            return new NullAs() {
                @Override
                void write(JsonGenerator gen) throws IOException {
                    gen.writeBoolean(false);
                }
            };
        }
        if (Collection.class.isAssignableFrom(type) || type.isArray()) {
            return new NullAs() {
                @Override
                void write(JsonGenerator gen) throws IOException {
                    gen.writeStartArray();
                    gen.writeEndArray();
                }
            };
        }
        return null;
    }

    private abstract static class NullAs extends JsonSerializer<Object> {
        abstract void write(JsonGenerator gen) throws IOException;

        @Override
        public void serialize(Object value, JsonGenerator gen, SerializerProvider serializers)
                throws IOException {
            write(gen);
        }
    }
}
