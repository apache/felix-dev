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
package org.apache.felix.dm.itest.api;

import java.io.IOException;
import java.util.Arrays;
import java.util.Dictionary;
import java.util.Hashtable;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import org.apache.felix.dm.Component;
import org.apache.felix.dm.Component.ServiceScope;
import org.apache.felix.dm.itest.util.TestBase;
import org.junit.Assert;
import org.osgi.framework.ServiceObjects;
import org.osgi.framework.ServiceReference;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;

/**
 * Validates that a scoped (prototype or bundle) service having a configuration dependency is fully
 * configured and started when getService() returns, and that the live instances then receive the
 * configuration updates.
 */
public class FELIX6883_ScopedServiceWithConfigurationTest extends TestBase {
    // Unique per test, so that the asynchronous deletion of the configuration of a previous test cannot reach the next one.
    private final String m_pid = "FELIX6883_ScopedServiceWithConfigurationTest.pid." + System.nanoTime();
    private Configuration m_conf;

    @Override
    public void setUp() throws Exception {
        super.setUp();
        ServiceReference<ConfigurationAdmin> ref = context.getServiceReference(ConfigurationAdmin.class);
        m_conf = context.getService(ref).getConfiguration(m_pid, null);
    }

    @Override
    public void tearDown() throws Exception {
        try {
            clearComponents(); // also releases the service instances
            if (m_conf != null) {
                m_conf.delete();
            }
        } finally {
            super.tearDown();
        }
    }

    public void testPrototypeScope() throws Exception {
        updateConfiguration("v1");
        getDM().add(createProvider(ServiceScope.PROTOTYPE));
        ServiceObjects<Service> objects = context.getServiceObjects(waitForReference());

        // No wait: the instance must be configured and started when getService() returns.
        ServiceImpl s1 = (ServiceImpl) objects.getService();
        assertStarted(s1, "v1", 1);

        // A live instance receives the updates, and a new instance directly gets the latest configuration.
        updateConfiguration("v2");
        waitFor(() -> "v2".equals(s1.m_testkey), "live instance not updated");
        assertStarted(s1, "v2", 2);
        ServiceImpl s2 = (ServiceImpl) objects.getService();
        ServiceImpl s3 = (ServiceImpl) objects.getService();
        assertStarted(s2, "v2", 1);
        assertStarted(s3, "v2", 1);

        // All live instances are updated, but not a released one.
        objects.ungetService(s1);
        updateConfiguration("v3");
        waitFor(() -> "v3".equals(s2.m_testkey) && "v3".equals(s3.m_testkey), "live instances not updated");
        assertStarted(s2, "v3", 2);
        assertStarted(s3, "v3", 2);
        assertStarted(s1, "v2", 2);
    }

    public void testBundleScope() throws Exception {
        updateConfiguration("v1");
        getDM().add(createProvider(ServiceScope.BUNDLE));
        assertStarted((ServiceImpl) context.getService(waitForReference()), "v1", 1);
    }

    public void testConsumerStartedBeforeConfiguration() throws Exception {
        Consumer consumer = new Consumer();
        getDM().add(createProvider(ServiceScope.PROTOTYPE));
        getDM().add(getDM().createComponent()
            .setImplementation(consumer)
            .add(getDM().createServiceDependency().setService(Service.class).setRequired(true)));

        // The consumer gets its instance while the provider is handling its initial configuration.
        updateConfiguration("v1");
        waitFor(() -> consumer.m_started, "consumer not started");
        assertStarted((ServiceImpl) consumer.m_service, "v1", 1);
    }

    public void testConfigurationRemoved() throws Exception {
        Consumer consumer = new Consumer();
        updateConfiguration("v1");
        getDM().add(createProvider(ServiceScope.PROTOTYPE));
        getDM().add(getDM().createComponent()
            .setImplementation(consumer)
            .add(getDM().createServiceDependency().setService(Service.class).setRequired(true)));
        waitFor(() -> consumer.m_started, "consumer not started");
        ServiceImpl s = (ServiceImpl) consumer.m_service;

        // The instance is stopped once the consumer does not use it anymore, without being called with a null configuration.
        m_conf.delete();
        m_conf = null;
        waitFor(() -> s.m_events.contains("stop"), "instance not stopped");
        Assert.assertEquals(Arrays.asList("consumer stop", "stop"), s.m_events);
    }

    private Component createProvider(ServiceScope scope) {
        return getDM().createComponent()
            .setScope(scope)
            .setImplementation(ServiceImpl.class)
            .setInterface(Service.class.getName(), null)
            .add(getDM().createConfigurationDependency().setPid(m_pid));
    }

    private void updateConfiguration(String value) throws IOException {
        Dictionary<String, Object> props = new Hashtable<>();
        props.put("testkey", value);
        m_conf.update(props);
    }

    private ServiceReference<Service> waitForReference() throws InterruptedException {
        waitFor(() -> context.getServiceReference(Service.class) != null, "provider service not registered");
        return context.getServiceReference(Service.class);
    }

    private static void assertStarted(ServiceImpl s, String expectedValue, int expectedUpdatedCount) {
        Assert.assertNotNull("scoped instance not returned", s);
        Assert.assertTrue("scoped instance not started", s.m_started);
        Assert.assertEquals(expectedValue, s.m_testkey);
        Assert.assertEquals("unexpected number of updated calls", expectedUpdatedCount, s.m_updatedCount.get());
    }

    private static void waitFor(BooleanSupplier condition, String message) throws InterruptedException {
        long end = System.currentTimeMillis() + 5000;
        while (!condition.getAsBoolean()) {
            Assert.assertTrue(message, System.currentTimeMillis() < end);
            Thread.sleep(10);
        }
    }

    public interface Service {
    }

    public static class ServiceImpl implements Service {
        final List<String> m_events = new CopyOnWriteArrayList<>();
        final AtomicInteger m_updatedCount = new AtomicInteger();
        volatile String m_testkey;
        volatile boolean m_started;

        void updated(Dictionary<String, Object> conf) {
            if (conf == null) {
                m_events.add("updated(null)");
                return;
            }
            m_testkey = (String) conf.get("testkey");
            m_updatedCount.incrementAndGet();
        }

        void start() {
            m_started = true;
        }

        void stop() {
            m_events.add("stop");
        }
    }

    public static class Consumer {
        volatile Service m_service; // injected by DM before start()
        volatile boolean m_started;

        void start() {
            m_started = true;
        }

        void stop() {
            ((ServiceImpl) m_service).m_events.add("consumer stop");
        }
    }
}
