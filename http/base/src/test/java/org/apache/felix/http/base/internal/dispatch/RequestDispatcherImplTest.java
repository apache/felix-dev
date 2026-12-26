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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.PrintWriter;

import org.apache.felix.http.base.internal.context.ExtServletContext;
import org.apache.felix.http.base.internal.handler.FilterHandler;
import org.apache.felix.http.base.internal.handler.ServletHandler;
import org.apache.felix.http.base.internal.registry.PerContextHandlerRegistry;
import org.apache.felix.http.base.internal.registry.ServletResolution;
import org.apache.felix.http.base.internal.runtime.ServletInfo;
import org.junit.Before;
import org.junit.Test;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class RequestDispatcherImplTest
{
    private ServletHandler servletHandler;

    private HttpServletRequest request;

    private HttpServletResponse response;

    private PrintWriter writer;

    private RequestDispatcherImpl requestDispatcher;

    @Before
    public void setUp() throws Exception
    {
        servletHandler = mock(ServletHandler.class);
        when(servletHandler.getServletInfo()).thenReturn(mock(ServletInfo.class));
        final ExtServletContext context = mock(ExtServletContext.class);
        when(context.handleSecurity(any(HttpServletRequest.class), any(HttpServletResponse.class))).thenReturn(true);
        when(servletHandler.getContext()).thenReturn(context);

        final PerContextHandlerRegistry registry = mock(PerContextHandlerRegistry.class);
        when(registry.getFilterHandlers(any(), any(DispatcherType.class), anyString())).thenReturn(new FilterHandler[0]);

        final ServletResolution resolution = new ServletResolution();
        resolution.handler = servletHandler;
        resolution.handlerRegistry = registry;

        requestDispatcher = new RequestDispatcherImpl(resolution,
                new RequestInfo("/target", null, null, "/target", "test", "/target", null, null, false));

        request = mock(HttpServletRequest.class);
        response = mock(HttpServletResponse.class);
        writer = mock(PrintWriter.class);
        when(response.getWriter()).thenReturn(writer);
    }

    @Test
    public void successfulForwardCompletesResponse() throws Exception
    {
        requestDispatcher.forward(request, response);

        verify(response).flushBuffer();
        verify(writer).close();
    }

    @Test
    public void failedForwardLeavesResponseOpen() throws Exception
    {
        final IOException failure = new IOException("failure");
        doThrow(failure).when(servletHandler).handle(any(ServletRequest.class), any(ServletResponse.class));

        assertSame(failure, assertThrows(IOException.class, () -> requestDispatcher.forward(request, response)));
        verify(response, never()).flushBuffer();
        verify(writer, never()).close();
    }
}
