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

<!-- Portlet -->
<section class="card portlet imp-exp view-delete">

    <!-- Portlet Titlebar -->
    <header class="card-header titlebar portlet-titlebar">
        <h2 class="title">
            <spring:message code="delete.portlet.entities"/>
        </h2>
        <nav class="toolbar">
            <ul class="btn-group">
                <li class="btn">
                    <a class="button btn btn-solid theme-primary" href="<portlet:renderURL/>">
                        <spring:message code="import"/>
                        <i class="fa fa-upload" aria-hidden="true"></i>
                    </a>
                </li>
                <li class="btn">
                    <a class="button btn btn-solid theme-primary" href="<portlet:renderURL><portlet:param name="action" value="export"/></portlet:renderURL>">
                        <spring:message code="export"/>
                        <i class="fa fa-download" aria-hidden="true"></i>
                    </a>
                </li>
            </ul>
        </nav>
    </header>

    <!-- Portlet Content -->
    <div class="card-body content portlet-content">

        <!-- Messages -->
        <div class="portlet-msg-error portlet-msg error alert theme-danger d-block mb-5" role="alert">
            <div class="titlebar">
                <h3 class="title">
                    <i class="fa fa-exclamation-triangle" aria-hidden="true"></i>
                    <spring:message code="warning"/>
                    <i class="fa fa-exclamation-triangle" aria-hidden="true"></i>
                </h3>
            </div>
            <div class="content">
                <p>
                    <spring:message code="delete.portlet.warning.explanations"/>
                </p>
            </div>
        </div>

        <!-- Note -->
        <div class="note" role="note">
            <p>
                <spring:message code="delete.portlet.note.select.entity"/>
            </p>
        </div>

        <div class="portlet-form">
            <form id="${n}form" class="d-flex align-items-center gap-2" method="POST">
                <label class="portlet-form-label" for="entityType">
                    <spring:message code="type"/>:
                </label>
                <select id="entityType" class="form-control" name="entityType">
                    <option value="">
                        [<spring:message code="select.type"/>]
                    </option>
                    <c:forEach items="${supportedTypes}" var="type">
                        <option value="${fn:escapeXml(type.typeId)}">
                            <spring:message code="${type.titleCode}"/>
                        </option>
                    </c:forEach>
                </select>
                <label class="portlet-form-label" for="${n}sysid">
                    <spring:message code="id"/>:
                </label>
                &nbsp;
                <input type="text" id="${n}sysid" class="form-control" name="sysid"/>
                <button class="button btn primary" type="submit">
                    <spring:message code="delete"/>
                    <i class="fa fa-trash-o" aria-hidden="true"></i>
                </button>
            </form>
        </div>

        <p id="${n}result" class="mt-4" role="status"></p>

    </div> <!-- end: portlet-content -->
</section> <!-- end:portlet -->

<script type="text/javascript">
    up.jQuery(document).ready(function () {
        var $ = up.jQuery;
        var confirmation = "<spring:message code="delete.portlet.confirm.entity" javaScriptEscape="true" htmlEscape="false"/>";
        var answers = {
            204: "<spring:message code="delete.portlet.answer.deleted" javaScriptEscape="true" htmlEscape="false"/>",
            400: "<spring:message code="delete.portlet.answer.refused" javaScriptEscape="true" htmlEscape="false"/>",
            401: "<spring:message code="delete.portlet.answer.permission" javaScriptEscape="true" htmlEscape="false"/>",
            403: "<spring:message code="delete.portlet.answer.forbidden" javaScriptEscape="true" htmlEscape="false"/>",
            404: "<spring:message code="delete.portlet.answer.unknown" javaScriptEscape="true" htmlEscape="false"/>"
        };
        var failure = "<spring:message code="delete.portlet.answer.failed" javaScriptEscape="true" htmlEscape="false"/>";

        $("#${n}form").on('submit', function () {
           var form, entityType, sysId, entity;

           form = this;
           entityType = form.entityType.value;
           sysId = form.sysid.value.trim();
           entity = entityType + " " + sysId;
           if (!entityType || !sysId || !window.confirm(confirmation + "\n\n" + entity)) {
               return false;
           }
           $("#${n}result").text("");
           $.ajax({
               url: "<c:url value="/api/entity/"/>" + entityType + "/" + encodeURIComponent(sysId),
               type: "DELETE",
               headers: up.csrfHeaders()
           }).always(function (data, outcome, detail) {
               // jQuery passes the request first after a failure, and last after a success
               var xhr = outcome === "error" ? data : detail;
               // The API gives a reason as plain text. A filter or an error page answers with HTML
               var isText = /^text\/plain/.test(xhr.getResponseHeader("Content-Type"));
               var reason = isText ? xhr.responseText : "";
               $("#${n}result").text(entity + ": " +
                   (reason ? answers[400] + " " + reason : answers[xhr.status] || failure));
           });

           return false;
        });
    });
</script>
