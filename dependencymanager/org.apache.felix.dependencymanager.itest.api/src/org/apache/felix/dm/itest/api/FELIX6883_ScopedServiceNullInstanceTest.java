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

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.apache.felix.dm.Component;
import org.apache.felix.dm.Component.ServiceScope;
import org.apache.felix.dm.ComponentState;
import org.apache.felix.dm.DependencyManager;
import org.apache.felix.dm.itest.util.TestBase;
import org.junit.Assert;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.ServiceException;
import org.osgi.framework.ServiceObjects;
import org.osgi.framework.ServiceReference;

/**
 * Validates that when no instance can be created for a scoped service, the internal component which has been
 * started for the consumer is stopped, and does not keep on tracking its dependencies.
 */
public class FELIX6883_ScopedServiceNullInstanceTest extends TestBase {

    @Override
    public void frameworkEvent(FrameworkEvent event) {
        // The framework reports the exception thrown when the instance can't be created: this error is expected.
        if (! (event.getThrowable() instanceof ServiceException)) {
            super.frameworkEvent(event);
        }
    }

    public void testComponentIsStoppedWhenFactoryReturnsNull() {
        DependencyManager m = getDM();
        List<ComponentState> states = new CopyOnWriteArrayList<>();

        m.add(m.createComponent()
            .setInterface(Dependency.class.getName(), null)
            .setImplementation(new Dependency() {}));

        // The listener is only notified about the components created for the consumers, not about the prototype itself.
        m.add(m.createComponent()
            .setScope(ServiceScope.PROTOTYPE)
            .setFactory(new NullFactory(), "create")
            .setInterface(Service.class.getName(), null)
            .add(m.createServiceDependency().setRequired(true).setService(Dependency.class))
            .add((Component c, ComponentState state) -> states.add(state)));

        ServiceReference<Service> ref = context.getServiceReference(Service.class);
        Assert.assertNotNull("provider service not registered", ref);
        ServiceObjects<Service> objects = context.getServiceObjects(ref);

        Assert.assertNull("unexpected instance", objects.getService());
        Assert.assertTrue("component not started: " + states, states.contains(ComponentState.TRACKING_OPTIONAL));
        Assert.assertEquals("component not stopped: " + states, ComponentState.INACTIVE, states.get(states.size() - 1));
    }

    public interface Service {
    }

    public interface Dependency {
    }

    public static class NullFactory {
        public Service create() {
            return null;
        }
    }
}
