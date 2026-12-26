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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** The warm-up against a small HTTP server that answers as the portal does. */
public class WarmUpTest {

    private final List<String> requests = new CopyOnWriteArrayList<>();
    private final CountDownLatch pagesMayEnd = new CountDownLatch(1);
    private final ExecutorService executor = Executors.newCachedThreadPool();
    private HttpServer server;
    private URI portal;
    private volatile int pageStatus = 200;
    private volatile int sessionStatus = 200;
    private volatile String signedIn = "student";

    @Before
    public void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(executor);
        server.createContext("/", this::answer);
        server.start();
        portal = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/uPortal");
    }

    @After
    public void stopServer() {
        pagesMayEnd.countDown();
        server.stop(0);
        executor.shutdownNow();
    }

    private void answer(HttpExchange exchange) throws IOException {
        final String path = exchange.getRequestURI().toString();
        final String cookie = exchange.getRequestHeaders().getFirst("Cookie");
        final String body =
                new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        requests.add(
                exchange.getRequestMethod()
                        + " "
                        + path
                        + (body.isEmpty() ? "" : " " + body)
                        + (cookie == null ? "" : " [" + cookie + "]"));
        switch (path) {
            case "/uPortal/":
                // As a connector with a proxyName does
                exchange.getResponseHeaders()
                        .add("Set-Cookie", "JSESSIONID=guest; Path=/uPortal; Secure; HttpOnly");
                redirect(exchange, "https://portal.example.edu/uPortal/f/welcome/render.uP");
                break;
            case "/uPortal/Login":
                exchange.getResponseHeaders()
                        .add("Set-Cookie", "JSESSIONID=user; Path=/uPortal; Secure; HttpOnly");
                redirect(exchange, "/uPortal/f/home/render.uP");
                break;
            case "/uPortal/Logout":
                redirect(exchange, "https://cas.example.edu/cas/logout");
                break;
            case "/uPortal/api/session.json":
                send(exchange, sessionStatus, "{\"person\":{\"userName\":\"" + signedIn + "\"}}");
                break;
            default:
                await(pagesMayEnd);
                send(exchange, pageStatus, "<html></html>");
        }
    }

    @Test
    public void loadsTheGuestPageAndThenIsReady() throws Exception {
        final WarmUp warmUp = new WarmUp(true, "", "", "PT30S");
        warmUp.start(portal);
        assertFalse(warmUp.isReady());
        pagesMayEnd.countDown();
        awaitReady(warmUp);
        assertEquals(
                Collections.nCopies(
                        WarmUp.GUEST_PAGES, "GET /uPortal/f/welcome/render.uP [JSESSIONID=guest]"),
                requests.stream().filter(r -> r.contains("render.uP")).toList());
        assertEquals(
                "One session, which ends",
                List.of("GET /uPortal/", "GET /uPortal/Logout [JSESSIONID=guest]"),
                List.of(requests.get(0), requests.get(requests.size() - 1)));
        assertEquals(1, requests.stream().filter(r -> r.equals("GET /uPortal/")).count());
    }

    @Test
    public void signsTheAccountInAndOut() throws Exception {
        pagesMayEnd.countDown();
        final WarmUp warmUp = new WarmUp(true, "student", "p&ss", "PT30S");
        warmUp.start(portal);
        awaitReady(warmUp);
        assertEquals(
                List.of(
                        "POST /uPortal/Login userName=student&password=p%26ss",
                        "GET /uPortal/f/home/render.uP [JSESSIONID=user]",
                        "GET /uPortal/api/session.json [JSESSIONID=user]",
                        "GET /uPortal/Logout [JSESSIONID=user]"),
                requests.subList(requests.size() - 4, requests.size()));
        assertEquals(WarmUp.SIGN_INS, requests.stream().filter(r -> r.startsWith("POST")).count());
    }

    @Test
    public void startsOnce() throws Exception {
        pagesMayEnd.countDown();
        final WarmUp warmUp = new WarmUp(true, "", "", "PT30S");
        warmUp.start(portal);
        warmUp.start(portal);
        awaitReady(warmUp);
        warmUp.start(portal);
        assertEquals(2 * WarmUp.GUEST_PAGES + 1, requests.size());
    }

    @Test
    public void getsReadyWhenThePagesFail() throws Exception {
        pageStatus = 500;
        pagesMayEnd.countDown();
        final WarmUp warmUp = new WarmUp(true, "", "", "PT30S");
        warmUp.start(portal);
        awaitReady(warmUp);
        assertEquals(
                List.of(
                        "GET /uPortal/",
                        "GET /uPortal/f/welcome/render.uP [JSESSIONID=guest]",
                        "GET /uPortal/Logout [JSESSIONID=guest]"),
                requests);
    }

    @Test
    public void getsReadyWhenTheAccountCannotSignIn() throws Exception {
        signedIn = "guest";
        pagesMayEnd.countDown();
        final WarmUp warmUp = new WarmUp(true, "student", "wrong", "PT30S");
        warmUp.start(portal);
        awaitReady(warmUp);
        assertEquals(1, requests.stream().filter(r -> r.startsWith("POST")).count());
        assertTrue(requests.get(requests.size() - 1).startsWith("GET /uPortal/Logout"));
    }

    @Test
    public void signsOutWhenTheSessionCannotBeRead() throws Exception {
        sessionStatus = 500;
        pagesMayEnd.countDown();
        final WarmUp warmUp = new WarmUp(true, "student", "student", "PT30S");
        warmUp.start(portal);
        awaitReady(warmUp);
        assertEquals(
                List.of(
                        "GET /uPortal/api/session.json [JSESSIONID=user]",
                        "GET /uPortal/Logout [JSESSIONID=user]"),
                requests.subList(requests.size() - 2, requests.size()));
    }

    @Test
    public void getsReadyWhenItTakesTooLong() throws Exception {
        final WarmUp warmUp = new WarmUp(true, "", "", "PT0.5S");
        warmUp.start(portal);
        awaitReady(warmUp);
        assertEquals("The page still runs", 1, pagesMayEnd.getCount());
    }

    @Test
    public void canBeSwitchedOff() {
        final WarmUp warmUp = new WarmUp(false, "student", "student", "PT30S");
        assertTrue(warmUp.isReady());
        warmUp.start(portal);
        assertEquals(List.of(), requests);
    }

    private static void awaitReady(WarmUp warmUp) throws InterruptedException {
        final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!warmUp.isReady()) {
            assertTrue("Not ready after 20 s", System.nanoTime() < end);
            Thread.sleep(10);
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void redirect(HttpExchange exchange, String location) throws IOException {
        exchange.getResponseHeaders().add("Location", location);
        exchange.sendResponseHeaders(302, -1);
        exchange.close();
    }

    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        final byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
