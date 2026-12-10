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
package org.apache.felix.http.base.internal.dispatch;

import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.Collections;

import javax.servlet.DispatcherType;
import javax.servlet.Servlet;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.apache.felix.http.base.internal.HttpConfig;
import org.apache.felix.http.base.internal.context.ExtServletContext;
import org.apache.felix.http.base.internal.handler.HttpServiceServletHandler;
import org.apache.felix.http.base.internal.registry.HandlerRegistry;
import org.apache.felix.http.base.internal.runtime.ServletInfo;
import org.apache.felix.http.base.internal.service.HttpServiceFactory;
import org.apache.felix.http.base.internal.whiteboard.WhiteboardManager;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.BundleContext;

public class DispatcherTest
{
    private Servlet servlet;

    private HandlerRegistry registry;

    private HttpServletRequest request;

    private HttpServletResponse response;

    private Dispatcher dispatcher;

    @Before
    public void setUp() throws Exception
    {
        final ExtServletContext context = mock(ExtServletContext.class);
        when(context.handleSecurity(any(), any())).thenReturn(true);

        servlet = mock(Servlet.class);
        registry = new HandlerRegistry(new HttpConfig());
        registry.init();
        registry.getRegistry(HttpServiceFactory.HTTP_SERVICE_CONTEXT_SERVICE_ID).registerServlet(
                new HttpServiceServletHandler(context, new ServletInfo("test", "/test", Collections.<String, String> emptyMap()), servlet));

        dispatcher = new Dispatcher(registry);
        // no preprocessors are registered, so the whiteboard manager dispatches directly
        dispatcher.setWhiteboardManager(new WhiteboardManager(mock(BundleContext.class), null, registry));

        request = mock(HttpServletRequest.class);
        when(request.getServletPath()).thenReturn("/test");
        when(request.getRequestURI()).thenReturn("/test");
        when(request.getDispatcherType()).thenReturn(DispatcherType.REQUEST);
        response = mock(HttpServletResponse.class);
    }

    @After
    public void tearDown()
    {
        registry.shutdown();
    }

    @Test
    public void exceptionBeforeResponseIsCommittedSendsError() throws Exception
    {
        when(response.isCommitted()).thenReturn(false);
        doThrow(new IOException("failure")).when(servlet).service(any(ServletRequest.class), any(ServletResponse.class));

        dispatcher.dispatch(request, response);

        verify(response).sendError(500, null);
    }

    @Test
    public void ioExceptionAfterResponseIsCommittedIsPropagated() throws Exception
    {
        assertPropagatedWhenCommitted(new IOException("failure"));
    }

    @Test
    public void servletExceptionAfterResponseIsCommittedIsPropagated() throws Exception
    {
        assertPropagatedWhenCommitted(new ServletException("failure"));
    }

    @Test
    public void runtimeExceptionAfterResponseIsCommittedIsPropagated() throws Exception
    {
        assertPropagatedWhenCommitted(new IllegalStateException("failure"));
    }

    /**
     * Once the response is committed, the error can no longer be reported with a status code. The
     * exception must reach the container, so that it aborts the response instead of completing it
     * normally, and the client can detect that the response is incomplete.
     */
    private void assertPropagatedWhenCommitted(final Exception failure) throws Exception
    {
        when(response.isCommitted()).thenReturn(true);
        doThrow(failure).when(servlet).service(any(ServletRequest.class), any(ServletResponse.class));

        final Exception thrown = assertThrows(Exception.class, () -> dispatcher.dispatch(request, response));

        assertSame(failure, thrown);
        verify(response, never()).sendError(anyInt(), any());
    }
}
