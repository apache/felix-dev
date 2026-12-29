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

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.mockito.Mockito;

import jakarta.servlet.http.HttpServletRequest;

public class CrossSiteRequestCheckTest {

    private static final String HOST = "console.example.com:8443";

    private static HttpServletRequest request(final String method, final String fetchSite, final String origin,
            final String host) {
        final HttpServletRequest request = Mockito.mock(HttpServletRequest.class);
        Mockito.when(request.getMethod()).thenReturn(method);
        Mockito.when(request.getHeader(CrossSiteRequestCheck.HEADER_SEC_FETCH_SITE)).thenReturn(fetchSite);
        Mockito.when(request.getHeader(CrossSiteRequestCheck.HEADER_ORIGIN)).thenReturn(origin);
        Mockito.when(request.getHeader(CrossSiteRequestCheck.HEADER_HOST)).thenReturn(host);
        Mockito.when(request.getServerName()).thenReturn("internal");
        Mockito.when(request.getServerPort()).thenReturn(8080);
        return request;
    }

    private static void check(final boolean expected, final String method, final String fetchSite, final String origin,
            final String... allowedOrigins) {
        assertEquals(method + " " + fetchSite + " " + origin, expected,
                new CrossSiteRequestCheck(allowedOrigins).isAllowed(request(method, fetchSite, origin, HOST)));
    }

    @Test
    public void testReadingIsAlwaysAllowed() {
        for (final String method : new String[] { "GET", "HEAD", "OPTIONS" }) {
            check(true, method, "cross-site", "https://evil.example.org");
        }
    }

    @Test
    public void testFetchMetadata() {
        for (final String method : new String[] { "POST", "PUT", "DELETE", "PATCH" }) {
            check(true, method, "same-origin", "https://" + HOST);
            check(true, method, "none", null);
            check(false, method, "same-site", "https://other.example.com");
            check(false, method, "cross-site", "https://evil.example.org");
            check(false, method, "cross-site", "null");
            check(false, method, "cross-site", null);
        }
        // the proxy changed the host
        check(true, "POST", "same-origin", "https://public.example.com");
    }

    @Test
    public void testOrigin() {
        check(true, "POST", null, "https://" + HOST);
        // the proxy handles https
        check(true, "POST", null, "http://" + HOST);
        check(true, "POST", null, "https://Console.Example.com:8443");
        check(false, "POST", null, "https://console.example.com");
        check(false, "POST", null, "https://console.example.com:8080");
        check(false, "POST", null, "https://evil.example.org");
        check(false, "POST", null, "null");
        check(false, "POST", null, "");
        check(false, "POST", null, "https://");
        check(false, "POST", null, "https://evil.example.org#" + HOST);
        check(false, "POST", null, "not an origin");
    }

    @Test
    public void testServerNameOfContainer() {
        check(true, "POST", null, "http://internal:8080");
        check(false, "POST", null, "http://internal");
        check(false, "POST", null, "http://internal:8081");

        final HttpServletRequest request = request("POST", null, "https://console.example.com", null);
        Mockito.when(request.getServerName()).thenReturn("console.example.com");
        Mockito.when(request.getServerPort()).thenReturn(443);
        assertEquals(true, new CrossSiteRequestCheck(null).isAllowed(request));
        Mockito.when(request.getServerPort()).thenReturn(80);
        assertEquals(false, new CrossSiteRequestCheck(null).isAllowed(request));
    }

    @Test
    public void testOtherClients() {
        check(true, "POST", null, null);
        check(true, "PUT", null, null);
        check(true, "DELETE", null, null);
    }

    @Test
    public void testAllowedOrigins() {
        final String[] allowed = { " https://admin.example.org/ ", "", "http://localhost:3000" };
        check(true, "POST", "cross-site", "https://admin.example.org", allowed);
        check(true, "POST", null, "https://admin.example.org", allowed);
        check(true, "POST", null, "http://localhost:3000", allowed);
        check(false, "POST", "cross-site", "http://admin.example.org", allowed);
        check(false, "POST", "cross-site", "https://admin.example.org.evil.org", allowed);
        check(false, "POST", "cross-site", "null", allowed);
        check(true, "POST", "cross-site", "https://evil.example.org", "*");
        check(true, "POST", "cross-site", "null", "*");
    }
}
