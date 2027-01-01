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
package org.apereo.portal.portlets.dynamicskin;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.net.MalformedURLException;
import java.text.MessageFormat;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.portlet.PortletContext;
import javax.portlet.PortletPreferences;
import javax.portlet.PortletRequest;
import javax.portlet.RenderRequest;
import javax.portlet.RenderResponse;
import org.apereo.portal.i18n.LocaleDirection;
import org.apereo.portal.portlet.om.IPortletEntity;
import org.apereo.portal.portlet.om.IPortletWindow;
import org.apereo.portal.portlet.om.IPortletWindowId;
import org.apereo.portal.portlet.registry.IPortletWindowRegistry;
import org.apereo.portal.security.AuthorizationPrincipalHelper;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.spring.web.portlet.ModelAndView;
import org.apereo.portal.spring.web.portlet.bind.annotation.RenderMapping;
import org.apereo.portal.spring.web.portlet.context.PortletContextAware;
import org.apereo.portal.url.IPortalRequestUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * The DynamicRespondrSkin portlet includes a CONFIG mode interface that allows an admin to set
 * various skin properties, together with a VIEW mode controller that renders a link to the skin and
 * the colors that the admin has set.
 *
 * @since 4.1.0
 */
@Controller
@RequestMapping("VIEW")
public class DynamicRespondrSkinViewController implements PortletContextAware {
    private static final MessageFormat DEFAULT_SKIN_CSS_PATH_FORMAT =
            new MessageFormat(
                    DynamicRespondrSkinConstants.DEFAULT_RELATIVE_ROOT_FOLDER + "/{0}.css");

    /** The mirrored copy of a pre-built skin, for right-to-left locales (MOD-I234) */
    private static final MessageFormat RTL_SKIN_CSS_PATH_FORMAT =
            new MessageFormat(
                    DynamicRespondrSkinConstants.DEFAULT_RELATIVE_ROOT_FOLDER + "/{0}-rtl.css");

    private PortletContext portletContext;

    private static final Logger logger =
            LoggerFactory.getLogger(DynamicRespondrSkinViewController.class);

    /** Values that aren't colors. Each page reads them, and the log has each once. */
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    @Autowired private IPortalRequestUtils portalRequestUtils;

    @Autowired private IPersonManager personManager;

    @Autowired private IPortletWindowRegistry portletWindowRegistry;

    @Override
    public void setPortletContext(PortletContext portletContext) {
        this.portletContext = portletContext;
    }

    /**
     * Links the skin of the preferences, such as {@code /media/skins/respondr/defaultSkin.css}, and
     * writes the colors of the preferences as CSS variables if they are turned on.
     */
    @RenderMapping
    public ModelAndView displaySkinCssHeader(
            RenderRequest request, RenderResponse response, Model model) throws IOException {

        // NOTE:  RENDER_HEADERS phase may be called before or at the same time as the
        // RENDER_MARKUP. The spec is
        // silent on this issue and uPortal does not guarantee order or timing of render execution,
        // but does
        // guarantee order of render output processing (output of RENDER_HEADERS phase is included
        // before
        // RENDER_MARKUP phase).  uPortal inserts the HTML markup returned from RENDER_HEADERS
        // execution into the HEAD
        // section of the page.

        if (PortletRequest.RENDER_HEADERS.equals(
                request.getAttribute(PortletRequest.RENDER_PART))) {

            return skinHeader(request, model);
        } else {
            // We need to know if this user can CONFIG this skin
            boolean canAccessSkinConfig = false; // Default
            final HttpServletRequest httpr = portalRequestUtils.getCurrentPortalRequest();
            final IPerson user = personManager.getPerson(httpr);
            final IAuthorizationPrincipal principal =
                    AuthorizationPrincipalHelper.principalFromUser(user);
            final IPortletWindowId portletWindowId =
                    portletWindowRegistry.getPortletWindowId(httpr, request.getWindowID());
            final IPortletWindow portletWindow =
                    portletWindowRegistry.getPortletWindow(httpr, portletWindowId);
            final IPortletEntity portletEntity = portletWindow.getPortletEntity();
            if (principal.canConfigure(portletEntity.getPortletDefinitionId().toString())) {
                canAccessSkinConfig = true;
            }
            // RENDER_MARKUP
            return new ModelAndView(
                    "jsp/DynamicRespondrSkin/skinBody",
                    DynamicRespondrSkinConstants.CAN_ACCESS_SKIN_CONFIG_MODEL_NAME,
                    canAccessSkinConfig);
        }
    }

    /** The skin and its colors, for the head of the page */
    ModelAndView skinHeader(RenderRequest request, Model model) {
        PortletPreferences prefs = request.getPreferences();
        Boolean enabled =
                Boolean.valueOf(prefs.getValue(DynamicRespondrSkinConstants.PREF_DYNAMIC, "false"));
        String skinName =
                prefs.getValue(
                        DynamicRespondrSkinConstants.PREF_SKIN_NAME,
                        DynamicRespondrSkinConstants.DEFAULT_SKIN_NAME);
        String cssUrl =
                calculateDefaultSkinCssLocationInWebapp(
                        skinName, LocaleDirection.isRightToLeft(request.getLocale()));
        model.addAttribute(DynamicRespondrSkinConstants.SKIN_CSS_URL_MODEL_ATTRIBUTE_NAME, cssUrl);
        if (enabled) {
            model.addAttribute(
                    DynamicRespondrSkinConstants.SKIN_COLORS_MODEL_ATTRIBUTE_NAME,
                    colorVariables(prefs));
        }
        return new ModelAndView("jsp/DynamicRespondrSkin/skinHeader");
    }

    /** The CSS variables for the colors in the preferences */
    static String colorVariables(PortletPreferences prefs) {
        final Map<String, String> colors = new HashMap<>();
        for (int i = 1; i <= 6; i++) {
            final String color = prefs.getValue(DynamicRespondrSkinConstants.COLOR_PREFIX + i, "");
            if (SkinColors.isColor(color)) {
                colors.put("color" + i, color);
            } else if (REPORTED.add(i + color)) {
                logger.warn(
                        "The skin keeps its own color {}, because the preference {}{} is not a"
                                + " color such as #4065b0",
                        i,
                        DynamicRespondrSkinConstants.COLOR_PREFIX,
                        i);
            }
        }
        return SkinColors.css(colors);
    }

    /**
     * Calculates the relative URL of the default skin CSS file. For a right-to-left locale it is
     * the skin's mirrored copy ({skinName}-rtl.css) when the webapp has one, as it has for
     * defaultSkin; otherwise the skin itself.
     *
     * @param skinName skin filename
     * @param rightToLeft whether the user's locale is written right to left
     * @return Relative URL of the default skin CSS file for the user.
     */
    String calculateDefaultSkinCssLocationInWebapp(String skinName, boolean rightToLeft) {
        if (rightToLeft) {
            final String rtlPath = RTL_SKIN_CSS_PATH_FORMAT.format(new Object[] {skinName});
            if (isInWebapp(rtlPath)) {
                return rtlPath;
            }
            logger.debug("No right-to-left copy {} of the skin; using the skin itself", rtlPath);
        }
        return DEFAULT_SKIN_CSS_PATH_FORMAT.format(new Object[] {skinName});
    }

    private boolean isInWebapp(String path) {
        if (portletContext == null) {
            return false;
        }
        try {
            return portletContext.getResource(path) != null;
        } catch (MalformedURLException e) {
            return false;
        }
    }
}
