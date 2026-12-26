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
package org.apache.felix.fileinstall.internal;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Dictionary;
import java.util.Hashtable;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import junit.framework.TestCase;
import org.easymock.Capture;
import org.easymock.EasyMock;
import org.easymock.IAnswer;
import org.easymock.IArgumentMatcher;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.Configuration.ConfigurationAttribute;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.cm.ConfigurationEvent;
import org.osgi.service.log.LogService;

/**
 * Tests for ConfigInstaller
 */
public class ConfigInstallerTest extends TestCase {

    BundleContext mockBundleContext;
    Bundle mockBundle;
    ConfigurationAdmin mockConfigurationAdmin;
    Configuration mockConfiguration;

    protected void setUp() throws Exception
    {
        super.setUp();
        mockBundleContext = EasyMock.createMock(BundleContext.class);
        mockBundle = EasyMock.createMock(Bundle.class);
        mockConfigurationAdmin = EasyMock.createMock(ConfigurationAdmin.class);
        mockConfiguration = EasyMock.createMock(Configuration.class);
    }


    public void testParsePidWithoutFactoryPid()
    {
        ConfigInstaller ci = new ConfigInstaller(null, null, null);

        String path = "pid.cfg";
        assertEquals( "Pid without Factory Pid calculated", "pid", ci.parsePid( path )[0] );
        assertEquals( "Pid without Factory Pid calculated", null, ci.parsePid( path )[1] );
    }


    public void testParsePidWithFactoryPid()
    {
        ConfigInstaller ci = new ConfigInstaller(null, null, null);

        String path = "factory-pid.cfg";
        assertEquals( "Pid with Factory Pid calculated", "factory", ci.parsePid( path )[0] );
        assertEquals( "Pid with Factory Pid calculated", "pid", ci.parsePid( path )[1] );
    }

    public void testTypedConfiguration() throws Exception
    {
        File file = File.createTempFile("test", ".config");
        try (OutputStream os = new FileOutputStream(file)) {
            os.write("networkInterface=\"wlp3s0\"\n".getBytes("UTF-8"));
        }
        String pid = file.getName().substring(0, file.getName().indexOf(".config"));

        Capture<Dictionary<String, Object>> props = new Capture<>();
        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations((String) EasyMock.anyObject()))
                .andReturn(null);
        EasyMock.expect(mockConfigurationAdmin.getConfiguration(pid, "?"))
                .andReturn(mockConfiguration);
        EasyMock.expect(mockConfiguration.getAttributes()).andReturn(Collections.emptySet()).times(2);
        EasyMock.expect(mockConfiguration.getPid()).andReturn(pid);
        EasyMock.expect(mockConfiguration.getProperties())
                .andReturn(null);
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject()))
                .andReturn(null)
                .anyTimes();
        EasyMock.expect(mockConfiguration.updateIfDifferent(EasyMock.capture(props))).andReturn(true);
        EasyMock.expectLastCall();
        EasyMock.replay(mockConfiguration, mockConfigurationAdmin, mockBundleContext, mockBundle);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );
        ci.install(file);

        EasyMock.verify(mockConfiguration, mockConfigurationAdmin, mockBundleContext);
        Dictionary<String, Object> loaded = props.getValue();
        assertNotNull(loaded);
        assertEquals("wlp3s0", loaded.get("networkInterface"));
    }

    public void testTypedConfigurationFloat() throws Exception
    {
        File file = File.createTempFile("test", ".config");
        try (OutputStream os = new FileOutputStream(file)) {
            os.write("key=F\"1137191584\"\n".getBytes("UTF-8"));
        }
        String pid = file.getName().substring(0, file.getName().indexOf(".config"));

        Capture<Dictionary<String, Object>> props = new Capture<>();
        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations((String) EasyMock.anyObject()))
                .andReturn(null);
        EasyMock.expect(mockConfigurationAdmin.getConfiguration(pid, "?"))
                .andReturn(mockConfiguration);
        EasyMock.expect(mockConfiguration.getAttributes())
            .andReturn(Collections.emptySet()).times(2);
        EasyMock.expect(mockConfiguration.getProperties())
                .andReturn(null);
        EasyMock.expect(mockConfiguration.getPid()).andReturn(pid);
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject()))
                .andReturn(null)
                .anyTimes();
        EasyMock.expect(mockConfiguration.updateIfDifferent(EasyMock.capture(props))).andReturn(true);
        EasyMock.expectLastCall();
        EasyMock.replay(mockConfiguration, mockConfigurationAdmin, mockBundleContext, mockBundle);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );
        ci.install(file);

        EasyMock.verify(mockConfiguration, mockConfigurationAdmin, mockBundleContext);
        Dictionary<String, Object> loaded = props.getValue();
        assertNotNull(loaded);
        assertEquals(400.333F, loaded.get("key"));
    }

    public void testGetNewFactoryConfiguration() throws Exception
    {
        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations((String) EasyMock.anyObject()))
                    .andReturn(null);
        EasyMock.expect(mockConfigurationAdmin.getFactoryConfiguration( "pid", "factoryPid", "?" ))
                    .andReturn(mockConfiguration);
        EasyMock.replay(mockConfiguration, mockConfigurationAdmin, mockBundleContext, mockBundle);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );

        assertEquals( "Factory configuration retrieved", mockConfiguration, ci.getConfiguration( "pid-factoryPid.cfg", "pid", "factoryPid" ) );

        EasyMock.verify(mockConfiguration, mockConfigurationAdmin, mockBundleContext);
    }


    public void testGetExistentFactoryConfiguration() throws Exception
    {
        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations((String) EasyMock.anyObject()))
                        .andReturn(null);
        EasyMock.expect(mockConfigurationAdmin.getFactoryConfiguration( "pid", "factoryPid", "?" ))
                        .andReturn(mockConfiguration);
        EasyMock.replay(mockConfiguration, mockConfigurationAdmin, mockBundleContext, mockBundle);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );

        assertEquals( "Factory configuration retrieved", mockConfiguration, ci.getConfiguration( "pid-factoryPid.cfg","pid", "factoryPid" ) );

        EasyMock.verify(mockConfiguration, mockConfigurationAdmin, mockBundleContext);
    }


    public void testGetExistentNoFactoryConfiguration() throws Exception
    {
        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations((String) EasyMock.anyObject()))
                        .andReturn(null);
        EasyMock.expect(mockConfigurationAdmin.getConfiguration( "pid", "?" ))
                        .andReturn(mockConfiguration);
        EasyMock.replay(mockConfiguration, mockConfigurationAdmin, mockBundleContext, mockBundle);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );

        assertEquals( "Factory configuration retrieved", mockConfiguration, ci.getConfiguration( "pid.cfg", "pid", null ) );

        EasyMock.verify(mockConfiguration, mockConfigurationAdmin, mockBundleContext);
    }


    public void testDeleteConfig() throws Exception
    {
        mockConfiguration.delete();
        EasyMock.expect(mockConfiguration.getPid()).andReturn("pid");
        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject()))
            .andReturn(null)
            .anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations((String) EasyMock.anyObject()))
                        .andReturn(null);
        EasyMock.expect(mockConfigurationAdmin.getConfiguration("pid", "?" ))
                        .andReturn(mockConfiguration);
        EasyMock.expect(mockConfiguration.getProperties()).andReturn(null);
        EasyMock.replay(mockConfiguration, mockConfigurationAdmin, mockBundleContext, mockBundle);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );

        assertTrue( ci.deleteConfig( new File( "pid.cfg" ) ) );

        EasyMock.verify(mockConfiguration, mockConfigurationAdmin, mockBundleContext);
    }

    // verify that deleteConfig() skips deletion when the file being deleted
    // is a duplicate (different path) from the registered live configuration.
    public void testDeleteConfigSkipsWhenPathDiffersFromRegisteredSource() throws Exception
    {
        File canonicalFile = new File( "src/test/resources/watched/firstcfg.cfg" );
        File backupFile    = new File( "src/test/resources/watched/backup/firstcfg.cfg" );

        Hashtable<String, Object> props = new Hashtable<>();
        props.put( DirectoryWatcher.FILENAME, canonicalFile.getAbsoluteFile().toURI().toString() );

        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject()))
            .andReturn(null)
            .anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations((String) EasyMock.anyObject()))
            .andReturn(null);
        EasyMock.expect(mockConfigurationAdmin.getConfiguration("firstcfg", "?"))
            .andReturn(mockConfiguration);
        EasyMock.expect(mockConfiguration.getPid()).andReturn("firstcfg").anyTimes();
        EasyMock.expect(mockConfiguration.getProperties()).andReturn(props);
        EasyMock.replay(mockConfiguration, mockConfigurationAdmin, mockBundleContext, mockBundle);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );

        assertFalse( ci.deleteConfig( backupFile ) );

        EasyMock.verify(mockConfiguration, mockConfigurationAdmin, mockBundleContext);
    }

    // verify that deleteConfig() proceeds normally when the file being deleted
    // is the registered source of the live configuration.
    public void testDeleteConfigProceedsWhenPathMatchesRegisteredSource() throws Exception
    {
        File canonicalFile = new File( "src/test/resources/watched/firstcfg.cfg" );

        Hashtable<String, Object> props = new Hashtable<>();
        props.put( DirectoryWatcher.FILENAME, canonicalFile.getAbsoluteFile().toURI().toString() );

        mockConfiguration.delete();
        EasyMock.expect(mockConfiguration.getPid()).andReturn("firstcfg");
        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject()))
            .andReturn(null)
            .anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations((String) EasyMock.anyObject()))
            .andReturn(null);
        EasyMock.expect(mockConfigurationAdmin.getConfiguration("firstcfg", "?"))
            .andReturn(mockConfiguration);
        EasyMock.expect(mockConfiguration.getProperties()).andReturn(props);
        EasyMock.replay(mockConfiguration, mockConfigurationAdmin, mockBundleContext, mockBundle);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );

        assertTrue( ci.deleteConfig( canonicalFile ) );

        EasyMock.verify(mockConfiguration, mockConfigurationAdmin, mockBundleContext);
    }

    // Verify that setConfig() skips the update when the file being set is a duplicate
    // (different path) from the registered live configuration.
    public void testSetConfigSkipsWhenPathDiffersFromRegisteredSource() throws Exception
    {
        File canonicalFile = new File( "src/test/resources/watched/firstcfg.cfg" );
        File backupFile    = new File( "src/test/resources/watched/backup/firstcfg.cfg" );

        Hashtable<String, Object> props = new Hashtable<>();
        props.put( DirectoryWatcher.FILENAME, canonicalFile.getAbsoluteFile().toURI().toString() );

        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject()))
                .andReturn(null)
                .anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations((String) EasyMock.anyObject()))
                .andReturn(null);
        EasyMock.expect(mockConfigurationAdmin.getConfiguration("firstcfg", "?"))
                .andReturn(mockConfiguration);
        EasyMock.expect(mockConfiguration.getPid()).andReturn("firstcfg").anyTimes();
        EasyMock.expect(mockConfiguration.getProperties()).andReturn(props);
        EasyMock.replay(mockConfiguration, mockConfigurationAdmin, mockBundleContext, mockBundle);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );

        assertFalse( ci.setConfig( backupFile ) );

        EasyMock.verify(mockConfiguration, mockConfigurationAdmin, mockBundleContext);
    }

    // Verify that setConfig() proceeds when the registered source of the live configuration
    // no longer exists, as after the file was moved.
    public void testSetConfigProceedsWhenRegisteredSourceIsGone() throws Exception
    {
        File oldFile = new File( "src/test/resources/moved/firstcfg.cfg" );
        File newFile = new File( "src/test/resources/watched/firstcfg.cfg" );

        Hashtable<String, Object> props = new Hashtable<>();
        props.put( "testkey", "oldvalue" );
        props.put( DirectoryWatcher.FILENAME, oldFile.getAbsoluteFile().toURI().toString() );

        Capture<Dictionary<String, Object>> updated = new Capture<>();

        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject()))
                .andReturn(null)
                .anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations((String) EasyMock.anyObject()))
                .andReturn(null);
        EasyMock.expect(mockConfigurationAdmin.getConfiguration("firstcfg", "?"))
                .andReturn(mockConfiguration);
        EasyMock.expect(mockConfiguration.getPid()).andReturn("firstcfg").anyTimes();
        EasyMock.expect(mockConfiguration.getProperties()).andReturn(props);
        EasyMock.expect(mockConfiguration.getAttributes()).andReturn(Collections.emptySet()).times(2);
        EasyMock.expect(mockConfiguration.updateIfDifferent(EasyMock.capture(updated))).andReturn(true);
        EasyMock.replay(mockConfiguration, mockConfigurationAdmin, mockBundleContext, mockBundle);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );

        assertTrue( ci.setConfig( newFile ) );

        EasyMock.verify(mockConfiguration, mockConfigurationAdmin, mockBundleContext);
        Dictionary<String, Object> loaded = updated.getValue();
        assertNotNull( loaded );
        assertEquals( "testvalue", loaded.get( "testkey" ) );
        assertEquals( ci.toConfigKey( newFile ), loaded.get( DirectoryWatcher.FILENAME ) );
    }

    // Verify that setConfig() proceeds when the file was renamed from pid.cfg to pid.config.
    public void testSetConfigProceedsWhenFileIsRenamed() throws Exception
    {
        File newFile = File.createTempFile("test", ".config");
        try (OutputStream os = new FileOutputStream(newFile)) {
            os.write("testkey=\"testvalue\"\n".getBytes("UTF-8"));
        }
        String pid = newFile.getName().substring(0, newFile.getName().indexOf(".config"));
        File oldFile = new File( newFile.getParentFile(), pid + ".cfg" );

        Hashtable<String, Object> props = new Hashtable<>();
        props.put( "testkey", "oldvalue" );
        props.put( DirectoryWatcher.FILENAME, oldFile.getAbsoluteFile().toURI().toString() );

        Capture<Dictionary<String, Object>> updated = new Capture<>();

        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject()))
                .andReturn(null)
                .anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations((String) EasyMock.anyObject()))
                .andReturn(null);
        EasyMock.expect(mockConfigurationAdmin.getConfiguration(pid, "?"))
                .andReturn(mockConfiguration);
        EasyMock.expect(mockConfiguration.getPid()).andReturn(pid).anyTimes();
        EasyMock.expect(mockConfiguration.getProperties()).andReturn(props);
        EasyMock.expect(mockConfiguration.getAttributes()).andReturn(Collections.emptySet()).times(2);
        EasyMock.expect(mockConfiguration.updateIfDifferent(EasyMock.capture(updated))).andReturn(true);
        EasyMock.replay(mockConfiguration, mockConfigurationAdmin, mockBundleContext, mockBundle);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );

        assertTrue( ci.setConfig( newFile ) );

        EasyMock.verify(mockConfiguration, mockConfigurationAdmin, mockBundleContext);
        Dictionary<String, Object> loaded = updated.getValue();
        assertNotNull( loaded );
        assertEquals( "testvalue", loaded.get( "testkey" ) );
        assertEquals( ci.toConfigKey( newFile ), loaded.get( DirectoryWatcher.FILENAME ) );
    }

    // Verify that setConfig() registers the new source of a moved or renamed file
    // even if its content is unchanged.
    public void testSetConfigRegistersNewSourceWhenContentIsUnchanged() throws Exception
    {
        File oldFile = new File( "src/test/resources/moved/firstcfg.cfg" );
        File newFile = new File( "src/test/resources/watched/firstcfg.cfg" );

        Hashtable<String, Object> props = new Hashtable<>();
        props.put( "testkey", "testvalue" );
        props.put( DirectoryWatcher.FILENAME, oldFile.getAbsoluteFile().toURI().toString() );

        Capture<Dictionary<String, Object>> updated = new Capture<>();

        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject()))
                .andReturn(null)
                .anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations((String) EasyMock.anyObject()))
                .andReturn(null);
        EasyMock.expect(mockConfigurationAdmin.getConfiguration("firstcfg", "?"))
                .andReturn(mockConfiguration);
        EasyMock.expect(mockConfiguration.getPid()).andReturn("firstcfg").anyTimes();
        EasyMock.expect(mockConfiguration.getProperties()).andReturn(props);
        EasyMock.expect(mockConfiguration.getAttributes()).andReturn(Collections.emptySet()).times(2);
        EasyMock.expect(mockConfiguration.updateIfDifferent(EasyMock.capture(updated))).andReturn(true);
        EasyMock.replay(mockConfiguration, mockConfigurationAdmin, mockBundleContext, mockBundle);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );

        assertTrue( ci.setConfig( newFile ) );

        EasyMock.verify(mockConfiguration, mockConfigurationAdmin, mockBundleContext);
        Dictionary<String, Object> loaded = updated.getValue();
        assertNotNull( loaded );
        assertEquals( "testvalue", loaded.get( "testkey" ) );
        assertEquals( ci.toConfigKey( newFile ), loaded.get( DirectoryWatcher.FILENAME ) );
    }

    public void testSetConfigDoesNotLeakReadOnlyOnDuplicateFile() throws Exception
    {
        File canonicalFile = new File( "src/test/resources/watched/firstcfg.cfg" );
        File backupFile    = new File( "src/test/resources/watched/backup/firstcfg.cfg" );

        Hashtable<String, Object> props = new Hashtable<>();
        props.put( DirectoryWatcher.FILENAME, canonicalFile.getAbsoluteFile().toURI().toString() );

        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject()))
                .andReturn(null)
                .anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations((String) EasyMock.anyObject()))
                .andReturn(null);
        EasyMock.expect(mockConfigurationAdmin.getConfiguration("firstcfg", "?"))
                .andReturn(mockConfiguration);
        EasyMock.expect(mockConfiguration.getPid()).andReturn("firstcfg").anyTimes();
        EasyMock.expect(mockConfiguration.getProperties()).andReturn(props);
        // Note: removeAttributes should NEVER be called on the mockConfiguration because
        // clearReadOnlyIfWritable must not run when ownership check fails.
        EasyMock.replay(mockConfiguration, mockConfigurationAdmin, mockBundleContext, mockBundle);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );

        assertFalse( ci.setConfig( backupFile ) );

        EasyMock.verify(mockConfiguration, mockConfigurationAdmin, mockBundleContext);
    }

    // Verify that setConfig() proceeds normally when the file being set is the
    // registered source of the live configuration.
    public void testSetConfigProceedsWhenPathMatchesRegisteredSource() throws Exception
    {
        File canonicalFile = new File( "src/test/resources/watched/firstcfg.cfg" );

        Hashtable<String, Object> props = new Hashtable<>();
        props.put( DirectoryWatcher.FILENAME, canonicalFile.getAbsoluteFile().toURI().toString() );

        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject()))
            .andReturn(null)
            .anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations((String) EasyMock.anyObject()))
            .andReturn(null);
        EasyMock.expect(mockConfigurationAdmin.getConfiguration("firstcfg", "?"))
            .andReturn(mockConfiguration);
        EasyMock.expect(mockConfiguration.getProperties()).andReturn(props).anyTimes();
        EasyMock.expect(mockConfiguration.getAttributes()).andReturn(Collections.emptySet()).times(2);
        EasyMock.expect(mockConfiguration.getPid()).andReturn("firstcfg");
        EasyMock.expect(mockConfiguration.updateIfDifferent((Dictionary<String, Object>) EasyMock.anyObject()))
            .andReturn(true);
        EasyMock.replay(mockConfiguration, mockConfigurationAdmin, mockBundleContext, mockBundle);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );

        assertTrue( ci.setConfig( canonicalFile ) );

        EasyMock.verify(mockConfiguration, mockConfigurationAdmin, mockBundleContext);
    }

    // Verify that setConfig() proceeds when path representations differ but refer to the same file
    public void testSetConfigProceedsWithEquivalentPathRepresentation() throws Exception
    {
        File canonicalFile = new File( "src/test/resources/watched/firstcfg.cfg" );
        File dotFile       = new File( "./src/test/resources/watched/firstcfg.cfg" );

        Hashtable<String, Object> props = new Hashtable<>();
        props.put( DirectoryWatcher.FILENAME, canonicalFile.getAbsoluteFile().toURI().toString() );

        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject()))
            .andReturn(null)
            .anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations((String) EasyMock.anyObject()))
            .andReturn(null);
        EasyMock.expect(mockConfigurationAdmin.getConfiguration("firstcfg", "?"))
            .andReturn(mockConfiguration);
        EasyMock.expect(mockConfiguration.getProperties()).andReturn(props).anyTimes();
        EasyMock.expect(mockConfiguration.getAttributes()).andReturn(Collections.emptySet()).times(2);
        EasyMock.expect(mockConfiguration.getPid()).andReturn("firstcfg");
        EasyMock.expect(mockConfiguration.updateIfDifferent((Dictionary<String, Object>) EasyMock.anyObject()))
            .andReturn(true);
        EasyMock.replay(mockConfiguration, mockConfigurationAdmin, mockBundleContext, mockBundle);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );

        assertTrue( ci.setConfig( dotFile ) );

        EasyMock.verify(mockConfiguration, mockConfigurationAdmin, mockBundleContext);
    }

    // Verify that deleteConfig() proceeds when path representations differ but refer to the same file
    public void testDeleteConfigProceedsWithEquivalentPathRepresentation() throws Exception
    {
        File canonicalFile = new File( "src/test/resources/watched/firstcfg.cfg" );
        File dotFile       = new File( "./src/test/resources/watched/firstcfg.cfg" );

        Hashtable<String, Object> props = new Hashtable<>();
        props.put( DirectoryWatcher.FILENAME, canonicalFile.getAbsoluteFile().toURI().toString() );

        mockConfiguration.delete();
        EasyMock.expect(mockConfiguration.getPid()).andReturn("firstcfg");
        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject()))
            .andReturn(null)
            .anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations((String) EasyMock.anyObject()))
            .andReturn(null);
        EasyMock.expect(mockConfigurationAdmin.getConfiguration("firstcfg", "?"))
            .andReturn(mockConfiguration);
        EasyMock.expect(mockConfiguration.getProperties()).andReturn(props);
        EasyMock.replay(mockConfiguration, mockConfigurationAdmin, mockBundleContext, mockBundle);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );

        assertTrue( ci.deleteConfig( dotFile ) );

        EasyMock.verify(mockConfiguration, mockConfigurationAdmin, mockBundleContext);
    }

    public void testCreateConfigAndObserveCMDeleted() throws Exception
    {
        File file = File.createTempFile("test", ".config");
        try (OutputStream os = new FileOutputStream(file)) {
            os.write("key=F\"1137191584\"\n".getBytes("UTF-8"));
        }
        String pid = file.getName().substring(0, file.getName().indexOf(".config"));

        final Capture<Dictionary<String, Object>> props = new Capture<>();

        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockConfiguration.getAttributes()).andReturn(Collections.emptySet()).times(2);
        EasyMock.expect(mockConfiguration.getProperties())
                .andReturn(null);
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject()))
                .andReturn(null)
                .anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations("(felix.fileinstall.filename=file:" + file + ")"))
                .andReturn(null);
        EasyMock.expect(mockConfigurationAdmin.listConfigurations("(service.pid=" + pid + ")"))
                .andReturn(new Configuration[] { mockConfiguration });

        ServiceReference<ConfigurationAdmin> sr = EasyMock.createMock(ServiceReference.class);
        EasyMock.expect(mockConfiguration.updateIfDifferent(EasyMock.capture(props))).andReturn(true);
        EasyMock.expectLastCall();

        EasyMock.expect(mockConfigurationAdmin.getConfiguration(pid, "?"))
                .andReturn(mockConfiguration);
        EasyMock.expect(mockConfiguration.getProperties())
                .andAnswer(new IAnswer<Dictionary<String, Object>>() {
                    @Override
                    public Dictionary<String, Object> answer() throws Throwable {
                        return props.getValue();
                    }
                });
        EasyMock.expect(mockConfiguration.getPid())
                .andReturn(pid).times(2);

        EasyMock.replay(mockConfiguration, mockConfigurationAdmin, mockBundleContext, mockBundle, sr);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );
        ci.install(file);

        ci.doConfigurationEvent( new ConfigurationEvent(sr , ConfigurationEvent.CM_UPDATED, null, pid ) );

        ci.doConfigurationEvent( new ConfigurationEvent(sr , ConfigurationEvent.CM_DELETED, null, pid ) );

        assertFalse("Configuration file should be deleted", file.isFile());
    }

    public void testTheConfigurationEventFilterEscapesAnAsteriskInThePid() throws Exception
    {
        assertTheEventFilterFor("my*pid", "(service.pid=my\\*pid)");
    }

    public void testTheConfigurationEventFilterEscapesABackslashInThePid() throws Exception
    {
        assertTheEventFilterFor("my\\pid", "(service.pid=my\\\\pid)");
    }

    /**
     * Raise CM_UPDATED for the given pid, and assert the filter the handler builds from it.
     * An unescaped pid builds a filter that matches other configurations, so ConfigInstaller
     * writes one of them back to the wrong file. EasyMock fails the call when the filter differs.
     */
    private void assertTheEventFilterFor(String pid, String expectedFilter) throws Exception
    {
        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName()))
                .andReturn((Class) ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject()))
                .andReturn(null).anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations(expectedFilter))
                .andReturn(null);

        ServiceReference<ConfigurationAdmin> sr = EasyMock.createMock(ServiceReference.class);
        EasyMock.replay(mockConfiguration, mockConfigurationAdmin, mockBundleContext, mockBundle, sr);

        ConfigInstaller ci = new ConfigInstaller(mockBundleContext, mockConfigurationAdmin, new FileInstall());
        ci.doConfigurationEvent(new ConfigurationEvent(sr, ConfigurationEvent.CM_UPDATED, null, pid));

        EasyMock.verify(mockConfigurationAdmin);
    }

    public void testUseExistingConfigAndObserveCMDeleted() throws Exception
    {
        String pid = "test";

        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockConfiguration.getProperties())
                .andReturn(null);
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject()))
                .andReturn(null)
                .anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations("(service.pid=" + pid + ")"))
                .andReturn(new Configuration[] { mockConfiguration });

        ServiceReference<ConfigurationAdmin> sr = EasyMock.createMock(ServiceReference.class);

        EasyMock.replay(mockConfiguration, mockConfigurationAdmin, mockBundleContext, mockBundle, sr);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );

        ci.doConfigurationEvent( new ConfigurationEvent(sr , ConfigurationEvent.CM_UPDATED, null, pid ) );
        ci.doConfigurationEvent( new ConfigurationEvent(sr , ConfigurationEvent.CM_DELETED, null, pid ) );

        // ConfigInstaller writes no file for a configuration that records no file name, and it
        // deletes no file either. The name of this test promises an existing configuration and a
        // deletion, and the test covers neither, because getProperties returns null and both
        // handlers leave at their first check. The name is the one this test has always had.
        // Without the call below the test passes on an early return, and an expectation that
        // describes nothing stays unused.
        EasyMock.verify(mockConfiguration, mockConfigurationAdmin);
    }

    public void testUseExistingConfigWithFileinstallFilenameAndObserveCMDeleted() throws Exception
    {
        File file = File.createTempFile("test", ".config");
        try (OutputStream os = new FileOutputStream(file)) {
            os.write("key=F\"1137191584\"\n".getBytes("UTF-8"));
        }
        String pid = "test";

        Dictionary<String, Object> props = new Hashtable<>();
        props.put(DirectoryWatcher.FILENAME, file.toURI().toString());

        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockConfiguration.getProperties())
                .andReturn(props);
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject()))
                .andReturn(null)
                .anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations("(service.pid=" + pid + ")"))
                .andReturn(new Configuration[] { mockConfiguration });
        EasyMock.expect(mockConfiguration.getPid())
                .andReturn(pid);

        ServiceReference<ConfigurationAdmin> sr = EasyMock.createMock(ServiceReference.class);

        EasyMock.replay(mockConfiguration, mockConfigurationAdmin, mockBundleContext, mockBundle, sr);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );

        ci.doConfigurationEvent( new ConfigurationEvent(sr , ConfigurationEvent.CM_UPDATED, null, pid ) );
        ci.doConfigurationEvent( new ConfigurationEvent(sr , ConfigurationEvent.CM_DELETED, null, pid ) );

        assertFalse("Configuration file should be deleted", file.isFile());

        // The CM_UPDATED path writes the file and calls no method on the configuration, so an
        // expectation this test does not consume describes nothing the code still does.
        EasyMock.verify(mockConfiguration, mockConfigurationAdmin, mockBundleContext);
    }

    public void testDoConfigurationEventSavesUpdatedConfigurationWhenUsingCachingPersistence() throws Exception
    {
        final File file = File.createTempFile("test", ".config");
        try (OutputStream os = new FileOutputStream(file)) {
            os.write("networkInterface = \"wlp3s1\"\n".getBytes("UTF-8"));
        }

        String pid = file.getName().substring(0, file.getName().indexOf(".config"));

        ServiceReference<ConfigurationAdmin> sr = EasyMock.createMock(ServiceReference.class);

        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject()))
                .andReturn(null)
                .anyTimes();

        final Configuration cachingPersistenceConfiguration = EasyMock.createMock(Configuration.class);
        EasyMock.expect(cachingPersistenceConfiguration.getAttributes()).andReturn(Collections.emptySet()).times(2);

        final Dictionary<String, Object> cachedProps = new Hashtable<String, Object>() {
            {
                put("networkInterface", "wlp3s0");
                put(DirectoryWatcher.FILENAME, file.toURI().toString());
            }
        };

        EasyMock.expect(cachingPersistenceConfiguration.getProperties())
                .andReturn(cachedProps)
                .anyTimes();

        EasyMock.expect(cachingPersistenceConfiguration.getPid())
                .andReturn(pid).times(2);

        EasyMock.expect(mockConfigurationAdmin.getConfiguration(pid, "?"))
                .andReturn(cachingPersistenceConfiguration)
                .anyTimes();

        EasyMock.expect(mockConfigurationAdmin.listConfigurations("(service.pid=" + pid + ")"))
                .andReturn(new Configuration[] { cachingPersistenceConfiguration });

        EasyMock.expect(mockConfigurationAdmin.getConfiguration(pid, null))
                .andReturn(cachingPersistenceConfiguration)
                .anyTimes();

        final Configuration newConfiguration = EasyMock.createMock(Configuration.class);
        EasyMock.expect(newConfiguration.getAttributes()).andReturn(Collections.emptySet()).times(2);

        EasyMock.expect(mockConfigurationAdmin.listConfigurations("(felix.fileinstall.filename=file:" + file + ")"))
                .andReturn(new Configuration[] { newConfiguration });

        EasyMock.expect(newConfiguration.getProperties())
                .andReturn(null);

        EasyMock.expect(newConfiguration.getPid())
                .andReturn(pid);

        final Capture<Dictionary<String, Object>> props = new Capture<>();
        EasyMock.expect(newConfiguration.updateIfDifferent(EasyMock.capture(props))).andReturn(true);

        EasyMock.expect(cachingPersistenceConfiguration.updateIfDifferent(EasyMock.capture(props)));
        EasyMock.expectLastCall()
                .andAnswer(new IAnswer<Boolean>() {
                    @Override
                    public Boolean answer() throws Throwable {

                        cachedProps.put("networkInterface", props.getValue().get("networkInterface"));

                        return Boolean.TRUE;
                   }
               }).anyTimes();

        EasyMock.replay(mockBundleContext, mockConfigurationAdmin, mockBundle, cachingPersistenceConfiguration, newConfiguration, sr);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );

        ci.install(file);

        Dictionary<String, Object> loaded = props.getValue();
        assertNotNull(loaded);
        assertEquals("wlp3s1", loaded.get("networkInterface"));

        ci.doConfigurationEvent( new ConfigurationEvent(sr , ConfigurationEvent.CM_UPDATED, null, pid ) );

        assertEquals("networkInterface = \"wlp3s1\"", Files.readAllLines( Paths.get(file.toURI()) ).get(0));
    }

    /**
     * FELIX-6515: rewriting a config file truncates it before filling it. The write must be guarded by the
     * global write lock so that a DirectoryWatcher (which holds the read lock while processing) can never
     * observe, and subsequently write back, an empty file.
     */
    public void testDoConfigurationEventRewritesFileUnderWriteLock() throws Exception
    {
        final File file = File.createTempFile("test", ".config");
        try (OutputStream os = new FileOutputStream(file)) {
            os.write("networkInterface = \"wlp3s1\"\n".getBytes("UTF-8"));
        }

        final String pid = file.getName().substring(0, file.getName().indexOf(".config"));

        final ServiceReference<ConfigurationAdmin> sr = EasyMock.createMock(ServiceReference.class);

        final AtomicReference<ReentrantReadWriteLock> lockRef = new AtomicReference<>();
        final List<Boolean> lockedOnEncodingLookup = new ArrayList<>();

        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject()))
                .andAnswer(new IAnswer<String>() {
                    @Override
                    public String answer() throws Throwable {
                        if (DirectoryWatcher.CONFIG_ENCODING.equals(EasyMock.getCurrentArguments()[0])) {
                            lockedOnEncodingLookup.add(lockRef.get().isWriteLockedByCurrentThread());
                        }
                        return null;
                    }
                })
                .anyTimes();

        final Dictionary<String, Object> configProps = new Hashtable<String, Object>() {
            {
                put("networkInterface", "wlp3s0");
                put(DirectoryWatcher.FILENAME, file.toURI().toString());
            }
        };
        EasyMock.expect(mockConfiguration.getProperties()).andReturn(configProps).anyTimes();
        EasyMock.expect(mockConfiguration.getPid()).andReturn(pid).anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations("(service.pid=" + pid + ")"))
                .andReturn(new Configuration[] { mockConfiguration });

        EasyMock.replay(mockBundleContext, mockConfigurationAdmin, mockBundle, mockConfiguration, sr);

        final AtomicReference<Boolean> lockedOnChecksumUpdate = new AtomicReference<>();
        final FileInstall fileInstall = new FileInstall() {
            @Override
            public void updateChecksum(File f) {
                lockedOnChecksumUpdate.set(lockRef.get().isWriteLockedByCurrentThread());
            }
        };
        final ReentrantReadWriteLock lock = fileInstall.lock;
        lockRef.set(lock);
        final ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, fileInstall );

        ci.doConfigurationEvent( new ConfigurationEvent(sr , ConfigurationEvent.CM_UPDATED, null, pid ) );

        assertEquals("networkInterface = \"wlp3s0\"", Files.readAllLines( Paths.get(file.toURI()) ).get(0));
        assertEquals("Encoding is read once to load and once to write the file under the write lock",
                Arrays.asList(Boolean.TRUE, Boolean.TRUE), lockedOnEncodingLookup);
        assertEquals("Checksum must be updated before the write lock is released", Boolean.TRUE, lockedOnChecksumUpdate.get());
        assertFalse("Write lock must be released after write-back", lock.isWriteLocked());
    }

    /**
     * FELIX-6515: a config file whose content would not change must not be touched at all.
     */
    public void testDoConfigurationEventDoesNotRewriteUnchangedFile() throws Exception
    {
        final File file = File.createTempFile("test", ".config");
        try (OutputStream os = new FileOutputStream(file)) {
            os.write("networkInterface = \"wlp3s0\"\n".getBytes("UTF-8"));
        }
        final long lastModified = 1_000_000_000L;
        assertTrue(file.setLastModified(lastModified));

        final String pid = file.getName().substring(0, file.getName().indexOf(".config"));
        final ServiceReference<ConfigurationAdmin> sr = EasyMock.createMock(ServiceReference.class);

        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject())).andReturn(null).anyTimes();

        final Dictionary<String, Object> configProps = new Hashtable<String, Object>() {
            {
                put("networkInterface", "wlp3s0");
                put(DirectoryWatcher.FILENAME, file.toURI().toString());
            }
        };
        EasyMock.expect(mockConfiguration.getProperties()).andReturn(configProps).anyTimes();
        EasyMock.expect(mockConfiguration.getPid()).andReturn(pid).anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations("(service.pid=" + pid + ")"))
                .andReturn(new Configuration[] { mockConfiguration });

        EasyMock.replay(mockBundleContext, mockConfigurationAdmin, mockBundle, mockConfiguration, sr);

        final AtomicReference<Boolean> checksumUpdated = new AtomicReference<>(false);
        final FileInstall fileInstall = new FileInstall() {
            @Override
            public void updateChecksum(File f) {
                checksumUpdated.set(true);
            }
        };
        final ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, fileInstall );

        ci.doConfigurationEvent( new ConfigurationEvent(sr , ConfigurationEvent.CM_UPDATED, null, pid ) );

        assertEquals("Unchanged file must not be modified", lastModified, file.lastModified());
        assertFalse("Checksum must not be updated for an unchanged file", checksumUpdated.get());
    }

    /**
     * FELIX-6515: if the event arrives on a thread already holding the read lock (e.g. DirectoryWatcher
     * dispatching synchronous events), attempting to acquire the write lock would deadlock. The write-back
     * must be skipped.
     */
    public void testDoConfigurationEventSkipsSaveWhenReadLockHeldByCurrentThread() throws Exception
    {
        final File file = File.createTempFile("test", ".config");
        try (OutputStream os = new FileOutputStream(file)) {
            os.write("networkInterface = \"wlp3s1\"\n".getBytes("UTF-8"));
        }
        final long lastModified = 1_000_000_000L;
        assertTrue(file.setLastModified(lastModified));

        final String pid = file.getName().substring(0, file.getName().indexOf(".config"));
        final ServiceReference<ConfigurationAdmin> sr = EasyMock.createMock(ServiceReference.class);

        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockBundleContext.getServiceReference(LogService.class)).andReturn(null).anyTimes();
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject())).andReturn(null).anyTimes();

        final Dictionary<String, Object> configProps = new Hashtable<String, Object>() {
            {
                put("networkInterface", "wlp3s0");
                put(DirectoryWatcher.FILENAME, file.toURI().toString());
            }
        };
        EasyMock.expect(mockConfiguration.getProperties()).andReturn(configProps).anyTimes();
        EasyMock.expect(mockConfiguration.getPid()).andReturn(pid).anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations("(service.pid=" + pid + ")"))
                .andReturn(new Configuration[] { mockConfiguration });

        EasyMock.replay(mockBundleContext, mockConfigurationAdmin, mockBundle, mockConfiguration, sr);

        final AtomicReference<Boolean> checksumUpdated = new AtomicReference<>(false);
        final FileInstall fileInstall = new FileInstall() {
            @Override
            public void updateChecksum(File f) {
                checksumUpdated.set(true);
            }
        };
        final ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, fileInstall );

        final AtomicReference<Throwable> error = new AtomicReference<>();
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    // Simulate the read lock already being held on this thread. This cannot happen with a
                    // spec-compliant ConfigAdmin (which must dispatch ConfigurationListener events
                    // asynchronously), but the guard must not deadlock if it ever does.
                    fileInstall.lock.readLock().lock();
                    try {
                        ci.doConfigurationEvent( new ConfigurationEvent(sr , ConfigurationEvent.CM_UPDATED, null, pid ) );
                    } finally {
                        fileInstall.lock.readLock().unlock();
                    }
                } catch (Throwable th) {
                    error.set(th);
                }
            }
        });
        t.setDaemon(true);
        t.start();
        t.join(5000);
        assertFalse("Thread holding read lock should not block or hang", t.isAlive());
        if (error.get() != null) {
            throw new AssertionError("Exception during event handling: " + error.get().getMessage());
        }

        assertEquals("File must not be modified when read lock is held by current thread",
                "networkInterface = \"wlp3s1\"\n", new String(Files.readAllBytes(Paths.get(file.toURI())), "UTF-8"));
        assertEquals("File timestamp must not change", lastModified, file.lastModified());
        assertFalse("Checksum must not be updated", checksumUpdated.get());
    }

    /**
     * FELIX-6515: lockInterruptibly() throws InterruptedException when interrupted. The interrupt flag must
     * be restored.
     */
    public void testDoConfigurationEventRestoresInterruptFlagWhenInterrupted() throws Exception
    {
        final File file = File.createTempFile("test", ".config");
        try (OutputStream os = new FileOutputStream(file)) {
            os.write("networkInterface = \"wlp3s1\"\n".getBytes("UTF-8"));
        }

        final String pid = file.getName().substring(0, file.getName().indexOf(".config"));
        final ServiceReference<ConfigurationAdmin> sr = EasyMock.createMock(ServiceReference.class);

        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockBundleContext.getServiceReference(LogService.class)).andReturn(null).anyTimes();
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject())).andReturn(null).anyTimes();

        final Dictionary<String, Object> configProps = new Hashtable<String, Object>() {
            {
                put("networkInterface", "wlp3s0");
                put(DirectoryWatcher.FILENAME, file.toURI().toString());
            }
        };
        EasyMock.expect(mockConfiguration.getProperties()).andReturn(configProps).anyTimes();
        EasyMock.expect(mockConfiguration.getPid()).andReturn(pid).anyTimes();
        EasyMock.expect(mockConfigurationAdmin.listConfigurations("(service.pid=" + pid + ")"))
                .andReturn(new Configuration[] { mockConfiguration });

        EasyMock.replay(mockBundleContext, mockConfigurationAdmin, mockBundle, mockConfiguration, sr);

        final FileInstall fileInstall = new FileInstall();
        final ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, fileInstall );

        try
        {
            Thread.currentThread().interrupt();
            ci.doConfigurationEvent( new ConfigurationEvent(sr , ConfigurationEvent.CM_UPDATED, null, pid ) );
            assertTrue("Interrupt flag must be restored when interrupted during lock acquisition", Thread.interrupted());
        }
        finally
        {
            Thread.interrupted();
        }
    }

    public void testSetConfiguration() throws Exception
    {
        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockBundleContext.getProperty(DirectoryWatcher.CONFIG_ENCODING)).andReturn(null);
        EasyMock.expect(mockBundleContext.getProperty(DirectoryWatcher.LOG_DEFAULT)).andReturn(null);
        EasyMock.expect(mockBundleContext.getProperty(DirectoryWatcher.LOG_LEVEL)).andReturn(null);
        EasyMock.expect(mockConfiguration.getProperties()).andReturn(new Hashtable<String, Object>());
        EasyMock.expect(mockConfiguration.getAttributes()).andReturn(Collections.emptySet()).times(2);
        EasyMock.expect(mockConfiguration.getPid()).andReturn("firstcfg");
        EasyMock.reportMatcher(new IArgumentMatcher()
        {
            public boolean matches( Object argument )
            {
                return ((Dictionary) argument).get("testkey").equals("testvalue");
            }

            public void appendTo(StringBuffer buffer)
            {
                buffer.append("<Dictionary check: testkey present?>");
            }
        } );
        EasyMock.expect(mockConfiguration.updateIfDifferent(new Hashtable<String, Object>())).andReturn(true);
        EasyMock.expect(mockConfigurationAdmin.listConfigurations((String) EasyMock.anyObject()))
                        .andReturn(null);
        EasyMock.expect(mockConfigurationAdmin.getConfiguration("firstcfg", "?"))
                        .andReturn(mockConfiguration);
        EasyMock.replay(mockConfiguration, mockConfigurationAdmin, mockBundleContext, mockBundle);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );

        assertTrue( ci.setConfig( new File( "src/test/resources/watched/firstcfg.cfg" ) ) );

        EasyMock.verify(mockConfiguration, mockConfigurationAdmin, mockBundleContext);
    }

    public void testShouldSaveConfig() throws Exception
    {
        final AtomicReference<Boolean> disable = new AtomicReference<Boolean>();
        final AtomicReference<Boolean> enable = new AtomicReference<Boolean>();

        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockBundleContext.getProperty(DirectoryWatcher.DISABLE_CONFIG_SAVE)).andAnswer(
                new IAnswer<String>() {
                    public String answer() throws Throwable {
                        return disable.get() != null ? disable.get().toString() : null;
                    }
                }
        ).anyTimes();
        EasyMock.expect(mockBundleContext.getProperty(DirectoryWatcher.ENABLE_CONFIG_SAVE)).andAnswer(
                new IAnswer<String>() {
                    public String answer() throws Throwable {
                        return enable.get() != null ? enable.get().toString() : null;
                    }
                }
        ).anyTimes();
        EasyMock.replay(mockConfiguration, mockConfigurationAdmin, mockBundleContext, mockBundle);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );

        disable.set(null);
        enable.set(null);
        assertTrue( ci.shouldSaveConfig() );

        disable.set(Boolean.FALSE);
        enable.set(null);
        assertFalse( ci.shouldSaveConfig() );

        disable.set(Boolean.TRUE);
        enable.set(null);
        assertTrue( ci.shouldSaveConfig() );

        disable.set(null);
        enable.set(Boolean.FALSE);
        assertFalse( ci.shouldSaveConfig() );

        disable.set(Boolean.FALSE);
        enable.set(Boolean.FALSE);
        assertFalse( ci.shouldSaveConfig() );

        disable.set(Boolean.TRUE);
        enable.set(Boolean.FALSE);
        assertFalse( ci.shouldSaveConfig() );

        disable.set(null);
        enable.set(Boolean.TRUE);
        assertTrue( ci.shouldSaveConfig() );

        disable.set(Boolean.FALSE);
        enable.set(Boolean.TRUE);
        assertTrue( ci.shouldSaveConfig() );

        disable.set(Boolean.TRUE);
        enable.set(Boolean.TRUE);
        assertTrue( ci.shouldSaveConfig() );

        EasyMock.verify(mockConfiguration, mockConfigurationAdmin, mockBundleContext);
    }

    public void testSetREAD_ONLYFromFilePermissions() throws Exception
    {
        final File file = File.createTempFile("test", ".config");
        try (OutputStream os = new FileOutputStream(file)) {
            os.write("networkInterface = \"wlp3s1\"\n".getBytes("UTF-8"));
        }
        file.setReadOnly();

        String pid = file.getName().substring(0, file.getName().indexOf(".config"));

        ServiceReference<ConfigurationAdmin> sr = EasyMock.createMock(ServiceReference.class);

        EasyMock.expect(mockBundleContext.getBundle()).andReturn(mockBundle).anyTimes();
        EasyMock.expect(mockBundle.loadClass(ConfigurationAttribute.class.getName())).andReturn((Class)ConfigurationAttribute.class).anyTimes();
        EasyMock.expect(mockBundleContext.getProperty((String) EasyMock.anyObject()))
                .andReturn(null)
                .anyTimes();

        final Configuration cachingPersistenceConfiguration = EasyMock.createMock(Configuration.class);
        EasyMock.expect(cachingPersistenceConfiguration.getAttributes()).andReturn(
            Collections.singleton(ConfigurationAttribute.READ_ONLY)).anyTimes();
        cachingPersistenceConfiguration.addAttributes(new ConfigurationAttribute[] {ConfigurationAttribute.READ_ONLY});
        cachingPersistenceConfiguration.removeAttributes(EasyMock.anyObject(ConfigurationAttribute[].class));
        EasyMock.expectLastCall().times(2);

        final Dictionary<String, Object> cachedProps = new Hashtable<String, Object>() {
            {
                put("networkInterface", "wlp3s0");
                put(DirectoryWatcher.FILENAME, file.toURI().toString());
            }
        };

        EasyMock.expect(cachingPersistenceConfiguration.getPid())
                .andReturn(pid).times(4);
        EasyMock.expect(cachingPersistenceConfiguration.getProperties())
                .andReturn(cachedProps)
                .anyTimes();

        EasyMock.expect(mockConfigurationAdmin.getConfiguration(pid, "?"))
                .andReturn(cachingPersistenceConfiguration)
                .anyTimes();

        EasyMock.expect(mockConfigurationAdmin.getConfiguration(pid, null))
                .andReturn(cachingPersistenceConfiguration)
                .anyTimes();

        final Configuration newConfiguration = EasyMock.createMock(Configuration.class);
        EasyMock.expect(mockConfigurationAdmin.listConfigurations((String) EasyMock.anyObject()))
                .andReturn(new Configuration[] { newConfiguration }).times(2);
        EasyMock.expect(newConfiguration.getPid())
                .andReturn(pid).times(2);

        final Capture<Dictionary<String, Object>> props = new Capture<>();
        EasyMock.expect(cachingPersistenceConfiguration.updateIfDifferent(EasyMock.capture(props)));
        EasyMock.expectLastCall()
                .andAnswer(new IAnswer<Boolean>() {
                    @Override
                    public Boolean answer() throws Throwable {

                        cachedProps.put("networkInterface", props.getValue().get("networkInterface"));

                        return Boolean.TRUE;
                   }
               }).anyTimes();

        EasyMock.replay(mockBundleContext, mockConfigurationAdmin, mockBundle, cachingPersistenceConfiguration, newConfiguration, sr);

        ConfigInstaller ci = new ConfigInstaller( mockBundleContext, mockConfigurationAdmin, new FileInstall() );

        ci.install(file);

        file.setWritable(true);

        ci.install(file);

        EasyMock.verify(mockBundleContext, mockConfigurationAdmin, mockBundle, cachingPersistenceConfiguration, newConfiguration, sr);
    }

}
