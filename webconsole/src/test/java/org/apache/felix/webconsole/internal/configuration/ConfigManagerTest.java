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
package org.apache.felix.webconsole.internal.configuration;

import org.junit.Test;
import org.mockito.Mockito;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class ConfigManagerTest {

    private static HttpServletResponse get(final String action) throws Exception {
        final HttpServletRequest request = Mockito.mock(HttpServletRequest.class);
        Mockito.when(request.getParameter("post")).thenReturn("true");
        Mockito.when(request.getParameter(action)).thenReturn("true");
        final HttpServletResponse response = Mockito.mock(HttpServletResponse.class);

        final ConfigManager manager = Mockito.spy(new ConfigManager());
        Mockito.doNothing().when(manager).doPost(request, response);
        manager.doGet(request, response);
        Mockito.verify(manager, Mockito.times(ConfigManager.ACTION_CREATE.equals(action) ? 1 : 0)).doPost(request, response);

        return response;
    }

    @Test
    public void testGetDoesNotChangeConfiguration() throws Exception {
        Mockito.verify(get(ConfigManager.ACTION_APPLY)).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        Mockito.verify(get(ConfigManager.ACTION_UNBIND)).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        // used by the user interface to get the form
        Mockito.verifyNoInteractions(get(ConfigManager.ACTION_CREATE));
    }
}
