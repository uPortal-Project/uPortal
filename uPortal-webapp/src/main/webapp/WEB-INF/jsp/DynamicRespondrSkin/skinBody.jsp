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

<!-- Generate a CONFIG URL where appropriate -->
<c:if test="${canAccessSkinConfig}">
<script type="text/javascript">
up.jQuery(function() {
    up.dynamicSkinManagement = {
        'configUrl': '<portlet:renderURL portletMode="CONFIG" windowState="maximized" />',
        'lightboxConfigUrl': '<portlet:renderURL portletMode="CONFIG" windowState="EXCLUSIVE" />'
    };
    // The Portal Administration page has a hidden link for these settings in its shadow root
    var adminPage = document.querySelector('.up-admin-page');
    var skinSettings = adminPage && adminPage.shadowRoot && adminPage.shadowRoot.querySelector('.skin-settings');
    if (skinSettings) {
        var link = skinSettings.querySelector('a');
        // Not configUrl. In the maximized state the settings take the place of the skin's CSS.
        link.href = link.dataset.lightboxUrl = up.dynamicSkinManagement.lightboxConfigUrl;
        skinSettings.hidden = false;
        // The sentence that there is nothing to open
        var noTools = adminPage.shadowRoot.querySelector('.no-tools');
        if (noTools) {
            noTools.hidden = true;
        }
    }
});
</script>
</c:if>
