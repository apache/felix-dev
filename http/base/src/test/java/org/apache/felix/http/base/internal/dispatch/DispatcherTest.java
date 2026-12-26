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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;

import org.apache.felix.http.base.internal.context.ExtServletContext;
import org.apache.felix.http.base.internal.handler.FilterHandler;
import org.apache.felix.http.base.internal.handler.ServletHandler;
import org.apache.felix.http.base.internal.registry.HandlerRegistry;
import org.apache.felix.http.base.internal.registry.PathResolution;
import org.apache.felix.http.base.internal.runtime.ServletInfo;
import org.apache.felix.http.base.internal.whiteboard.WhiteboardManager;
import org.apache.felix.http.jakartawrappers.ServletExceptionWrapper;
import org.junit.Before;
import org.junit.Test;
import org.osgi.service.servlet.whiteboard.Preprocessor;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class DispatcherTest
{
    private ServletHandler servletHandler;

    private HttpServletRequest request;

    private HttpServletResponse response;

    private Dispatcher dispatcher;

    @Before
    public void setUp() throws Exception
    {
        final ServletInfo servletInfo = mock(ServletInfo.class);
        servletHandler = mock(ServletHandler.class);
        when(servletHandler.getServletInfo()).thenReturn(servletInfo);
        final ExtServletContext context = mock(ExtServletContext.class);
        when(context.handleSecurity(any(), any())).thenReturn(true);
        when(servletHandler.getContext()).thenReturn(context);
        when(servletHandler.getName()).thenReturn("test");

        final PathResolution resolution = new PathResolution();
        resolution.handler = servletHandler;
        resolution.servletPath = "/test";
        resolution.requestURI = "/test";

        final HandlerRegistry registry = mock(HandlerRegistry.class);
        when(registry.resolveServlet(anyString())).thenReturn(resolution);
        when(registry.getFilters(any(), any(), anyString())).thenReturn(new FilterHandler[0]);

        // no preprocessors registered: the whiteboard manager invokes the dispatching directly
        final WhiteboardManager whiteboardManager = mock(WhiteboardManager.class);
        doAnswer(inv -> {
            inv.<Preprocessor>getArgument(2).doFilter(inv.getArgument(0), inv.getArgument(1), null);
            return null;
        }).when(whiteboardManager).invokePreprocessors(any(), any(), any());

        dispatcher = new Dispatcher(registry);
        dispatcher.setWhiteboardManager(whiteboardManager);

        request = mock(HttpServletRequest.class);
        when(request.getServletPath()).thenReturn("/test");
        when(request.getRequestURI()).thenReturn("/test");
        when(request.getDispatcherType()).thenReturn(DispatcherType.REQUEST);
        response = mock(HttpServletResponse.class);
    }

    @Test
    public void exceptionBeforeResponseIsCommittedSendsError() throws Exception
    {
        when(response.isCommitted()).thenReturn(false);
        doThrow(new IOException("failure")).when(servletHandler).handle(any(ServletRequest.class), any(ServletResponse.class));

        dispatcher.dispatch(request, response);

        verify(response).sendError(500, null);
    }

    @Test
    public void wrappedServletExceptionBeforeResponseIsCommittedIsUnwrapped() throws Exception
    {
        final javax.servlet.ServletException original = new javax.servlet.ServletException("failure");
        when(response.isCommitted()).thenReturn(false);
        doThrow(new ServletExceptionWrapper(original)).when(servletHandler).handle(any(ServletRequest.class), any(ServletResponse.class));

        dispatcher.dispatch(request, response);

        verify(request).setAttribute(RequestDispatcher.ERROR_EXCEPTION, original);
        verify(request).setAttribute(RequestDispatcher.ERROR_EXCEPTION_TYPE, javax.servlet.ServletException.class);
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
        doThrow(failure).when(servletHandler).handle(any(ServletRequest.class), any(ServletResponse.class));

        final Exception thrown = assertThrows(Exception.class, () -> dispatcher.dispatch(request, response));

        assertSame(failure, thrown);
        verify(response, never()).sendError(anyInt(), any());
    }
}
