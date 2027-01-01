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
package org.apereo.portal.utils.web.resource;

import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableMap.Builder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import java.io.IOException;
import java.util.HashSet;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.apereo.portal.utils.web.resource.om.Included;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.web.util.OnCommittedResponseWrapper;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.GenericFilterBean;

/**
 * Sets Expires and Cache-Control "public, max-age" headers on resources based on their paths. Uses
 * {@link AntPathMatcher} to match paths. An error (a status of 400 or above) doesn't get them: a
 * proxy could otherwise keep the 404 for a file that a rolling deployment hasn't brought yet.
 *
 * @author Eric Dalquist
 * @version $Revision$
 */
public class PathBasedCacheExpirationFilter extends GenericFilterBean {
    protected final Logger logger = LoggerFactory.getLogger(this.getClass());

    final Map<String, Long> DEFAULT_CACHE_PATHS =
            ImmutableMap.of(
                    "/**/*.aggr.min.js", TimeUnit.DAYS.toSeconds(365),
                    "/**/*.aggr.min.css", TimeUnit.DAYS.toSeconds(365),
                    "/**/*.min.js", TimeUnit.DAYS.toSeconds(365),
                    "/**/*.min.css", TimeUnit.DAYS.toSeconds(365),
                    "/rs/**/*", TimeUnit.DAYS.toSeconds(365));

    private ResourcesElementsProvider resourcesElementsProvider;
    private Map<String, Long> cacheMaxAges;
    private Map<Long, String> cachedControlStrings;

    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    public PathBasedCacheExpirationFilter() {
        this.setCacheMaxAges(DEFAULT_CACHE_PATHS);
    }

    /**
     * Specify map of ant paths to max-age times (in seconds). The default map is:
     *
     * <p>/**&#47;*.aggr.min.js - 365 days /**&#47;*.aggr.min.css - 365 days /**&#47;*.min.js - 365
     * days /**&#47;*.min.css - 365 days /rs/**&#47;* - 365 days
     */
    public void setCacheMaxAges(Map<String, ? extends Number> cacheMaxAges) {
        final Builder<String, Long> cacheMaxAgesBuilder = ImmutableMap.builder();
        final Builder<Long, String> cachedControlStringsBuilder = ImmutableMap.builder();
        final Set<Long> maxAgeLog = new HashSet<Long>();

        for (final Map.Entry<String, ? extends Number> cacheMaxAgeEntry : cacheMaxAges.entrySet()) {
            final Number maxAgeNum = cacheMaxAgeEntry.getValue();
            final int maxAge = maxAgeNum.intValue();
            final long maxAgeMillis = TimeUnit.SECONDS.toMillis(maxAge);
            cacheMaxAgesBuilder.put(cacheMaxAgeEntry.getKey(), maxAgeMillis);

            if (maxAgeLog.add(maxAgeMillis)) {
                cachedControlStringsBuilder.put(maxAgeMillis, "public, max-age=" + maxAge);
            }
        }

        this.cacheMaxAges = cacheMaxAgesBuilder.build();
        this.cachedControlStrings = cachedControlStringsBuilder.build();
    }

    /**
     * ResourcesElementsProvider, if not set {@link
     * ResourcesElementsProviderUtils#getOrCreateResourcesElementsProvider(jakarta.servlet.ServletContext)}
     * is used.
     */
    public void setResourcesElementsProvider(ResourcesElementsProvider resourcesElementsProvider) {
        this.resourcesElementsProvider = resourcesElementsProvider;
    }

    /* (non-Javadoc)
     * @see org.springframework.web.filter.GenericFilterBean#initFilterBean()
     */
    @Override
    protected void initFilterBean() throws ServletException {
        if (this.resourcesElementsProvider == null) {
            final ServletContext servletContext = this.getServletContext();
            this.resourcesElementsProvider =
                    ResourcesElementsProviderUtils.getOrCreateResourcesElementsProvider(
                            servletContext);
        }
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        final Long maxAge =
                response instanceof HttpServletResponse && request instanceof HttpServletRequest
                        ? getMaxAge((HttpServletRequest) request)
                        : null;
        if (maxAge == null) {
            chain.doFilter(request, response);
            return;
        }

        final ExpirationResponse expirationResponse =
                new ExpirationResponse((HttpServletResponse) response, maxAge);
        chain.doFilter(request, new ErrorAwareResponse(expirationResponse));

        // A short response, or one without a body, isn't committed yet. An asynchronous one isn't
        // finished, and gets the headers when it is committed.
        if (!request.isAsyncStarted()) {
            expirationResponse.setExpirationHeaders();
        }
    }

    /** The lifetime for the request's path in milliseconds, or null if it has none. */
    private Long getMaxAge(HttpServletRequest request) {
        if (this.resourcesElementsProvider.getIncludedType(request) == Included.AGGREGATED) {
            final String path = request.getServletPath();
            for (final Entry<String, Long> entry : this.cacheMaxAges.entrySet()) {
                if (this.pathMatcher.match(entry.getKey(), path)) {
                    return entry.getValue();
                }
            }
        }
        return null;
    }

    /**
     * Sets the headers just before the response is committed, when its status is known. A header
     * can't be taken back from a response, so setting them earlier would leave them on an error.
     */
    private final class ExpirationResponse extends OnCommittedResponseWrapper {
        private final Long maxAge;

        ExpirationResponse(HttpServletResponse response, Long maxAge) {
            super(response);
            this.maxAge = maxAge;
        }

        @Override
        protected void onResponseCommitted() {
            setExpirationHeaders();
        }

        void skipExpirationHeaders() {
            disableOnResponseCommitted();
        }

        /** Leaves an error alone, and any header that the resource set itself. */
        void setExpirationHeaders() {
            if (isDisableOnResponseCommitted() || isCommitted() || getStatus() >= 400) {
                return;
            }
            if (!containsHeader("Expires")) {
                setDateHeader("Expires", System.currentTimeMillis() + this.maxAge);
            }
            if (!containsHeader("Cache-Control")) {
                setHeader("Cache-Control", cachedControlStrings.get(this.maxAge));
            }
        }
    }

    /**
     * {@link OnCommittedResponseWrapper} reports a commit before it passes on the status of <code>
     * sendError</code>, and its methods are final. This wrapper sees the status first.
     */
    private static final class ErrorAwareResponse extends HttpServletResponseWrapper {
        private final ExpirationResponse expirationResponse;

        ErrorAwareResponse(ExpirationResponse expirationResponse) {
            super(expirationResponse);
            this.expirationResponse = expirationResponse;
        }

        @Override
        public void sendError(int status) throws IOException {
            skipExpirationHeadersOnError(status);
            super.sendError(status);
        }

        @Override
        public void sendError(int status, String message) throws IOException {
            skipExpirationHeadersOnError(status);
            super.sendError(status, message);
        }

        private void skipExpirationHeadersOnError(int status) {
            if (status >= 400) {
                this.expirationResponse.skipExpirationHeaders();
            }
        }
    }
}
