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
package org.apereo.portal.groups.grouper;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A local HTTP server in place of Grouper. grouperClient reads the headers {@code
 * X-Grouper-success} and {@code X-Grouper-resultCode} only in this spelling, as Grouper sends them.
 * The JDK's HttpServer can't be used, because it sends {@code X-grouper-success}.
 */
final class GrouperReplayServer implements AutoCloseable {

    /** Matches the port in src/test/resources/grouper.client.properties. */
    private static final int PORT = 53619;

    interface Handler {
        void handle(Call call) throws IOException;
    }

    /** One call, each in a thread of its own. */
    static final class Call {
        private final Socket socket;

        /** The JSON that grouperClient sent. */
        final String request;

        private Call(Socket socket) throws IOException {
            this.socket = socket;
            final InputStream in = new BufferedInputStream(socket.getInputStream());
            int length = 0;
            for (String line = readLine(in); !line.isEmpty(); line = readLine(in)) {
                if (line.toLowerCase().startsWith("content-length:")) {
                    length = Integer.parseInt(line.substring(line.indexOf(':') + 1).trim());
                }
            }
            this.request = new String(in.readNBytes(length), StandardCharsets.UTF_8);
        }

        private static String readLine(InputStream in) throws IOException {
            final StringBuilder line = new StringBuilder();
            for (int c = in.read(); c != '\n' && c != -1; c = in.read()) {
                if (c != '\r') {
                    line.append((char) c);
                }
            }
            return line.toString();
        }

        /** Answers as Grouper does. */
        void respond(String body, boolean success) throws IOException {
            respond(
                    "200 OK",
                    "application/json",
                    body,
                    "X-Grouper-success: " + (success ? "T" : "F") + "\r\n",
                    "X-Grouper-resultCode: "
                            + (success ? "SUCCESS" : "SUBJECT_NOT_FOUND")
                            + "\r\n");
        }

        /** Answers as a proxy in front of a Grouper that is down. */
        void respond503() throws IOException {
            respond(
                    "503 Service Unavailable",
                    "text/html",
                    "<html><body>503 Service Unavailable</body></html>");
        }

        private void respond(String status, String type, String body, String... headers)
                throws IOException {
            final byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            final String head =
                    "HTTP/1.1 "
                            + status
                            + "\r\nContent-Type: "
                            + type
                            + "\r\nContent-Length: "
                            + bytes.length
                            + "\r\nConnection: close\r\n"
                            + String.join("", headers)
                            + "\r\n";
            socket.getOutputStream().write(head.getBytes(StandardCharsets.US_ASCII));
            socket.getOutputStream().write(bytes);
            socket.getOutputStream().flush();
        }
    }

    private final ServerSocket server;
    private final ExecutorService threads = Executors.newCachedThreadPool();

    GrouperReplayServer(Handler handler) throws IOException {
        server = new ServerSocket(PORT, 50, InetAddress.getLoopbackAddress());
        threads.execute(
                () -> {
                    try {
                        while (true) {
                            final Socket socket = server.accept();
                            threads.execute(() -> handle(socket, handler));
                        }
                    } catch (IOException e) {
                        // The test closed the server
                    }
                });
    }

    private static void handle(Socket socket, Handler handler) {
        try (socket) {
            handler.handle(new Call(socket));
        } catch (IOException e) {
            // The client gave up, as in the tests with a timeout
        }
    }

    @Override
    public void close() throws IOException {
        server.close();
        threads.shutdownNow();
    }
}
