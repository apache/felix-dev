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
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNotNull;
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
import java.util.Dictionary;
import java.util.Hashtable;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.felix.http.base.internal.HttpServiceController;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.Constants;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.BundleListener;
import org.osgi.framework.FrameworkUtil;
import org.osgi.framework.ServiceFactory;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.SynchronousBundleListener;
import org.osgi.service.http.HttpService;
import org.osgi.service.http.runtime.HttpServiceRuntime;

import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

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
    /** All bundle listeners registered by the service, e.g. also the one of the web application tracker. */
    private final List<BundleListener> bundleListeners = new CopyOnWriteArrayList<>();
    private final AtomicReference<ServiceFactory<HttpService>> httpServiceFactory = new AtomicReference<>();
    private final ExecutorService executor = Executors.newCachedThreadPool();

    private int port;
    private Bundle bundle;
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

        @Override
        public void destroy() {
            if (!requestCompleted.get()) {
                unregisteredBeforeRequestCompleted.set(true);
            }
        }
    }

    @Before
    public void setUp() throws Exception {
        try (ServerSocket s = new ServerSocket(0)) {
            port = s.getLocalPort();
        }

        bundle = mock(Bundle.class);
        when(bundle.getHeaders()).thenReturn(new Hashtable<String, String>());
        systemBundle = mock(Bundle.class);
        when(systemBundle.getBundleId()).thenReturn(0L);

        final ServiceReference<?> ref = mock(ServiceReference.class);
        when(ref.getProperty(Constants.SERVICE_ID)).thenReturn(1L);
        final ServiceRegistration<?> reg = mock(ServiceRegistration.class);
        doAnswer(inv -> ref).when(reg).getReference();

        final BundleContext context = mock(BundleContext.class);
        when(context.getBundle()).thenReturn(bundle);
        when(context.getBundle(0L)).thenReturn(systemBundle);
        when(context.createFilter(anyString()))
                .thenAnswer(inv -> FrameworkUtil.createFilter(inv.getArgument(0)));
        doAnswer(inv -> {
            bundleListeners.add(inv.getArgument(0));
            return null;
        }).when(context).addBundleListener(any(BundleListener.class));
        // the HttpService registration records whether it is removed while the request is still running
        final ServiceRegistration<?> httpServiceRegistration = mock(ServiceRegistration.class);
        doAnswer(inv -> ref).when(httpServiceRegistration).getReference();
        doAnswer(inv -> {
            if (!requestCompleted.get()) {
                unregisteredBeforeRequestCompleted.set(true);
            }
            return null;
        }).when(httpServiceRegistration).unregister();
        // HttpService and the default ServletContextHelper are registered as service factories
        doAnswer(inv -> {
            if (HttpService.class.equals(inv.getArgument(0))) {
                httpServiceFactory.set(inv.getArgument(1));
                return httpServiceRegistration;
            }
            return reg;
        }).when(context).registerService((Class<HttpService>) isNotNull(), (ServiceFactory<HttpService>) any(ServiceFactory.class),
                any(Dictionary.class));
        doAnswer(inv -> reg).when(context).registerService((Class<HttpServiceRuntime>) isNotNull(),
                any(HttpServiceRuntime.class), any(Dictionary.class));
        doAnswer(inv -> reg).when(context).registerService(any(String[].class), any(ServiceFactory.class),
                any(Dictionary.class));

        final HttpServiceController controller = new HttpServiceController(context);

        final Hashtable<String, Object> props = new Hashtable<>();
        props.put(JettyConfig.HTTP_PORT, port);
        props.put(JettyConfig.FELIX_JETTY_STATISTICS_HANDLER_ENABLE, true);
        props.put(JettyConfig.FELIX_JETTY_STOP_TIMEOUT, 10000L);

        jetty = new JettyService(context, controller, props);
        jetty.start();

        @SuppressWarnings("unchecked")
        final ServiceRegistration<HttpService> httpServiceReg = mock(ServiceRegistration.class);
        final HttpService httpService = httpServiceFactory.get().getService(bundle, httpServiceReg);
        httpService.registerServlet("/", new SlowServlet(), null, null);
    }

    @After
    public void tearDown() throws Exception {
        releaseRequest.countDown();
        jetty.stop();
        executor.shutdownNow();
    }

    @Test
    public void inFlightRequestCompletesBeforeUnregisterOnStop() throws Exception {
        final Future<byte[]> response = executor.submit(this::get);
        assertTrue("request did not start", requestStarted.await(10, TimeUnit.SECONDS));

        final Future<?> stopping = executor.submit(() -> {
            jetty.stop();
            return null;
        });
        releaseAfterStopBegins();
        stopping.get(20, TimeUnit.SECONDS);

        assertCompleteResponse(response.get(20, TimeUnit.SECONDS));
        assertFalse("HttpService or servlet was unregistered while a request was still running",
                unregisteredBeforeRequestCompleted.get());
    }

    @Test
    public void jettyStopsAndDrainsWhenFrameworkStops() throws Exception {
        assertTrue("no synchronous bundle listener registered for framework shutdown",
                bundleListeners.stream().anyMatch(SynchronousBundleListener.class::isInstance));

        final Future<byte[]> response = executor.submit(this::get);
        assertTrue("request did not start", requestStarted.await(10, TimeUnit.SECONDS));

        // the framework delivers STOPPING for the system bundle before it stops any other bundle
        final Future<?> stopping = executor.submit(() -> {
            final BundleEvent event = new BundleEvent(BundleEvent.STOPPING, systemBundle);
            for (final BundleListener listener : bundleListeners) {
                if (listener instanceof SynchronousBundleListener) {
                    listener.bundleChanged(event);
                }
            }
            return null;
        });
        releaseAfterStopBegins();
        stopping.get(20, TimeUnit.SECONDS);

        assertCompleteResponse(response.get(20, TimeUnit.SECONDS));
        assertFalse("HttpService or servlet was unregistered while a request was still running",
                unregisteredBeforeRequestCompleted.get());
        try (Socket s = new Socket("localhost", port)) {
            fail("Jetty still accepts connections after framework shutdown started");
        } catch (final ConnectException expected) {
            // connector is closed
        }
    }

    private void releaseAfterStopBegins() throws InterruptedException {
        // give the stop a moment to reach the point where it waits for the request
        Thread.sleep(500);
        releaseRequest.countDown();
    }

    private byte[] get() throws IOException {
        try (Socket s = new Socket("localhost", port)) {
            s.setSoTimeout(20000);
            final OutputStream out = s.getOutputStream();
            out.write(("GET / HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n")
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
