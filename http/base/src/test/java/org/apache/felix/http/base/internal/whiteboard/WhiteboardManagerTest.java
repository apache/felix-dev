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
package org.apache.felix.http.base.internal.whiteboard;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.Hashtable;
import java.util.List;

import org.apache.felix.http.base.internal.HttpConfig;
import org.apache.felix.http.base.internal.registry.HandlerRegistry;
import org.apache.felix.http.base.internal.service.HttpServiceFactory;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.FrameworkUtil;
import org.osgi.framework.ServiceObjects;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.servlet.context.ServletContextHelper;
import org.osgi.service.servlet.runtime.dto.DTOConstants;
import org.osgi.service.servlet.runtime.dto.FailedServletDTO;
import org.osgi.service.servlet.whiteboard.HttpWhiteboardConstants;

import jakarta.servlet.Servlet;
import jakarta.servlet.ServletContext;

/**
 * A whiteboard service can be unregistered, and its bundle stopped, at any time:
 * also after the service has been read and before it is matched against the
 * servlet contexts. That must not end the start of the whiteboard.
 */
public class WhiteboardManagerTest
{
    private static final String CONTEXT_NAME = "test";

    private BundleContext httpContext;

    private WhiteboardManager manager;

    @SuppressWarnings("unchecked")
    @Before public void setup() throws Exception
    {
        final Bundle httpBundle = mock(Bundle.class);
        this.httpContext = mock(BundleContext.class);
        when(httpBundle.getBundleContext()).thenReturn(this.httpContext);
        when(this.httpContext.getBundle()).thenReturn(httpBundle);
        when(this.httpContext.createFilter(anyString())).thenAnswer(i -> FrameworkUtil.createFilter(i.getArgument(0)));
        when(this.httpContext.registerService(any(Class.class), any(Object.class), any()))
            .thenReturn(mock(ServiceRegistration.class));

        final HandlerRegistry registry = new HandlerRegistry(new HttpConfig());
        registry.init();
        this.manager = new WhiteboardManager(this.httpContext, mock(HttpServiceFactory.class), registry);
    }

    /** The context of the servlets: a service of its own, so its visibility is checked. */
    @SuppressWarnings("unchecked")
    private ServiceReference<ServletContextHelper> contextHelper()
    {
        final ServiceReference<ServletContextHelper> ref = mock(ServiceReference.class);
        properties(ref, 1L, HttpWhiteboardConstants.HTTP_WHITEBOARD_CONTEXT_NAME, CONTEXT_NAME,
                HttpWhiteboardConstants.HTTP_WHITEBOARD_CONTEXT_PATH, "/test");
        final ServiceObjects<ServletContextHelper> objects = mock(ServiceObjects.class);
        when(objects.getService()).thenReturn(mock(ServletContextHelper.class));
        when(this.httpContext.getServiceObjects(ref)).thenReturn(objects);
        return ref;
    }

    @SuppressWarnings("unchecked")
    private ServiceReference<Servlet> servlet(final long id)
    {
        final ServiceReference<Servlet> ref = mock(ServiceReference.class);
        properties(ref, id, HttpWhiteboardConstants.HTTP_WHITEBOARD_SERVLET_PATTERN, "/servlet" + id,
                HttpWhiteboardConstants.HTTP_WHITEBOARD_CONTEXT_SELECT,
                "(" + HttpWhiteboardConstants.HTTP_WHITEBOARD_CONTEXT_NAME + "=" + CONTEXT_NAME + ")");
        return ref;
    }

    private static void properties(final ServiceReference<?> ref, final long id, final String... properties)
    {
        final Hashtable<String, Object> all = new Hashtable<>();
        all.put(Constants.SERVICE_ID, id);
        for(int i = 0; i < properties.length; i += 2)
        {
            all.put(properties[i], properties[i + 1]);
        }
        when(ref.getPropertyKeys()).thenReturn(all.keySet().toArray(new String[0]));
        when(ref.getProperty(anyString())).thenAnswer(i -> all.get(i.getArgument(0)));
    }

    /** Starts the whiteboard with the context and the given servlet already registered. */
    private void startWith(final ServiceReference<Servlet> servlet) throws Exception
    {
        final ServiceReference<ServletContextHelper> context = contextHelper();
        when(this.httpContext.getServiceReferences(isNull(String.class), trackerFilter(ServletContextHelper.class)))
            .thenReturn(new ServiceReference<?>[] {context});
        when(this.httpContext.getServiceReferences(isNull(String.class), trackerFilter(Servlet.class)))
            .thenReturn(new ServiceReference<?>[] {servlet});

        final ServletContext webContext = mock(ServletContext.class);
        when(webContext.getAttributeNames()).thenReturn(Collections.emptyEnumeration());
        when(webContext.getInitParameterNames()).thenReturn(Collections.emptyEnumeration());
        this.manager.start(webContext, new Hashtable<>());
    }

    private static String trackerFilter(final Class<?> type)
    {
        return argThat(f -> f != null && f.contains("=" + type.getName() + ")"));
    }

    /** The servlet is known, and to be removed by its tracker, but in no context. */
    private void assertNoMatchingContext(final long id)
    {
        final List<FailedServletDTO> failed = this.manager.getRuntimeInfo().getFailedDTOHolder().failedServletDTOs;
        assertEquals(1, failed.size());
        assertEquals(id, failed.get(0).serviceId);
        assertEquals(DTOConstants.FAILURE_REASON_NO_SERVLET_CONTEXT_MATCHING, failed.get(0).failureReason);
    }

    /** A bundle context as long as the bundle is active: filters can be created with it. */
    private static BundleContext activeContext() throws Exception
    {
        final BundleContext context = mock(BundleContext.class);
        when(context.createFilter(anyString())).thenAnswer(i -> FrameworkUtil.createFilter(i.getArgument(0)));
        return context;
    }

    @Test public void testStartWithServletUnregisteredMeanwhile() throws Exception
    {
        final Bundle bundle = mock(Bundle.class);
        final BundleContext context = activeContext();
        when(bundle.getBundleContext()).thenReturn(context);
        final ServiceReference<Servlet> servlet = servlet(2L);
        // registered when the whiteboard reads the service, and no longer after that
        when(servlet.getBundle()).thenReturn(bundle, (Bundle) null);

        startWith(servlet);

        assertNoMatchingContext(2L);
    }

    @Test public void testStartWithBundleStoppedMeanwhile() throws Exception
    {
        final Bundle bundle = mock(Bundle.class);
        final BundleContext context = activeContext();
        when(bundle.getBundleContext()).thenReturn(context, (BundleContext) null);
        final ServiceReference<Servlet> servlet = servlet(2L);
        when(servlet.getBundle()).thenReturn(bundle);

        startWith(servlet);

        assertNoMatchingContext(2L);
    }

    @Test public void testStartWithBundleStoppedDuringLookup() throws Exception
    {
        final Bundle bundle = mock(Bundle.class);
        final BundleContext context = activeContext();
        when(bundle.getBundleContext()).thenReturn(context);
        when(context.getServiceReferences(anyString(), anyString())).thenThrow(new IllegalStateException());
        final ServiceReference<Servlet> servlet = servlet(2L);
        when(servlet.getBundle()).thenReturn(bundle);

        startWith(servlet);

        assertNoMatchingContext(2L);
    }
}
