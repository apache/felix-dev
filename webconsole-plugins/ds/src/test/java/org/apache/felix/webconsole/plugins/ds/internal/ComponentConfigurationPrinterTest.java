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
package org.apache.felix.webconsole.plugins.ds.internal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.felix.inventory.Format;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.dto.BundleDTO;
import org.osgi.service.component.runtime.ServiceComponentRuntime;
import org.osgi.service.component.runtime.dto.ComponentConfigurationDTO;
import org.osgi.service.component.runtime.dto.ComponentDescriptionDTO;
import org.osgi.service.component.runtime.dto.ReferenceDTO;
import org.osgi.service.component.runtime.dto.SatisfiedReferenceDTO;
import org.osgi.service.metatype.AttributeDefinition;
import org.osgi.service.metatype.MetaTypeInformation;
import org.osgi.service.metatype.MetaTypeService;
import org.osgi.service.metatype.ObjectClassDefinition;

public class ComponentConfigurationPrinterTest {

    private static final String METATYPE = "org.osgi.service.metatype.MetaTypeService";

    private final BundleContext bundleContext = mock(BundleContext.class);
    private final ServiceComponentRuntime runtime = mock(ServiceComponentRuntime.class);
    private final MetaTypeInformation metatype = mock(MetaTypeInformation.class);
    private final ComponentDescriptionDTO description = new ComponentDescriptionDTO();
    private final Map<String, Object> properties = new HashMap<>();
    private final List<AttributeDefinition> definitions = new ArrayList<>();

    @Before
    public void setUp() throws Exception {
        final Bundle provider = mock(Bundle.class);
        final Bundle systemBundle = mock(Bundle.class);
        when(bundleContext.getBundle(0)).thenReturn(systemBundle);
        when(systemBundle.getBundleContext()).thenReturn(bundleContext);
        when(bundleContext.getBundle(7)).thenReturn(provider);

        final ServiceReference<?> reference = mock(ServiceReference.class);
        final MetaTypeService service = mock(MetaTypeService.class);
        when(bundleContext.getServiceReferences(METATYPE, null)).thenReturn(new ServiceReference<?>[] { reference });
        when(bundleContext.getService(reference)).thenAnswer(invocation -> service);
        when(service.getMetaTypeInformation(provider)).thenReturn(metatype);
        when(metatype.getObjectClassDefinition("no.metatype", null)).thenThrow(new IllegalArgumentException());

        description.name = "demo";
        description.bundle = new BundleDTO();
        description.bundle.id = 7;
        description.configurationPid = new String[] { "no.metatype", "demo" };
        description.references = new ReferenceDTO[0];
        when(runtime.getComponentDescriptionDTOs()).thenReturn(Collections.singletonList(description));
        when(runtime.isComponentEnabled(description)).thenReturn(true);
    }

    @Test
    public void testDeclaredAsPassword() {
        declare("secret", AttributeDefinition.PASSWORD);
        declare("secrets", AttributeDefinition.PASSWORD);
        properties.put("secret", "s3cret");
        properties.put("secrets", new String[] { "s3cret", "s3cret2" });
        assertEquals(Arrays.asList("secret=********", "secrets=********"), printConfiguration());
    }

    @Test
    public void testNotDeclaredAsPassword() {
        declare("url", AttributeDefinition.STRING);
        declare("secret", AttributeDefinition.PASSWORD);
        properties.put("url", "http://localhost");
        properties.put("undeclared", new String[] { "a", "b" });
        properties.put("nothing", null);
        properties.put("numbers", new int[] { 1, 2 });
        assertEquals(Arrays.asList("nothing=n/a", "numbers=[1, 2]", "undeclared=[a, b]", "url=http://localhost"), printConfiguration());
    }

    @Test
    public void testNameWithLeadingDot() {
        declare(".secret", AttributeDefinition.PASSWORD);
        properties.put(".secret", "s3cret");
        properties.put("secret", "visible");
        assertEquals(Arrays.asList(".secret=********", "secret=visible"), printConfiguration());
    }

    @Test
    public void testComponentWithoutConfiguration() {
        withoutConfiguration();
        assertEquals(Arrays.asList("secret=********", "url=http://localhost", "FactoryProperties=",
                "factorySecret=********", "list=[a, b]", "nothing=n/a", "numbers=[1, 2]", "other=x",
                "url=http://factory"), print());
    }

    @Test
    public void testJson() {
        withoutConfiguration();
        final String text = print(Format.JSON).replace("\\/", "/");
        assertTrue(text, text.contains("[\"secret = ********\",\"url = http://localhost\"]"));
        assertTrue(text, text.contains("[\"factorySecret = ********\",\"list = [a, b]\",\"nothing = n/a\","
                + "\"numbers = [1, 2]\",\"other = x\",\"url = http://factory\"]"));
    }

    @Test
    public void testFailingMetatypeProvider() {
        withoutConfiguration();
        when(metatype.getObjectClassDefinition("demo", null)).thenThrow(new IllegalStateException());
        for (final Format format : new Format[] { Format.TEXT, Format.JSON }) {
            final StringWriter out = new StringWriter();
            assertThrows(IllegalStateException.class, () -> print(out, format));
            assertFalse(out.toString(), out.toString().contains("s3cret"));
        }
    }

    @Test
    public void testWithoutMetatypeService() throws Exception {
        when(bundleContext.getServiceReferences(METATYPE, null)).thenReturn(null);
        properties.put("secret", "s3cret");
        assertEquals(Arrays.asList("secret=s3cret"), printConfiguration());
    }

    /** A factory component, only its description is known */
    private void withoutConfiguration() {
        declare("secret", AttributeDefinition.PASSWORD);
        declare("factorySecret", AttributeDefinition.PASSWORD);
        properties.put("secret", "s3cret");
        properties.put("url", "http://localhost");
        description.properties = properties;
        description.factory = "demo.factory";
        description.factoryProperties = new HashMap<>();
        description.factoryProperties.put("factorySecret", "s3cret2");
        description.factoryProperties.put("list", new String[] { "a", "b" });
        description.factoryProperties.put("nothing", null);
        description.factoryProperties.put("numbers", new int[] { 1, 2 });
        description.factoryProperties.put("other", "x");
        description.factoryProperties.put("url", "http://factory");
    }

    private void declare(final String id, final int type) {
        final AttributeDefinition definition = mock(AttributeDefinition.class);
        when(definition.getID()).thenReturn(id);
        when(definition.getType()).thenReturn(type);
        definitions.add(definition);
        final ObjectClassDefinition ocd = mock(ObjectClassDefinition.class);
        when(ocd.getAttributeDefinitions(ObjectClassDefinition.ALL))
                .thenReturn(definitions.toArray(new AttributeDefinition[0]));
        when(metatype.getObjectClassDefinition("demo", null)).thenReturn(ocd);
    }

    private List<String> printConfiguration() {
        final ComponentConfigurationDTO configuration = new ComponentConfigurationDTO();
        configuration.description = description;
        configuration.properties = properties;
        configuration.satisfiedReferences = new SatisfiedReferenceDTO[0];
        when(runtime.getComponentConfigurationDTOs(description)).thenReturn(Collections.singletonList(configuration));
        return print();
    }

    /** The lines between "Properties=" and the end of the component */
    private List<String> print() {
        final String text = print(Format.TEXT).replace(System.lineSeparator(), "\n");
        final String start = "  Properties=\n";
        final int begin = text.indexOf(start) + start.length();
        return Arrays.asList(text.substring(begin, text.indexOf("\n\n", begin)).trim().split("\\s*\n\\s*"));
    }

    private String print(final Format format) {
        final StringWriter out = new StringWriter();
        print(out, format);
        return out.toString();
    }

    private void print(final StringWriter out, final Format format) {
        final WebConsolePlugin plugin = new WebConsolePlugin(bundleContext, runtime);
        new ComponentConfigurationPrinter(runtime, plugin).print(new PrintWriter(out, true), format, true);
    }
}
