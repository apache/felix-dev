/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.felix.http.jetty.internal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Hashtable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.felix.http.base.internal.EventDispatcher;
import org.apache.felix.http.base.internal.HttpServiceController;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.BundleListener;
import org.osgi.framework.FrameworkUtil;
import org.osgi.framework.SynchronousBundleListener;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Verifies that requests already being processed complete before the
 * HTTP service runtime is unregistered, both when the bundle is stopped
 * and when the framework shuts down.
 */
public class JettyServiceStopTest {

    private static final int BODY_SIZE = 64 * 1024;

    private final CountDownLatch requestStarted = new CountDownLatch(1);
    private final CountDownLatch releaseRequest = new CountDownLatch(1);
    private final AtomicBoolean requestCompleted = new AtomicBoolean();
    private final AtomicBoolean unregisteredBeforeRequestCompleted = new AtomicBoolean();
    private final AtomicReference<BundleListener> bundleListener = new AtomicReference<>();
    private final ExecutorService executor = Executors.newCachedThreadPool();

    private int port;
    private Bundle systemBundle;
    private JettyService jetty;

    /** Writes half the body, waits to be released, then writes the rest. */
    private class SlowServlet extends HttpServlet {
        private static final long serialVersionUID = 1L;

        @Override
        protected void doGet(final HttpServletRequest req, final HttpServletResponse resp) throws IOException {
            resp.setContentType("text/plain");
            resp.setContentLength(BODY_SIZE);
            final OutputStream out = resp.getOutputStream();
            final byte[] half = new byte[BODY_SIZE / 2];
            out.write(half);
            out.flush();
            requestStarted.countDown();
            try {
                releaseRequest.await(10, TimeUnit.SECONDS);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            out.write(half);
            requestCompleted.set(true);
        }
    }

    @Before
    public void setUp() throws Exception {
        try (ServerSocket s = new ServerSocket(0)) {
            port = s.getLocalPort();
        }

        final Bundle bundle = mock(Bundle.class);
        when(bundle.getHeaders()).thenReturn(new Hashtable<>());
        systemBundle = mock(Bundle.class);
        when(systemBundle.getBundleId()).thenReturn(0L);

        final BundleContext context = mock(BundleContext.class);
        when(context.getBundle()).thenReturn(bundle);
        when(context.getBundle(0L)).thenReturn(systemBundle);
        when(context.createFilter(anyString()))
                .thenAnswer(inv -> FrameworkUtil.createFilter(inv.getArgument(0)));
        doAnswer(inv -> {
            bundleListener.set(inv.getArgument(0));
            return null;
        }).when(context).addBundleListener(any(BundleListener.class));

        final HttpServiceController controller = mock(HttpServiceController.class);
        when(controller.createDispatcherServlet()).thenReturn(new SlowServlet());
        when(controller.getEventDispatcher()).thenReturn(mock(EventDispatcher.class));
        doAnswer(inv -> {
            if (!requestCompleted.get()) {
                unregisteredBeforeRequestCompleted.set(true);
            }
            return null;
        }).when(controller).unregister();

        final Hashtable<String, Object> props = new Hashtable<>();
        props.put(JettyConfig.HTTP_PORT, port);
        props.put(JettyConfig.FELIX_JETTY_STOP_TIMEOUT, 10000L);

        jetty = new JettyService(context, controller, props);
        jetty.start();
    }

    @After
    public void tearDown() throws Exception {
        releaseRequest.countDown();
        jetty.stop();
        executor.shutdownNow();
    }

    @Test
    public void inFlightRequestCompletesBeforeUnregisterOnStop() throws Exception {
        final Future<byte[]> response = executor.submit(() -> get(false));
        assertTrue("request did not start", requestStarted.await(10, TimeUnit.SECONDS));

        final Future<?> stopping = executor.submit(() -> {
            jetty.stop();
            return null;
        });
        releaseAfterStopBegins();
        stopping.get(20, TimeUnit.SECONDS);

        assertCompleteResponse(response.get(20, TimeUnit.SECONDS));
        assertFalse("HTTP service runtime was unregistered while a request was still running",
                unregisteredBeforeRequestCompleted.get());
    }

    @Test
    public void jettyStopsAndDrainsWhenFrameworkStops() throws Exception {
        final BundleListener listener = bundleListener.get();
        assertNotNull("no bundle listener registered for framework shutdown", listener);
        assertTrue("framework shutdown listener must be synchronous",
                listener instanceof SynchronousBundleListener);

        final Future<byte[]> response = executor.submit(() -> get(true));
        assertTrue("request did not start", requestStarted.await(10, TimeUnit.SECONDS));

        // the framework delivers STOPPING for the system bundle before it stops any other bundle
        final Future<?> stopping = executor.submit(() -> {
            listener.bundleChanged(new BundleEvent(BundleEvent.STOPPING, systemBundle));
            return null;
        });
        releaseAfterStopBegins();
        stopping.get(20, TimeUnit.SECONDS);

        assertCompleteResponse(response.get(20, TimeUnit.SECONDS));
        assertFalse("HTTP service runtime was unregistered while a request was still running",
                unregisteredBeforeRequestCompleted.get());
        try (Socket s = new Socket("localhost", port)) {
            fail("Jetty still accepts connections after framework shutdown started");
        } catch (final ConnectException expected) {
            // connector is closed
        }
    }

    /**
     * Releases the request once Jetty refuses new connections. Jetty closes its
     * connector at the start of a graceful stop, so the stop is then waiting for
     * the request.
     */
    private void releaseAfterStopBegins() throws InterruptedException {
        final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (acceptsConnections()) {
            assertTrue("Jetty did not start to stop", System.nanoTime() < deadline);
            Thread.sleep(10);
        }
        assertFalse("request completed before it was released", requestCompleted.get());
        releaseRequest.countDown();
    }

    private boolean acceptsConnections() {
        try (Socket s = new Socket("localhost", port)) {
            return true;
        } catch (final IOException e) {
            return false;
        }
    }

    /**
     * Sends a GET and reads until the server closes the connection. Without
     * {@code Connection: close} the server has to close the keep-alive
     * connection itself after the response.
     */
    private byte[] get(final boolean keepAlive) throws IOException {
        try (Socket s = new Socket("localhost", port)) {
            s.setSoTimeout(20000);
            final OutputStream out = s.getOutputStream();
            out.write(("GET / HTTP/1.1\r\nHost: localhost\r\n" + (keepAlive ? "" : "Connection: close\r\n") + "\r\n")
                    .getBytes(StandardCharsets.ISO_8859_1));
            out.flush();
            final InputStream in = s.getInputStream();
            final ByteArrayOutputStream buf = new ByteArrayOutputStream();
            final byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) != -1) {
                buf.write(b, 0, n);
            }
            return buf.toByteArray();
        }
    }

    private static void assertCompleteResponse(final byte[] raw) {
        final String text = new String(raw, StandardCharsets.ISO_8859_1);
        assertTrue("unexpected status: " + text.substring(0, Math.min(40, text.length())),
                text.startsWith("HTTP/1.1 200"));
        final int headerEnd = text.indexOf("\r\n\r\n");
        assertTrue("no end of headers", headerEnd > 0);
        // the servlet sets Content-Length, so a short body means the response was cut
        assertEquals("response body was cut short", BODY_SIZE, raw.length - headerEnd - 4);
    }
}
