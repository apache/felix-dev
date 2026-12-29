/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.apache.felix.webconsole.internal.servlet;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.felix.webconsole.spi.SecurityProvider;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.osgi.framework.Bundle;
import org.osgi.util.tracker.ServiceTracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.atomic.AtomicReference;

public class OsgiManagerHttpContextTest {

    @Test
    public void testPathsInHandleSecurity() throws Exception {

        Bundle bundle = Mockito.mock(Bundle.class);
        SecurityProvider provider = Mockito.mock(SecurityProvider.class);
        ServiceTracker<SecurityProvider, SecurityProvider> tracker = Mockito.mock(ServiceTracker.class);
        Mockito.when(tracker.getService()).thenReturn(provider);

        OsgiManagerHttpContext ctx = new OsgiManagerHttpContext(bundle, new AtomicReference<>(tracker), "/system/console", new CrossSiteRequestCheck(null));

        HttpServletRequest request = Mockito.mock(HttpServletRequest.class);
        HttpServletResponse response = Mockito.mock(HttpServletResponse.class);
        Mockito.when(request.getContextPath()).thenReturn("/ctx/path/system/console");
        Mockito.when(request.getServletPath()).thenReturn("/bin/servlet");


        ctx.handleSecurity(request, response);

        ArgumentCaptor<HttpServletRequest> authenticationRequest = ArgumentCaptor.forClass(HttpServletRequest.class);
        ArgumentCaptor<HttpServletResponse> authenticationResponse = ArgumentCaptor.forClass(HttpServletResponse.class);
        Mockito.verify(provider, Mockito.times(1)).authenticate(authenticationRequest.capture(), authenticationResponse.capture());

        assertEquals("/ctx/path", authenticationRequest.getValue().getContextPath());
        assertEquals("/system/console", authenticationRequest.getValue().getServletPath());
        assertEquals("/bin/servlet", authenticationRequest.getValue().getPathInfo());
        assertEquals(response, authenticationResponse.getValue());
    }

    @Test
    public void testCrossSiteRequest() throws Exception {
        final Bundle bundle = Mockito.mock(Bundle.class);
        final SecurityProvider provider = Mockito.mock(SecurityProvider.class);
        final ServiceTracker<SecurityProvider, SecurityProvider> tracker = Mockito.mock(ServiceTracker.class);
        Mockito.when(tracker.getService()).thenReturn(provider);

        final OsgiManagerHttpContext ctx = new OsgiManagerHttpContext(bundle, new AtomicReference<>(tracker), "/system/console",
                new CrossSiteRequestCheck(new String[] { "https://admin.example.org" }));

        final HttpServletRequest request = Mockito.mock(HttpServletRequest.class);
        Mockito.when(request.getContextPath()).thenReturn("/system/console");
        Mockito.when(request.getServletPath()).thenReturn("/bundles");
        Mockito.when(request.getMethod()).thenReturn("POST");
        Mockito.when(request.getHeader("Sec-Fetch-Site")).thenReturn("cross-site");

        // not authenticated, the security provider sends the response
        final HttpServletResponse response = Mockito.mock(HttpServletResponse.class);
        assertFalse(ctx.handleSecurity(request, response));
        Mockito.verify(provider).authenticate(Mockito.any(), Mockito.eq(response));
        Mockito.verifyNoInteractions(response);

        // authenticated, but from another site
        Mockito.when(provider.authenticate(Mockito.any(), Mockito.any())).thenReturn("admin");
        assertFalse(ctx.handleSecurity(request, response));
        Mockito.verify(response).sendError(Mockito.eq(HttpServletResponse.SC_FORBIDDEN), Mockito.anyString());

        // from an allowed site
        Mockito.when(request.getHeader("Origin")).thenReturn("https://admin.example.org");
        assertTrue(ctx.handleSecurity(request, response));

        // from the web console
        Mockito.when(request.getHeader("Origin")).thenReturn("https://console.example.org");
        Mockito.when(request.getHeader("Sec-Fetch-Site")).thenReturn("same-origin");
        assertTrue(ctx.handleSecurity(request, response));

        Mockito.verifyNoMoreInteractions(response);
    }
}
