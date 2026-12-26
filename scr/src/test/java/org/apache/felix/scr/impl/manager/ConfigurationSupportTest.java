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
package org.apache.felix.scr.impl.manager;

import java.util.Collection;
import java.util.Collections;
import java.util.Dictionary;
import java.util.Hashtable;

import org.apache.felix.scr.impl.logger.MockScrLogger;
import org.apache.felix.scr.impl.metadata.ComponentMetadata;
import org.apache.felix.scr.impl.metadata.DSVersion;
import org.apache.felix.scr.impl.metadata.TargetedPID;
import org.mockito.Mockito;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.Version;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.cm.ConfigurationEvent;
import org.osgi.service.cm.ManagedService;

import junit.framework.TestCase;

public class ConfigurationSupportTest extends TestCase
{

    private ServiceReference<ConfigurationAdmin> m_caReference;

    private ConfigurationAdmin m_ca;

    private ComponentHolder<?> m_holder;

    private RegionConfigurationSupport m_support;

    @SuppressWarnings("unchecked")
    @Override
    protected void setUp() throws Exception
    {
        super.setUp();
        m_caReference = Mockito.mock(ServiceReference.class);
        m_ca = Mockito.mock(ConfigurationAdmin.class);
        m_holder = Mockito.mock(ComponentHolder.class);

        final Bundle bundle = Mockito.mock(Bundle.class);
        final BundleContext context = Mockito.mock(BundleContext.class);
        final ServiceReference<ManagedService> msReference = Mockito.mock(ServiceReference.class);
        Mockito.when(bundle.getBundleContext()).thenReturn(context);
        Mockito.when(bundle.getSymbolicName()).thenReturn("test.bundle");
        Mockito.when(bundle.getVersion()).thenReturn(Version.emptyVersion);
        Mockito.when(bundle.getLocation()).thenReturn("test.location");
        Mockito.when(context.getBundle()).thenReturn(bundle);
        Mockito.when(context.getService(m_caReference)).thenReturn(m_ca);
        Mockito.when(context.getServiceReferences(Mockito.eq(ManagedService.class), Mockito.anyString()))
            .thenReturn(Collections.singletonList(msReference));

        final ComponentActivator activator = Mockito.mock(ComponentActivator.class);
        Mockito.when(activator.getBundleContext()).thenReturn(context);
        Mockito.when(m_holder.getActivator()).thenReturn(activator);

        m_support = new RegionConfigurationSupport(new MockScrLogger(), m_caReference, bundle)
        {
            @Override
            protected Collection<ComponentHolder<?>> getComponentHolders(TargetedPID pid)
            {
                return Collections.<ComponentHolder<?>> singletonList(m_holder);
            }
        };
    }

    public void testEscape()
    {
        assertEquals("foo \\(&\\)", RegionConfigurationSupport.escape("foo (&)"));
    }

    public void testConfigureAllPids() throws Exception
    {
        setConfigurationPids("pid1", "pid2");
        final Configuration config1 = addConfiguration("pid1");
        final Configuration config2 = addConfiguration("pid2");

        assertTrue(m_support.configureComponentHolder(m_holder));
        verifyConfigured(config1, null);
        verifyConfigured(config2, null);
    }

    public void testConfigureWithMissingConfiguration() throws Exception
    {
        setConfigurationPids("pid1", "pid2", "pid3");
        final Configuration config2 = addConfiguration("pid2");
        final Configuration config3 = addConfiguration("pid3");

        assertFalse(m_support.configureComponentHolder(m_holder));
        verifyConfigured(config2, null);
        verifyConfigured(config3, null);
    }

    public void testConfigureWithConcurrentlyDeletedConfiguration() throws Exception
    {
        setConfigurationPids("pid1", "pid2");
        final Configuration config1 = addConfiguration("pid1");
        final Configuration config2 = addConfiguration("pid2");
        Mockito.when(config1.getChangeCount()).thenThrow(new IllegalStateException());

        assertFalse(m_support.configureComponentHolder(m_holder));
        verifyConfigured(config2, null);
    }

    public void testConfigureWithFactoryConfiguration() throws Exception
    {
        setConfigurationPids("factory", "pid2");
        final Configuration config1 = addFactoryConfiguration("factory", "factory~1");
        final Configuration config2 = addConfiguration("pid2");

        // no component is created for the factory configuration
        assertFalse(m_support.configureComponentHolder(m_holder));
        verifyConfigured(config1, new TargetedPID("factory"));
        verifyConfigured(config2, null);
    }

    public void testDeleteFirstConfiguration() throws Exception
    {
        setConfigurationPids("pid1", "pid2");
        addConfiguration("pid2");

        m_support.configurationEvent(
            new ConfigurationEvent(m_caReference, ConfigurationEvent.CM_DELETED, null, "pid1"));
        Mockito.verify(m_holder).configurationDeleted(new TargetedPID("pid1"), null);
    }

    private void setConfigurationPids(final String... pids)
    {
        final ComponentMetadata metadata = new ComponentMetadata(DSVersion.DS13);
        metadata.setName("test.component");
        metadata.setImplementationClassName(Object.class.getName());
        metadata.setConfigurationPid(pids);
        metadata.validate();
        Mockito.when(m_holder.getComponentMetadata()).thenReturn(metadata);
    }

    private Configuration addConfiguration(final String pid) throws Exception
    {
        final Configuration config = createConfiguration(pid);
        Mockito.when(m_ca.listConfigurations(Mockito.contains("(service.pid=" + pid + ")")))
            .thenReturn(new Configuration[] { config });
        return config;
    }

    private Configuration addFactoryConfiguration(final String factoryPid, final String pid) throws Exception
    {
        final Configuration config = createConfiguration(pid);
        Mockito.when(config.getFactoryPid()).thenReturn(factoryPid);
        Mockito.when(m_ca.listConfigurations(Mockito.contains("(service.factoryPid=" + factoryPid + ")")))
            .thenReturn(new Configuration[] { config });
        return config;
    }

    private static Configuration createConfiguration(final String pid)
    {
        final Dictionary<String, Object> props = new Hashtable<>();
        props.put("service.pid", pid);
        final Configuration config = Mockito.mock(Configuration.class);
        Mockito.when(config.getPid()).thenReturn(pid);
        Mockito.when(config.getChangeCount()).thenReturn(1L);
        Mockito.when(config.getProcessedProperties(Mockito.any())).thenReturn(props);
        return config;
    }

    private void verifyConfigured(final Configuration config, final TargetedPID factoryPid)
    {
        Mockito.verify(m_holder).configurationUpdated(new TargetedPID(config.getPid()), factoryPid,
            config.getProcessedProperties(null), 1L);
    }
    
}
