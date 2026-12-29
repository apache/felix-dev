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
package org.apache.felix.webconsole.internal.configuration;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;

import org.apache.felix.webconsole.internal.Util;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceReference;

/**
 * Finds the service properties which hold a password: those which the metatype
 * declares as Password, and those found by the secret heuristics.
 */
public class ServicePasswords {

    /** The service properties which may name the configuration, the last one is the default PID of a component */
    private static final String[] PID_PROPERTIES = { Constants.SERVICE_PID, "service.factoryPid", "component.name" };

    /**
     * Returns the names of the properties whose value must not be displayed.
     * The metatype is looked up in the bundle which registered the service.
     *
     * @param bundleContext The bundle context used to get the metatype service
     * @param service The service
     * @return The property names, a set which ignores the case, empty if there are none
     */
    public static Set<String> getPropertyNames( final BundleContext bundleContext, final ServiceReference<?> service ) {
        // the names of service properties are not case-sensitive
        final Set<String> names = new TreeSet<>( String.CASE_INSENSITIVE_ORDER );
        for ( final String key : service.getPropertyKeys() ) {
            if ( MetaTypeSupport.isPasswordProperty( key ) ) {
                names.add( key );
            }
        }

        final Set<String> pids = new HashSet<>();
        for ( final String property : PID_PROPERTIES ) {
            final String[] values = Util.toStringArray( service.getProperty( property ) );
            if ( values != null ) {
                pids.addAll( Arrays.asList( values ) );
            }
        }

        final ServiceReference<?> msr = pids.isEmpty() ? null
                : bundleContext.getServiceReference( ConfigManager.META_TYPE_NAME );
        final Object metaTypeService = msr == null ? null : bundleContext.getService( msr );
        if ( metaTypeService != null ) {
            try {
                final MetaTypeServiceSupport support = new MetaTypeServiceSupport( bundleContext, metaTypeService );
                for ( final String pid : pids ) {
                    names.addAll( MetaTypeServiceSupport.getPasswordIds(
                            support.getObjectClassDefinition( service.getBundle(), pid, null ) ) );
                }
            } finally {
                bundleContext.ungetService( msr );
            }
        }
        return names;
    }
}
