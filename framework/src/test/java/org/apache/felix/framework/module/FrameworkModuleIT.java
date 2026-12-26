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
package org.apache.felix.framework.module;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.Constants;
import org.osgi.framework.launch.Framework;
import org.osgi.framework.launch.FrameworkFactory;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Starts the packaged framework as a named module, on the module path (FELIX-6904).
 * <p>
 * The module descriptor is only added to the jar in the package phase, so the unit
 * tests run the framework in the unnamed module, where a missing directive goes
 * unnoticed. The framework is started in a child JVM, as this JVM has it on the class
 * path. The child is in a package of its own because a package of a named module is
 * never loaded from the class path.
 */
class FrameworkModuleIT
{
    @Test
    void frameworkHandlesItsUrlsAsNamedModule() throws Exception
    {
        Process process = new ProcessBuilder(
            new File(System.getProperty("java.home"), "bin/java").getPath(),
            "--module-path", System.getProperty("project.bundle.file"),
            "--add-modules", "org.apache.felix.framework",
            "-cp", new File(Child.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getPath(),
            Child.class.getName()).redirectErrorStream(true).start();
        String output;
        try (InputStream in = process.getInputStream())
        {
            output = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }

        assertThat(process.waitFor()).as(output).isZero();
        assertThat(output)
            .contains("MODULE=org.apache.felix.framework")
            .contains("BUNDLE_URL_PARSED_FROM_STRING=hello");
    }

    /** Runs in the child JVM. */
    public static class Child
    {
        public static void main(String[] args)
        {
            // Exits either way: a started framework keeps the JVM alive.
            try
            {
                run();
                System.exit(0);
            }
            catch (Throwable t)
            {
                t.printStackTrace();
                System.exit(1);
            }
        }

        private static void run() throws Exception
        {
            File cache = Files.createTempDirectory("felix-cache").toFile();
            Map<String, String> params = new HashMap<>();
            params.put(Constants.FRAMEWORK_STORAGE, cache.getAbsolutePath());
            Framework framework = ServiceLoader.load(FrameworkFactory.class).iterator().next().newFramework(params);
            System.out.println("MODULE=" + framework.getClass().getModule().getName());
            framework.start();

            File jar = new File(cache, "res.jar");
            Manifest mf = new Manifest();
            mf.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
            mf.getMainAttributes().putValue(Constants.BUNDLE_MANIFESTVERSION, "2");
            mf.getMainAttributes().putValue(Constants.BUNDLE_SYMBOLICNAME, "res");
            try (JarOutputStream jos = new JarOutputStream(new FileOutputStream(jar), mf))
            {
                jos.putNextEntry(new JarEntry("hello.txt"));
                jos.write("hello".getBytes(StandardCharsets.UTF_8));
                jos.closeEntry();
            }
            Bundle bundle = framework.getBundleContext().installBundle(jar.toURI().toString());

            // Parsed from a string, so the handler has to come from the JVM factory the
            // framework registers.
            URL parsed = new URL(bundle.getEntry("hello.txt").toExternalForm());
            try (InputStream in = parsed.openStream())
            {
                System.out.println("BUNDLE_URL_PARSED_FROM_STRING="
                    + new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }

            framework.stop();
            framework.waitForStop(10000);
        }
    }
}
