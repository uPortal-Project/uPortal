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
package org.apereo.portal.health;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Loads the portal's pages before the first user does, so that the user doesn't wait while classes
 * are loaded and caches are filled.
 *
 * <p>The first question of a load balancer starts it, because its request shows the address where
 * the portal answers. Until it has ended, the server isn't ready. It requests the guest page a few
 * times, in one session that it ends. If an account is configured, it also signs that account in
 * with the portal's login and signs it out again. A page that fails, or a warm-up that takes too
 * long, is logged, and the server gets ready without it: a cold server is better than none.
 */
@Component
public class WarmUp implements IReadinessCheck {

    /** After about this many, a page takes 0.1 s in place of 2.5 s on 4 processors. */
    static final int GUEST_PAGES = 10;

    static final int SIGN_INS = 3;
    private static final int MAX_REDIRECTS = 10;

    private final Logger logger = LoggerFactory.getLogger(getClass());

    private final HttpClient client =
            HttpClient.newBuilder()
                    .version(HttpClient.Version.HTTP_1_1)
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build();
    private final String userName;
    private final String password;
    private final Duration maxDuration;
    private final AtomicBoolean started = new AtomicBoolean();
    private volatile boolean ended;

    public WarmUp(
            @Value("${org.apereo.portal.warmup.enabled:true}") boolean enabled,
            @Value("${org.apereo.portal.warmup.userName:}") String userName,
            @Value("${org.apereo.portal.warmup.password:}") String password,
            @Value("${org.apereo.portal.warmup.maxDuration:PT2M}") String maxDuration) {
        this.ended = !enabled;
        this.userName = userName;
        this.password = password;
        this.maxDuration = Duration.parse(maxDuration);
    }

    @Override
    public String getName() {
        return "warm-up";
    }

    @Override
    public boolean isReady() {
        return ended;
    }

    /**
     * Starts the warm-up in the background, once.
     *
     * @param portal the address of the portal on this server, such as http://10.1.2.3:8080/uPortal
     */
    void start(URI portal) {
        if (ended || !started.compareAndSet(false, true)) {
            return;
        }
        final Thread thread = new Thread(() -> run(portal), "uP-WarmUp");
        thread.setDaemon(true);
        thread.start();
        final Thread limit =
                new Thread(
                        () -> {
                            try {
                                thread.join(maxDuration.toMillis());
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                            }
                            if (!ended) {
                                logger.warn(
                                        "The warm-up takes longer than {}. This server gets ready"
                                                + " without it",
                                        maxDuration);
                                ended = true;
                                thread.interrupt();
                            }
                        },
                        "uP-WarmUpLimit");
        limit.setDaemon(true);
        limit.start();
    }

    private void run(URI portal) {
        final long start = System.nanoTime();
        try {
            long first = 0;
            long last = 0;
            final Browser guest = new Browser(portal);
            try {
                for (int i = 0; i < GUEST_PAGES; i++) {
                    final long before = System.nanoTime();
                    guest.get("/");
                    last = millisSince(before);
                    first = i == 0 ? last : first;
                }
            } finally {
                guest.signOut();
            }
            logger.info(
                    "Warm-up: the first guest page took {} ms, number {} took {} ms",
                    first,
                    GUEST_PAGES,
                    last);
            if (StringUtils.isNotBlank(userName)) {
                for (int i = 0; i < SIGN_INS; i++) {
                    final long before = System.nanoTime();
                    signInAndOut(new Browser(portal));
                    last = millisSince(before);
                    first = i == 0 ? last : first;
                }
                logger.info(
                        "Warm-up: the first sign-in took {} ms, number {} took {} ms",
                        first,
                        SIGN_INS,
                        last);
            }
        } catch (IOException e) {
            logger.warn("The warm-up failed. This server gets ready without it", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            ended = true;
            logger.info("The warm-up ended after {} ms", millisSince(start));
        }
    }

    private void signInAndOut(Browser browser) throws IOException, InterruptedException {
        final String session;
        try {
            browser.postForm(
                    "/Login", "userName=" + encode(userName) + "&password=" + encode(password));
            session = browser.get("/api/session.json");
        } finally {
            browser.signOut();
        }
        if (!session.contains("\"userName\":\"" + userName + "\"")) {
            throw new IOException(
                    "The account in org.apereo.portal.warmup.userName couldn't sign in with"
                            + " /Login");
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static long millisSince(long nanoTime) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - nanoTime);
    }

    /**
     * One browser session. A redirect may have the public address of the portal. It is followed on
     * this server, unless it leaves the portal.
     */
    private final class Browser {
        private final URI portal;

        /** The session cookie can be for HTTPS only. A {@code CookieManager} wouldn't send it. */
        private final Map<String, String> cookies = new TreeMap<>();

        Browser(URI portal) {
            this.portal = portal;
        }

        String get(String path) throws IOException, InterruptedException {
            return send(HttpRequest.newBuilder(resolve(path)));
        }

        void postForm(String path, String body) throws IOException, InterruptedException {
            send(
                    HttpRequest.newBuilder(resolve(path))
                            .header("Content-Type", "application/x-www-form-urlencoded")
                            .POST(HttpRequest.BodyPublishers.ofString(body)));
        }

        /**
         * Ends the session, so that it doesn't stay in the session store until it times out. The
         * redirect after it leads to a page that would start a new one.
         */
        void signOut() throws InterruptedException {
            if (cookies.isEmpty()) {
                return;
            }
            try {
                client.send(
                        prepare(HttpRequest.newBuilder(resolve("/Logout"))),
                        HttpResponse.BodyHandlers.discarding());
            } catch (IOException e) {
                logger.debug("The warm-up couldn't sign out", e);
            }
        }

        private HttpRequest prepare(HttpRequest.Builder request) {
            request.timeout(maxDuration).header("User-Agent", "uPortal-warm-up");
            if (!cookies.isEmpty()) {
                request.header("Cookie", cookieHeader());
            }
            return request.build();
        }

        private URI resolve(String path) {
            return URI.create(portal + path);
        }

        private String send(HttpRequest.Builder request) throws IOException, InterruptedException {
            HttpRequest.Builder next = request;
            for (int i = 0; i < MAX_REDIRECTS; i++) {
                final HttpResponse<String> response =
                        client.send(prepare(next), HttpResponse.BodyHandlers.ofString());
                response.headers().allValues("Set-Cookie").forEach(this::keep);
                final URI uri = response.uri();
                if (response.statusCode() >= 400) {
                    throw new IOException(
                            "HTTP " + response.statusCode() + " from " + uri.getPath());
                }
                final String location = response.headers().firstValue("Location").orElse(null);
                if (location == null) {
                    return response.body();
                }
                final URI target = uri.resolve(location);
                if (!target.getPath().startsWith(portal.getPath() + "/")) {
                    logger.debug("Not following a redirect to {}", target);
                    return response.body();
                }
                final String query = target.getRawQuery();
                next =
                        HttpRequest.newBuilder(
                                portal.resolve(
                                        target.getRawPath() + (query == null ? "" : "?" + query)));
            }
            throw new IOException("Too many redirects from " + portal);
        }

        private void keep(String setCookie) {
            final String pair = StringUtils.substringBefore(setCookie, ";");
            cookies.put(
                    StringUtils.substringBefore(pair, "=").trim(),
                    StringUtils.substringAfter(pair, "=").trim());
        }

        private String cookieHeader() {
            return cookies.entrySet().stream()
                    .map(cookie -> cookie.getKey() + "=" + cookie.getValue())
                    .collect(Collectors.joining("; "));
        }
    }
}
