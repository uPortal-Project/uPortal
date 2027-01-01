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
package org.apereo.portal.rest;

import org.apereo.portal.InvalidInputException;
import org.apereo.portal.security.RuntimeAuthorizationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.multipart.MultipartException;

/** Answers 4xx where an exception of the REST API says that the request is the cause. */
@ControllerAdvice
public class RestExceptionAdvice {

    @ExceptionHandler(RuntimeAuthorizationException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public void forbid() {
        // The status is the answer
    }

    @ExceptionHandler({InvalidInputException.class, MultipartException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public void refuse() {
        // The status is the answer
    }
}
