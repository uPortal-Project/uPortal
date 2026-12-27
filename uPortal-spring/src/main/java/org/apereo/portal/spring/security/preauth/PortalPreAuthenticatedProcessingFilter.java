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
package org.apereo.portal.spring.security.preauth;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.apache.commons.lang3.StringUtils;
import org.apereo.portal.layout.profile.ProfileSelectionEvent;
import org.apereo.portal.portlets.swapper.IdentitySwapperPrincipal;
import org.apereo.portal.portlets.swapper.IdentitySwapperSecurityContext;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.ISecurityContextFactory;
import org.apereo.portal.security.IdentitySwapperManager;
import org.apereo.portal.security.PersonFactory;
import org.apereo.portal.security.mvc.LoginController;
import org.apereo.portal.security.oauth.IdTokenFactory;
import org.apereo.portal.security.oauth.SignIns;
import org.apereo.portal.services.Authentication;
import org.apereo.portal.services.PersonService;
import org.apereo.portal.spring.security.PortalPersonUserDetails;
import org.apereo.portal.url.ReplacedSessionIds;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.DeferredSecurityContext;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.AbstractPreAuthenticatedProcessingFilter;
import org.springframework.security.web.context.HttpRequestResponseHolder;
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.session.HttpSessionDestroyedEvent;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * PortalPreAuthenticatedProcessingFilter enables Spring Security pre-authentication in uPortal by
 * returning the current IPerson object as the user details.
 *
 * <p>At login, fires ProfileSelectionEvent representing any runtime request for a profile selection
 * (as in, profile request parameter or target profile indicated by the swapper manager).
 */
public class PortalPreAuthenticatedProcessingFilter
        extends AbstractPreAuthenticatedProcessingFilter {

    private static final String SWAPPER_LOG_NAME = "org.jasig.portal.portlets.swapper";

    /** Log for identity swapper activity. */
    private final Logger swapperLog = LoggerFactory.getLogger(SWAPPER_LOG_NAME);

    /**
     * "Regular" log. This variable covers a commons-logging log of the same name in the superclass.
     */
    private final Logger logger = LoggerFactory.getLogger(getClass());

    private String loginPath = "/Login";
    private String logoutPath = "/Logout";

    private HashMap<String, String> credentialTokens;
    private HashMap<String, String> principalTokens;
    private Authentication authenticationService = null;

    private IPersonManager personManager;
    private PersonService personService;
    private IdentitySwapperManager identitySwapperManager;
    private ApplicationEventPublisher eventPublisher;

    private boolean clearSecurityContextPriorToPortalAuthentication = true; // default

    // Empty set is the default for automated tests
    private Set<ISecurityContextFactory> securityContextFactories = Collections.emptySet();

    private IdTokenFactory idTokenFactory;

    private ReplacedSessionIds replacedSessionIds;

    private SignIns signIns;

    /** The superclass has the same field, private and without a getter. */
    private SecurityContextRepository securityContextRepository =
            new NullSecurityContextRepository();

    @Autowired
    public void setIdentitySwapperManager(IdentitySwapperManager identitySwapperManager) {
        this.identitySwapperManager = identitySwapperManager;
    }

    @Autowired
    public void setPersonManager(IPersonManager personManager) {
        this.personManager = personManager;
    }

    @Autowired
    public void setPersonService(PersonService personService) {
        this.personService = personService;
    }

    @Autowired
    public void setAuthenticationService(Authentication authenticationService) {
        this.authenticationService = authenticationService;
    }

    @Autowired
    public void setIdTokenFactory(IdTokenFactory idTokenFactory) {
        this.idTokenFactory = idTokenFactory;
    }

    @Autowired
    public void setReplacedSessionIds(ReplacedSessionIds replacedSessionIds) {
        this.replacedSessionIds = replacedSessionIds;
    }

    @Autowired
    public void setSignIns(SignIns signIns) {
        this.signIns = signIns;
    }

    /**
     * Where the security context is kept between requests. Must be the repository that the filter
     * chain reads the context from. Nothing saves a changed context at the end of a request.
     */
    @Override
    public void setSecurityContextRepository(SecurityContextRepository securityContextRepository) {
        super.setSecurityContextRepository(new ExistingSession(securityContextRepository));
        this.securityContextRepository = securityContextRepository;
    }

    /**
     * This setting controls whether Spring's <code>SecurityContextHolder</code> will be reset
     * (emptied) whenever a login request is processed. The default is <code>true</code>, and this
     * option should only be set to <code>false</code> with extreme care. Problems occur When this
     * setting is <code>false</code> in portals that permits unauthenticated users because
     * authenticated users tend to retain their unauthenticated identity (e.g. 'guest') in Spring
     * Security.
     */
    public void setClearSecurityContextPriorToPortalAuthentication(boolean b) {
        this.clearSecurityContextPriorToPortalAuthentication = b;
    }

    @Autowired
    public void setSecurityContextFactories(Set<ISecurityContextFactory> securityContextFactories) {
        this.securityContextFactories = securityContextFactories;
    }

    @Override
    public void afterPropertiesSet() {
        super.afterPropertiesSet();
        credentialTokens = new HashMap<>(1);
        principalTokens = new HashMap<>(1);
        retrieveCredentialAndPrincipalTokens();
    }

    /**
     * Set the path to the portal's local login servlet.
     *
     * @param loginPath The path to the portal's local login servlet
     */
    public void setLoginPath(String loginPath) {
        this.loginPath = loginPath;
    }

    /**
     * Set the path to the portal's local logout servlet.
     *
     * @param logoutPath The path to the portal's local logout servlet
     */
    public void setLogoutPath(String logoutPath) {
        this.logoutPath = logoutPath;
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        final HttpServletRequest httpServletRequest = (HttpServletRequest) request;
        final HttpServletResponse httpServletResponse = (HttpServletResponse) response;

        // Set up some DEBUG logging for performance troubleshooting
        final long timestamp = System.currentTimeMillis();
        // Tagging with a UUID (instead of username) because username changes in the /Login process
        UUID uuid = null;
        if (logger.isDebugEnabled()) {
            uuid = UUID.randomUUID();
            logger.debug(
                    "STARTING [{}] for URI='{}' #milestone",
                    uuid,
                    httpServletRequest.getRequestURI());
        }

        final String currentPath = httpServletRequest.getServletPath();

        /*
         * Override the base class's main filter method to bypass this filter if we're currently at
         * the login servlet. Since that servlet sets up the user session and authentication, we
         * need it to run before this filter is useful.
         */
        if (loginPath.equals(currentPath)) {
            final org.springframework.security.core.Authentication originalAuthentication =
                    SecurityContextHolder.getContext().getAuthentication();
            if (clearSecurityContextPriorToPortalAuthentication) {
                SecurityContextHolder.clearContext();
            }
            logForLoginPath(currentPath);
            doPortalAuthentication(httpServletRequest, httpServletResponse, originalAuthentication);
            chain.doFilter(request, response);
        } else if (logoutPath.equals(currentPath)) {
            SecurityContextHolder.clearContext();
            // A sign-out from a swapped identity keeps the session. Take the context out of it.
            securityContextRepository.saveContext(
                    SecurityContextHolder.createEmptyContext(),
                    httpServletRequest,
                    httpServletResponse);
            logForLogoutPath(currentPath);
            chain.doFilter(request, response);
        }
        // otherwise, call the base class logic
        else {
            logForNonLoginOrLogoutPath(currentPath);
            doFilterForUser(httpServletRequest, response, chain);
        }

        if (logger.isDebugEnabled()) {
            logger.debug(
                    "FINISHED [{}] for URI='{}' in {}ms #milestone",
                    uuid,
                    httpServletRequest.getRequestURI(),
                    Long.toString(System.currentTimeMillis() - timestamp));
        }
    }

    /**
     * The user of the session sent the request, if the session has one. Otherwise a bearer token
     * can name the user, for this request only: it doesn't sign a user in to a session.
     */
    private void doFilterForUser(
            HttpServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        final HttpSession session = request.getSession(false);
        boolean signedIn = false;
        if (session != null) {
            try {
                final IPerson person = personManager.getPerson(request);
                if (person != null && !person.isGuest()) {
                    signIns.setCurrent(request, session, person.getName());
                    signedIn = true;
                }
            } catch (IllegalStateException e) {
                if (request.getSession(false) == session) {
                    throw e;
                }
                // The session has just ended: the request goes on as one without a session
                SecurityContextHolder.clearContext();
            }
        }
        if (signedIn) {
            super.doFilter(request, response, chain);
            return;
        }
        final TokenRequest tokenRequest = tokenRequest(request);
        if (tokenRequest == null) {
            super.doFilter(request, response, chain);
            return;
        }

        // The context of a guest's session, if there is one
        SecurityContextHolder.clearContext();
        // Session-scoped beans, and code without a request at hand, use the one that Spring has
        final RequestAttributes original = RequestContextHolder.getRequestAttributes();
        final ServletRequestAttributes attributes = new ServletRequestAttributes(tokenRequest);
        RequestContextHolder.setRequestAttributes(attributes);
        try {
            super.doFilter(tokenRequest, response, chain);
        } finally {
            RequestContextHolder.setRequestAttributes(original);
            attributes.requestCompleted();
            if (!request.isAsyncStarted()) {
                if (tokenRequest.isSessionUsed()) {
                    // The caches and the portlets' sessions that belong to it end with it
                    eventPublisher.publishEvent(
                            new HttpSessionDestroyedEvent(tokenRequest.getSession()));
                }
                tokenRequest.getSession().invalidate();
            }
        }
    }

    /** The request as one of the user that its token names, or null if it names none. */
    private @Nullable TokenRequest tokenRequest(HttpServletRequest request) {
        final Jws<Claims> token = idTokenFactory.getUserInfo(request);
        if (token == null
                || PersonFactory.getGuestUsernames().contains(token.getPayload().getSubject())) {
            return null;
        }
        final Claims claims = token.getPayload();
        final TokenRequest result =
                new TokenRequest(request, claims.getSubject(), secondsLeft(claims));
        signIns.setCurrent(result, idTokenFactory.getSignInId(claims), claims.getSubject());
        return result;
    }

    private static int secondsLeft(Claims claims) {
        final Date expires = claims.getExpiration();
        return expires == null
                ? 1
                : (int) Math.max(1L, (expires.getTime() - System.currentTimeMillis()) / 1000L);
    }

    /**
     * Gives the session another id if it has the one that the request came with. Tomcat also gives
     * that id to a session that has just been started, when another web application has a session
     * with it and the session cookie is for all applications ({@code sessionCookiePath="/"}).
     */
    private static void useNewSessionId(HttpServletRequest request) {
        final String requestedId = request.getRequestedSessionId();
        final HttpSession session = request.getSession(false);
        if (requestedId != null && session != null && requestedId.equals(session.getId())) {
            final String newId = request.changeSessionId();
            if (requestedId.equals(newId)) {
                throw new IllegalStateException("The session kept the id of the request");
            }
        }
    }

    @Override
    protected Object getPreAuthenticatedCredentials(HttpServletRequest request) {

        /*
         * First consult the Authorization header
         */
        if (request instanceof TokenRequest) {
            return idTokenFactory.getBearerToken(request);
        }

        // if there's no session, the user hasn't yet visited the login servlet and we should just
        // give up
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        // otherwise, use the person's current SecurityContext as the credentials
        final IPerson person = getPersonOf(session, request);
        logger.debug("getPreAuthenticatedCredentials -- person=[{}]", person);
        return person == null ? null : person.getSecurityContext();
    }

    @Override
    protected Object getPreAuthenticatedPrincipal(HttpServletRequest request) {

        /*
         * First consult the Authorization header
         */
        if (request instanceof TokenRequest) {
            final String username = ((TokenRequest) request).getUsername();
            logger.debug(
                    "Processing authentication for username='{}' based on OIDC Id token in the {} header",
                    username,
                    HttpHeaders.AUTHORIZATION);
            final IPerson person = personService.getPerson(username);
            return new PortalPersonUserDetails(person);
        }

        /*
         * Next check the session
         */
        final HttpSession session = request.getSession(false);
        if (session != null) {
            final IPerson person = getPersonOf(session, request);
            logger.debug("getPreAuthenticatedPrincipal -- person=[{}]", person);
            return person == null ? null : new PortalPersonUserDetails(person);
        }

        // Neither mechanism produced a principal
        return null;
    }

    /**
     * @return null if the session has just ended
     */
    private @Nullable IPerson getPersonOf(HttpSession session, HttpServletRequest request) {
        try {
            return personManager.getPerson(request);
        } catch (IllegalStateException e) {
            if (request.getSession(false) == session) {
                throw e;
            }
            return null;
        }
    }

    private void doPortalAuthentication(
            final HttpServletRequest request,
            final HttpServletResponse response,
            final org.springframework.security.core.Authentication originalAuthentication) {

        IdentitySwapHelper identitySwapHelper = null;
        final String requestedSessionId = request.getRequestedSessionId();
        if (request.isRequestedSessionIdValid()) {
            logger.debug(
                    "doPortalAuthentication for valid requested session id='{}'",
                    requestedSessionId);
            identitySwapHelper =
                    getIdentitySwapDataAndInvalidateSession(request, originalAuthentication);
        } else {
            logger.trace(
                    "Requested session id='{}' was not valid, so no attempt to apply "
                            + "swapping rules.",
                    requestedSessionId);
        }

        HttpSession s = request.getSession(true);
        useNewSessionId(request);
        IPerson person = null;
        try {
            final HashMap<String, String> principals;
            final HashMap<String, String> credentials;
            person = personManager.getPerson(request);

            if (identitySwapHelper != null && identitySwapHelper.isSwapOrUnswapRequest()) {
                handleIdentitySwap(person, s, identitySwapHelper);
                principals = new HashMap<>();
                credentials = new HashMap<>();
            }
            // Norm authN path
            else {
                // WE grab all of the principals and credentials from the request and load
                // them into their respective HashMaps.
                principals = getPropertyFromRequest(principalTokens, request);
                credentials = getPropertyFromRequest(credentialTokens, request);
            }

            // Attempt to authenticate using the incoming request
            authenticationService.authenticate(request, principals, credentials, person);
            if (person != null && !person.isGuest()) {
                signIns.start(s);
            }

            // The authentication restored by a return from a swapped identity goes into the new
            // session. Otherwise there is none yet, and the next request adds it.
            final SecurityContext securityContext = SecurityContextHolder.getContext();
            if (securityContext.getAuthentication() != null) {
                securityContextRepository.saveContext(securityContext, request, response);
            }
        } catch (Exception e) {
            // Log the exception
            logger.error("Exception authenticating the request", e);
            // Reset everything
            request.getSession(false).invalidate();
            // Add the authentication failure
            request.getSession(true).setAttribute(LoginController.AUTH_ERROR_KEY, Boolean.TRUE);
            useNewSessionId(request);
        }

        publishProfileSelectionEvent(person, request, identitySwapHelper);
    }

    /**
     * Helper inner class for encapsulating logic for determining whether or not the request is for
     * an identity "swap" or "unswap", and determining the "swap from" and "swap to" values.
     */
    class IdentitySwapHelper {
        private String originalUsername;
        private String personName;
        private int personId;
        private String targetProfile;
        private String targetUsername;
        private org.springframework.security.core.Authentication originalAuthenticationForSwap;
        private org.springframework.security.core.Authentication originalAuthenticationForUnswap;

        IdentitySwapHelper(final HttpSession s, final IPerson person) {
            // must pull out session data during creation because session may later be invalidated
            this.originalAuthenticationForUnswap =
                    identitySwapperManager.getOriginalAuthentication(s);
            this.originalUsername = identitySwapperManager.getOriginalUsername(s);
            this.personName = person.getName();
            this.personId = person.getID();
            this.targetUsername = identitySwapperManager.getTargetUsername(s);
            this.targetProfile = identitySwapperManager.getTargetProfile(s);
        }

        public boolean isSwapRequest() {
            return originalUsername == null && targetUsername != null;
        }

        public boolean isUnswapRequest() {
            return originalUsername != null;
        }

        public boolean isSwapOrUnswapRequest() {
            return isSwapRequest() || isUnswapRequest();
        }

        public org.springframework.security.core.Authentication getOriginalAuthenticationForSwap() {
            return originalAuthenticationForSwap;
        }

        public org.springframework.security.core.Authentication
                getOriginalAuthenticationForUnswap() {
            return originalAuthenticationForUnswap;
        }

        public String getSwapFromUid() {
            if (isSwapRequest()) {
                return personName;
            }
            if (isUnswapRequest()) {
                return targetUsername;
            }
            return null;
        }

        public String getSwapToUid() {
            if (isSwapRequest()) {
                return targetUsername;
            }
            if (isUnswapRequest()) {
                return originalUsername;
            }
            return null;
        }

        public int getSwapFromUserId() {
            return personId;
        }

        public String getTargetProfile() {
            return targetProfile;
        }

        public void setOriginalAuthenticationForSwap(
                final org.springframework.security.core.Authentication auth) {
            this.originalAuthenticationForSwap = auth;
        }
    }

    private IdentitySwapHelper getIdentitySwapDataAndInvalidateSession(
            final HttpServletRequest request,
            final org.springframework.security.core.Authentication originalAuth) {
        IdentitySwapHelper identitySwapHelper = null;
        try {
            HttpSession s = request.getSession(false);
            if (s != null) {
                final IPerson person = personManager.getPerson(request);
                identitySwapHelper = new IdentitySwapHelper(s, person);
                if (identitySwapHelper.isSwapRequest()) {
                    identitySwapHelper.setOriginalAuthenticationForSwap(originalAuth);
                }
                logger.debug("Invalidating the impersonated session in un-swapping.");
                // Requests sent with the old id before this answer arrives must not start a
                // session of their own (ReplacedSessionFilter)
                replacedSessionIds.add(s.getId());
                try {
                    signIns.end(s);
                } finally {
                    s.invalidate();
                }
            }
        } catch (IllegalStateException ise) {
            // ISE indicates session was already invalidated.
            // This is fine.  This servlet trying to guarantee that the session has been
            // invalidated;
            // it doesn't have to insist that it is the one that invalidated it.
            logger.trace("LoginServlet attempted to invalidate an already invalid session.", ise);
        }
        return identitySwapHelper;
    }

    private void handleIdentitySwap(
            final IPerson person,
            final HttpSession session,
            final IdentitySwapHelper identitySwapHelper) {
        String msgFormat;
        if (identitySwapHelper.isSwapRequest()) {
            msgFormat = "Swapping identity for '%s' to '%s'";
            identitySwapperManager.setOriginalUser(
                    session,
                    identitySwapHelper.getSwapFromUid(),
                    identitySwapHelper.getSwapToUid(),
                    identitySwapHelper.getOriginalAuthenticationForSwap());
            identitySwapperManager.setOriginalUserId(
                    session, identitySwapHelper.getSwapFromUserId());
        } else {
            msgFormat = "Reverting swapped identity from '%s' to '%s'";
            if (identitySwapHelper.getOriginalAuthenticationForUnswap() != null) {
                SecurityContextHolder.getContext()
                        .setAuthentication(identitySwapHelper.getOriginalAuthenticationForUnswap());
            }
        }
        person.setUserName(identitySwapHelper.getSwapToUid());
        final String msg =
                String.format(
                        msgFormat,
                        identitySwapHelper.getSwapFromUid(),
                        identitySwapHelper.getSwapToUid());
        swapperLog.warn(msg);

        // Setup the custom security context
        final IdentitySwapperPrincipal identitySwapperPrincipal =
                new IdentitySwapperPrincipal(person);
        final IdentitySwapperSecurityContext identitySwapperSecurityContext =
                new IdentitySwapperSecurityContext(identitySwapperPrincipal);
        person.setSecurityContext(identitySwapperSecurityContext);
    }

    private void publishProfileSelectionEvent(
            final IPerson person,
            final HttpServletRequest request,
            final IdentitySwapHelper identitySwapHelper) {
        final String requestedProfile = request.getParameter(LoginController.REQUESTED_PROFILE_KEY);
        if (requestedProfile != null) {
            final ProfileSelectionEvent event =
                    new ProfileSelectionEvent(this, requestedProfile, person, request);
            publishProfileSelectionEvent(event);
        } else if (identitySwapHelper != null && identitySwapHelper.isSwapRequest()) {
            final ProfileSelectionEvent event =
                    new ProfileSelectionEvent(
                            this, identitySwapHelper.getTargetProfile(), person, request);
            publishProfileSelectionEvent(event);
        } else {
            logger.trace(
                    "No requested or swapper profile requested so no profile selection event.");
        }
    }

    private void publishProfileSelectionEvent(final ProfileSelectionEvent event) {
        try {
            eventPublisher.publishEvent(event);
        } catch (final Exception e) {
            // failing to swap as the desired profile selection is bad,
            // but preventing login entirely is worse.  Log the exception and continue.
            logger.error("Exception on firing profile selection event='{}'", event, e);
        }
    }

    private void logForLoginPath(final String currentPath) {
        logger.debug(
                "Path [{}] is loginPath, so cleared security context so we can re-establish "
                        + "it once the new session is established.",
                currentPath);
    }

    private void logForLogoutPath(final String currentPath) {
        logger.debug(
                "Path [{}] is logoutPath, so cleared security context so can re-establish "
                        + "it once the new session is established.",
                currentPath);
    }

    private void logForNonLoginOrLogoutPath(final String currentPath) {
        logger.trace(
                "Path [{}] is neither a login nor a logout path, so no uPortal-custom "
                        + "filtering.",
                currentPath);
    }

    private void retrieveCredentialAndPrincipalTokens() {
        for (ISecurityContextFactory fac : securityContextFactories) {
            final String principalToken = fac.getPrincipalToken();
            if (StringUtils.isNotBlank(principalToken)) {
                principalTokens.put(fac.getName(), principalToken);
            }
            final String credentialToken = fac.getCredentialToken();
            if (StringUtils.isNotBlank(credentialToken)) {
                credentialTokens.put(fac.getName(), credentialToken);
            }
        }
    }

    /**
     * Get the values represented by each token from the request and load them into a HashMap that
     * is returned.
     *
     * @param tokens
     * @param request
     * @return HashMap of properties
     */
    private HashMap<String, String> getPropertyFromRequest(
            HashMap<String, String> tokens, HttpServletRequest request) {
        // Iterate through all of the other property keys looking for the first property
        // named like propname that has a value in the request
        HashMap<String, String> retHash = new HashMap<>();

        for (Map.Entry<String, String> entry : tokens.entrySet()) {
            String contextName = entry.getKey();
            String parmName = entry.getValue();
            String parmValue;
            if (request.getAttribute(parmName) != null) {
                // Upstream components (like servlet filters) may supply information
                // for the authentication process using request attributes.
                try {
                    parmValue = (String) request.getAttribute(parmName);
                } catch (ClassCastException cce) {
                    String msg = "The request attribute '" + parmName + "' must be a String.";
                    throw new RuntimeException(msg, cce);
                }
            } else {
                // If a configured parameter isn't provided by a request attribute,
                // check request parameters (i.e. querystring, form fields).
                parmValue = request.getParameter(parmName);
            }
            // null value causes exception in context.authentication
            // alternately we could just not set parm if value is null
            if ("password".equals(parmName)) {
                // make sure we don't trim passwords, since they might have
                // leading or trailing spaces
                parmValue = (parmValue == null ? "" : parmValue);
            } else {
                parmValue = (parmValue == null ? "" : parmValue).trim();
            }

            // The relationship between the way the properties are stored and the way
            // the subcontexts are named has to be closely looked at to make this work.
            // The keys are either "root" or the subcontext name that follows "root.". As
            // as example, the contexts ["root", "root.simple", "root.cas"] are represented
            // as ["root", "simple", "cas"].
            String key = (contextName.startsWith("root.") ? contextName.substring(5) : contextName);
            retHash.put(key, parmValue);
        }
        return (retHash);
    }

    @Override
    public void setApplicationEventPublisher(
            ApplicationEventPublisher anApplicationEventPublisher) {
        super.setApplicationEventPublisher(anApplicationEventPublisher);
        this.eventPublisher = anApplicationEventPublisher;
    }

    /**
     * Saves the context to the session that the user comes from. If this session has ended
     * meanwhile, the context isn't saved, and doesn't start another session.
     */
    private static final class ExistingSession implements SecurityContextRepository {

        private final SecurityContextRepository repository;

        ExistingSession(SecurityContextRepository repository) {
            this.repository = repository;
        }

        @Override
        public void saveContext(
                SecurityContext context, HttpServletRequest request, HttpServletResponse response) {
            repository.saveContext(
                    context,
                    new HttpServletRequestWrapper(request) {
                        @Override
                        public HttpSession getSession() {
                            return super.getSession(false);
                        }

                        @Override
                        public HttpSession getSession(boolean create) {
                            return super.getSession(false);
                        }
                    },
                    response);
        }

        @Override
        @Deprecated
        @SuppressWarnings("deprecation")
        public SecurityContext loadContext(HttpRequestResponseHolder holder) {
            return repository.loadContext(holder);
        }

        @Override
        public DeferredSecurityContext loadDeferredContext(HttpServletRequest request) {
            return repository.loadDeferredContext(request);
        }

        @Override
        public boolean containsContext(HttpServletRequest request) {
            return repository.containsContext(request);
        }
    }
}
