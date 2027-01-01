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

<link rel="stylesheet" type="text/css" href="<c:url value="${skinCssUrl}"/>"/>
<c:if test="${not empty skinColors}">
<%-- text-on-colors.css of the skin makes the text on them black or white. The selector is stronger
     than the one of the skin, whose link can come later on a page of a tenant. --%>
<style>:root:root{${skinColors}--up-text-on-colors:automatic}</style>
</c:if>
