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
package org.apereo.portal.rest.utils;

import java.util.Collections;
import java.util.Map;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * Answers of the REST API that are a JSON object around a value, such as {@code {"people": [...]}}.
 * They are JSON whatever the request's {@code Accept} header asks for, and no cache may keep them.
 */
@NullMarked
public final class JsonAnswer {

    private static final MediaType JSON_UTF8 = MediaType.valueOf("application/json;charset=UTF-8");

    private JsonAnswer() {}

    /** An object with one key. A null value is written as null. */
    public static ResponseEntity<Map<String, ?>> of(String key, @Nullable Object value) {
        return of(HttpStatus.OK, Collections.singletonMap(key, value));
    }

    public static ResponseEntity<Map<String, ?>> of(HttpStatus status, Map<String, ?> object) {
        return ResponseEntity.status(status)
                .contentType(JSON_UTF8)
                .cacheControl(CacheControl.noStore())
                .header(
                        HttpHeaders.CONTENT_LANGUAGE,
                        LocaleContextHolder.getLocale().toLanguageTag())
                .body(object);
    }
}
