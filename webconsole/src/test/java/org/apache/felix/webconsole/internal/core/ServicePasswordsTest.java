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
package org.apache.felix.webconsole.internal.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Arrays;
import java.util.Hashtable;
import java.util.Map;
import java.util.TreeMap;

import org.apache.felix.inventory.Format;
import org.apache.felix.webconsole.internal.AbstractConfigurationPrinter;
import org.apache.felix.webconsole.internal.configuration.ConfigurationAdminConfigurationPrinter;
import org.apache.felix.webconsole.internal.servlet.OsgiManager;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.Version;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.metatype.AttributeDefinition;
import org.osgi.service.metatype.MetaTypeInformation;
import org.osgi.service.metatype.MetaTypeService;
import org.osgi.service.metatype.ObjectClassDefinition;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** The passwords of a configuration in the report "Services" and on the page "Services" */
public class ServicePasswordsTest {

    private final BundleContext bundleContext = mock(BundleContext.class);
    private final MetaTypeInformation metatype = mock(MetaTypeInformation.class);
    private final Map<String, Object> properties = new TreeMap<>();

    @Before
    public void setUp() throws Exception {
        final Bundle console = bundle("console");
        when(bundleContext.getBundle()).thenReturn(console);
        when(bundleContext.getBundle(anyString())).thenReturn(console);
        when(bundleContext.getBundle(0)).thenReturn(console);
        // registers the service and has the metatype
        final Bundle bundle = bundle("demo");

        final ServiceReference<?> service = mock(ServiceReference.class);
        when(service.getBundle()).thenReturn(bundle);
        when(service.getPropertyKeys()).thenAnswer(invocation -> properties.keySet().toArray(new String[0]));
        when(service.getProperty(anyString())).thenAnswer(invocation -> properties.get(invocation.getArgument(0)));
        when(bundleContext.getAllServiceReferences(any(), any())).thenReturn(new ServiceReference<?>[] { service });

        final ServiceReference<?> reference = mock(ServiceReference.class);
        final MetaTypeService metaTypeService = mock(MetaTypeService.class);
        when(bundleContext.getServiceReference(MetaTypeService.class.getName())).thenAnswer(invocation -> reference);
        when(bundleContext.getService(reference)).thenAnswer(invocation -> metaTypeService);
        when(metaTypeService.getMetaTypeInformation(bundle)).thenReturn(metatype);
        when(metatype.getObjectClassDefinition(any(), any())).thenThrow(new IllegalArgumentException());

        final AttributeDefinition[] definitions = { attribute("secret", AttributeDefinition.PASSWORD),
                attribute(".secret", AttributeDefinition.PASSWORD), attribute("url", AttributeDefinition.STRING) };
        final ObjectClassDefinition ocd = mock(ObjectClassDefinition.class);
        when(ocd.getAttributeDefinitions(ObjectClassDefinition.ALL)).thenReturn(definitions);
        doReturn(ocd).when(metatype).getObjectClassDefinition("demo", null);

        properties.put(Constants.SERVICE_ID, 5L);
        properties.put(Constants.OBJECTCLASS, new String[] { "demo.Api" });
        properties.put("secret", "s3cret");
        properties.put("url", "http://localhost");
    }

    @After
    public void tearDown() {
        OsgiManager.ENABLE_SECRET_HEURISTICS = OsgiManager.DEFAULT_ENABLE_SECRET_HEURISTIC;
    }

    @Test
    public void testDeclaredAsPassword() throws Exception {
        properties.put(Constants.SERVICE_PID, "demo");
        assertSecretHidden(true);
        // once for the report and once for the page
        verify(bundleContext, times(2)).ungetService(any());
    }

    @Test
    public void testSeveralPids() throws Exception {
        properties.put(Constants.SERVICE_PID, new String[] { "other", "demo" });
        assertSecretHidden(true);
        properties.put(Constants.SERVICE_PID, Arrays.asList("demo", "other"));
        assertSecretHidden(true);
    }

    @Test
    public void testFactoryPid() throws Exception {
        properties.put(Constants.SERVICE_PID, "demo~one");
        assertSecretHidden(false);
        properties.put("service.factoryPid", "demo");
        assertSecretHidden(true);
    }

    @Test
    public void testComponentWithoutConfiguration() throws Exception {
        properties.put("component.name", "demo");
        assertSecretHidden(true);
    }

    @Test
    public void testNameWithLeadingDot() throws Exception {
        properties.put(Constants.SERVICE_PID, "demo");
        properties.put(".secret", "s3cret");
        assertSecretHidden(true);
    }

    @Test
    public void testNameWithOtherCapitals() throws Exception {
        properties.put(Constants.SERVICE_PID, "demo");
        properties.put("Secret", properties.remove("secret"));
        assertSecretHidden(true);
    }

    @Test
    public void testWithoutPid() throws Exception {
        assertSecretHidden(false);
        verify(bundleContext, never()).getServiceReference(MetaTypeService.class.getName());
    }

    @Test
    public void testNotDeclaredAsPassword() throws Exception {
        assertSecretHidden(false);
        properties.put(Constants.SERVICE_PID, "other");
        assertSecretHidden(false);
        properties.put("my.Password", "visible");
        properties.put("list", new int[] { 1, 2 });
        final String text = printReport();
        assertTrue(text, text.contains("    list: [1, 2]\n    my.Password: visible\n    secret: s3cret\n    url: http://localhost\n"));
    }

    @Test
    public void testSecretHeuristic() throws Exception {
        properties.put("my.Password", "s3cret2");
        assertTrue(printReport().contains("my.Password: s3cret2"));
        OsgiManager.ENABLE_SECRET_HEURISTICS = true;
        assertTrue(printReport().contains("my.Password: ********"));
        assertFalse(renderPage().contains("s3cret2"));
    }

    @Test
    public void testWithoutMetatypeService() throws Exception {
        properties.put(Constants.SERVICE_PID, "demo");
        when(bundleContext.getServiceReference(MetaTypeService.class.getName())).thenReturn(null);
        assertSecretHidden(false);
    }

    @Test
    public void testFailingMetatypeProvider() throws Exception {
        properties.put(Constants.SERVICE_PID, "demo");
        doThrow(new IllegalStateException()).when(metatype).getObjectClassDefinition("demo", null);
        assertFalse(printReport().contains("s3cret"));
        assertThrows(IllegalStateException.class, this::renderPage);
    }

    @Test
    public void testConfigurationsReport() throws Exception {
        final Configuration configuration = mock(Configuration.class);
        when(configuration.getPid()).thenReturn("demo");
        when(configuration.getProperties()).thenReturn(new Hashtable<>(properties));
        final ConfigurationAdmin configurationAdmin = mock(ConfigurationAdmin.class);
        when(configurationAdmin.listConfigurations(null)).thenReturn(new Configuration[] { configuration });
        final ServiceReference<ConfigurationAdmin> reference = mock(ServiceReference.class);
        when(bundleContext.getServiceReference(ConfigurationAdmin.class)).thenReturn(reference);
        when(bundleContext.getService(reference)).thenReturn(configurationAdmin);
        final ServiceReference<?>[] services = bundleContext.getAllServiceReferences(null, null);
        final Bundle[] bundles = { bundleContext.getBundle(), services[0].getBundle() };
        when(bundleContext.getBundles()).thenReturn(bundles);

        final String text = print(new ConfigurationAdminConfigurationPrinter());
        assertTrue(text, text.contains("secret = ********"));
        assertTrue(text, text.contains("url = http://localhost"));
    }

    private Bundle bundle(final String name) {
        final Bundle bundle = mock(Bundle.class);
        when(bundle.getSymbolicName()).thenReturn(name);
        when(bundle.getVersion()).thenReturn(Version.emptyVersion);
        when(bundle.getHeaders()).thenReturn(new Hashtable<>());
        when(bundle.getHeaders(any())).thenReturn(new Hashtable<>());
        when(bundle.getBundleContext()).thenReturn(bundleContext);
        return bundle;
    }

    private static AttributeDefinition attribute(final String id, final int type) {
        final AttributeDefinition definition = mock(AttributeDefinition.class);
        when(definition.getID()).thenReturn(id);
        when(definition.getType()).thenReturn(type);
        return definition;
    }

    private void assertSecretHidden(final boolean hidden) throws Exception {
        for (final String output : new String[] { printReport(), renderPage() }) {
            assertEquals(output, !hidden, output.contains("s3cret"));
            assertEquals(output, hidden, output.contains("********"));
            assertTrue(output, output.contains("http://localhost"));
        }
    }

    private String printReport() {
        return print(new ServicesConfigurationPrinter());
    }

    private String print(final AbstractConfigurationPrinter printer) {
        printer.activate(bundleContext);
        final StringWriter out = new StringWriter();
        final PrintWriter writer = new PrintWriter(out);
        printer.print(writer, Format.TEXT, true);
        writer.flush();
        return out.toString().replace(System.lineSeparator(), "\n");
    }

    private String renderPage() throws Exception {
        final ServicesServlet servlet = new ServicesServlet() {
            @Override
            public BundleContext getBundleContext() {
                return ServicePasswordsTest.this.bundleContext;
            }
        };
        final HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getPathInfo()).thenReturn("/services/5.json");
        final HttpServletResponse response = mock(HttpServletResponse.class);
        final StringWriter out = new StringWriter();
        when(response.getWriter()).thenReturn(new PrintWriter(out));
        servlet.doGet(request, response);
        return out.toString().replace("\\/", "/");
    }
}
