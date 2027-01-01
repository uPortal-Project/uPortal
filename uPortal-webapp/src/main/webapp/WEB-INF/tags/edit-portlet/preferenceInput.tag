<%--

    Licensed to Apereo under one or more contributor license
    agreements. See the NOTICE file distributed with this work
    for additional information regarding copyright ownership.
    Apereo licenses this file to you under the Apache License,
    Version 2.0 (the "License"); you may not use this file
    except in compliance with the License.  You may obtain a
    copy of the License at the following location:

      http://www.apache.org/licenses/LICENSE-2.0

    Unless required by applicable law or agreed to in writing,
    software distributed under the License is distributed on an
    "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
    KIND, either express or implied.  See the License for the
    specific language governing permissions and limitations
    under the License.

--%>
<%@ include file="/WEB-INF/jsp/include.jsp" %>

<%@ tag dynamic-attributes="attributes" isELIgnored="false" %>
<%@ attribute name="input"   required="true" type="org.apereo.portal.portletpublishing.xml.PreferenceInputType" %>
<%@ attribute name="path"    required="true" %>
<%@ attribute name="name"    required="false" %>
<%@ attribute name="values"  required="false" type="java.util.Collection" %>
<%@ attribute name="id"    required="false" %>

<c:choose>

  <c:when test="${ up:instanceOf(input, 'org.apereo.portal.portletpublishing.xml.MultiTextPreferenceInput') }">
    <c:forEach items="${ values }" var="val">
      <div>
         <input name="${ fn:escapeXml(path )}" value="${ fn:escapeXml(val )}" class="form-control" />
         <a class="delete-parameter-value-link btn btn-xs btn-solid theme-info" href="javascript:void(0)">
             <spring:message code="remove" text="Remove"/>&nbsp;&nbsp;
             <i class="fa fa-minus-circle"></i>
         </a>
      </div>
    </c:forEach>
    <a class="add-parameter-value-link" href="javascript:void(0)" paramName="${fn:escapeXml(name)}">
        <spring:message code="add.value" text="Add Value"/>&nbsp;&nbsp;
        <i class="fa fa-plus-circle"></i>
    </a>
  </c:when>

  <c:when test="${ up:instanceOf(input, 'org.apereo.portal.portletpublishing.xml.SingleTextPreferenceInput') }">
  <!-- Single-value text input types -->
    <c:choose>
      <c:when test="${ input.display == 'TEXTAREA' }">
      <!-- Textarea -->
        <c:choose>
            <c:when test="${ values != null }">
                <textarea id="${ id }" class="form-control">${ fn:escapeXml(fn:length(values) > 0 ? values[0] : '' )}</textarea>
            </c:when>
            <c:otherwise>
                <form:textarea id="${ id }" path="${path}"/>
            </c:otherwise>
        </c:choose>
      </c:when>
      <c:otherwise>
      <!-- Text input -->
        <c:choose>
            <c:when test="${ values != null }">
                <input name="${fn:escapeXml(path)}" id="${ id }" value="${ fn:escapeXml(fn:length(values) > 0 ? values[0] : '' )}" class="form-control" />
            </c:when>
            <c:otherwise>
                <form:input id="${ id }" path="${ path }"/>
            </c:otherwise>
        </c:choose>
      </c:otherwise>
    </c:choose>
  </c:when>

  <c:when test="${ up:instanceOf(input, 'org.apereo.portal.portletpublishing.xml.SingleChoicePreferenceInput') }">
  <!-- Single-value choice input types -->
    <c:choose>
      <c:when test="${ input.display == 'RADIO' }">
      <!-- Radio buttons -->
        <form:radiobuttons path="${ path}" items="${ input.options }" itemLabel="label" itemValue="value" delimiter=" "/>
      </c:when>
      <c:otherwise>
      <!-- Select menu -->
        <form:select path="${ path }" multiple="false">
          <c:forEach items="${ input.options }" var="option">
            <spring:message var="label" code="${ option.label }" text="${ option.label }" />
            <form:option value="${ option.value }" label="${ label }" />
          </c:forEach>
        </form:select>
      </c:otherwise>
    </c:choose>
  </c:when>

  <c:when test="${ up:instanceOf(input, 'org.apereo.portal.portletpublishing.xml.MultiChoicePreferenceInput') }">
  <!-- Multi-value choice input types -->
    <c:choose>
      <c:when test="${ input.display == 'CHECKBOX' }">
      <!-- Checkboxes -->
        <form:checkboxes path="${path}" items="${ input.options }" itemLabel="label" itemValue="value" delimiter=" "/>
      </c:when>
      <c:otherwise>
      <!-- Multiple select menu -->
        <form:select path="${path}" multiple="true">
          <c:forEach items="${ input.options }" var="option">
            <spring:message var="label" code="${ option.label }" text="${ option.label }" />
            <form:option value="${ option.value }" label="${ label }" />
          </c:forEach>
        </form:select>
      </c:otherwise>
    </c:choose>
  </c:when>

</c:choose>
