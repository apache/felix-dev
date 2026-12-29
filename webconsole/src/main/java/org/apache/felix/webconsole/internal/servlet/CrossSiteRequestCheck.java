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
package org.apache.felix.webconsole.internal.servlet;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Detects requests which a web browser sends to the web console on behalf of
 * another web site (cross-site request forgery).
 * <p>
 * The check only uses the headers {@code Sec-Fetch-Site} and {@code Origin}.
 * Browsers add them to every request which can change something and web pages
 * can not modify them. Clients which are not browsers do not send these headers
 * and are not affected.
 */
final class CrossSiteRequestCheck {

    static final String HEADER_SEC_FETCH_SITE = "Sec-Fetch-Site";

    static final String HEADER_ORIGIN = "Origin";

    static final String HEADER_HOST = "Host";

    /** Value to allow requests from all sites */
    static final String ALLOW_ALL = "*";

    private final Set<String> allowedOrigins = new HashSet<>();

    /**
     * @param allowedOrigins Additional origins to accept requests from, may be {@code null}
     */
    CrossSiteRequestCheck(final String[] allowedOrigins) {
        if (allowedOrigins != null) {
            for (final String origin : allowedOrigins) {
                final String value = origin.trim();
                if (!value.isEmpty()) {
                    this.allowedOrigins.add(normalize(value));
                }
            }
        }
    }

    /**
     * Check whether the request can be processed.
     *
     * @param request The request
     * @return {@code false} if the request might change something and has been sent by another site
     */
    boolean isAllowed(final HttpServletRequest request) {
        if (isSafeMethod(request.getMethod()) || this.allowedOrigins.contains(ALLOW_ALL)) {
            return true;
        }

        final String origin = request.getHeader(HEADER_ORIGIN);
        if (origin != null && this.allowedOrigins.contains(normalize(origin))) {
            return true;
        }

        // this is the most reliable information, but browsers only send it with https and to localhost
        final String fetchSite = request.getHeader(HEADER_SEC_FETCH_SITE);
        if (fetchSite != null) {
            return "same-origin".equals(fetchSite) || "none".equals(fetchSite);
        }

        // without an origin this is not a request from a browser
        return origin == null || isSameHost(origin, request);
    }

    private static boolean isSafeMethod(final String method) {
        return "GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method);
    }

    private static String normalize(final String origin) {
        final String value = origin.toLowerCase(Locale.ROOT);
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    /**
     * Compare the host and the port of the origin with the ones the request has been sent to.
     * The scheme is ignored, it is not known if a proxy in front of the web console handles https.
     */
    private static boolean isSameHost(final String origin, final HttpServletRequest request) {
        final URI uri;
        try {
            uri = new URI(origin);
        } catch (final URISyntaxException e) {
            return false;
        }
        // this is the case for "null", for example sent for a sandboxed frame
        if (uri.getHost() == null) {
            return false;
        }
        if (uri.getRawAuthority().equalsIgnoreCase(request.getHeader(HEADER_HOST))) {
            return true;
        }

        // the servlet container might know the original host if there is a proxy
        int port = uri.getPort();
        if (port == -1) {
            port = "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
        }
        return uri.getHost().equalsIgnoreCase(request.getServerName()) && port == request.getServerPort();
    }
}
