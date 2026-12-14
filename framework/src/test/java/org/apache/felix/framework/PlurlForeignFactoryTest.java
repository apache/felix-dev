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
package org.apache.felix.framework;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.Constants;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What happens when something else in the JVM has already installed a
 * {@link java.net.URLStreamHandlerFactory} before the framework starts (FELIX-6759).
 * <p>
 * Before the move to plurl the framework cleared the private factory field of
 * {@link URL} and took the singleton over, so it always won. plurl uses the supported
 * {@code URL.setURLStreamHandlerFactory} instead, which a JVM accepts only once, so a
 * host that installed its own factory first (Tomcat does, for example) now decides
 * whether the framework gets any URL handling at all.
 * <p>
 * The factory is JVM static and cannot be removed again, so the scenario runs in a
 * child JVM; in this JVM it would leak into every other test of the suite.
 */
class PlurlForeignFactoryTest
{
    @Test
    void frameworkStartsAndReportsWhatHappensWhenAForeignFactoryWasInstalledFirst() throws Exception
    {
        Map<String, String> result = runChild(true);
        Map<String, String> withoutOpens = runChild(false);
        System.out.println("Without --add-opens: " + withoutOpens);

        // Pin the facts that must hold whatever the outcome for the framework's own
        // URLs, so a regression in either direction is noticed.
        assertThat(result.get("STARTED")).as("framework start").isEqualTo("true");
        assertThat(result.get("FOREIGN_FACTORY_STILL_USED"))
            .as("the host's own factory keeps working").isEqualTo("true");

        System.out.println("Foreign factory installed first: " + result);

        // With java.net opened, plurl replaces the host's factory and chains to it, so
        // URLs parsed from a string resolve and the host's own protocols keep working.
        assertThat(result.get("PLURL_REGISTERED")).isEqualTo("true");
        assertThat(result.get("BUNDLE_URL_PARSED_FROM_STRING")).isEqualTo("hello");

        // Without it the framework still starts and the host's factory is untouched,
        // but it registers nothing: URLs it creates itself still read, a bundle: URL
        // parsed from a string does not. This pins the limitation the release notes
        // describe, it is not an endorsement of it.
        assertThat(withoutOpens.get("STARTED")).isEqualTo("true");
        assertThat(withoutOpens.get("FOREIGN_FACTORY_STILL_USED")).isEqualTo("true");
        assertThat(withoutOpens.get("PLURL_REGISTERED")).isEqualTo("false");
        assertThat(withoutOpens.get("BUNDLE_ENTRY_READ")).isEqualTo("hello");
        assertThat(withoutOpens.get("BUNDLE_URL_PARSED_FROM_STRING"))
            .contains("unknown protocol: bundle");
    }

    private static Map<String, String> runChild(boolean addOpens) throws Exception
    {
        List<String> cmd = new ArrayList<>();
        cmd.add(new File(System.getProperty("java.home"), "bin/java").getPath());
        cmd.add("-cp");
        cmd.add(System.getProperty("java.class.path"));
        if (addOpens)
        {
            cmd.add("--add-opens=java.base/java.net=ALL-UNNAMED");
        }
        cmd.add(Child.class.getName());

        Process process = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = process.getInputStream())
        {
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) > 0;)
            {
                out.write(buf, 0, n);
            }
        }
        process.waitFor();
        String output = new String(out.toByteArray(), StandardCharsets.UTF_8);
        System.out.println("---- child output ----\n" + output + "----------------------");

        Map<String, String> result = new HashMap<>();
        for (String line : output.split("\\R"))
        {
            if (line.startsWith("RESULT "))
            {
                String[] kv = line.substring("RESULT ".length()).split("=", 2);
                result.put(kv[0], kv.length > 1 ? kv[1] : "");
            }
        }
        return result;
    }

    /** Runs in the child JVM. */
    public static class Child
    {
        public static void main(String[] args) throws Exception
        {
            final int[] foreignCalls = { 0 };
            URL.setURLStreamHandlerFactory(protocol ->
            {
                if ("foreign".equals(protocol))
                {
                    foreignCalls[0]++;
                    return new URLStreamHandler()
                    {
                        @Override
                        protected URLConnection openConnection(URL u) throws IOException
                        {
                            throw new IOException("foreign handler reached");
                        }
                    };
                }
                return null;
            });

            File cache = Files.createTempDirectory("felix-cache").toFile();
            Map<String, Object> params = new HashMap<>();
            params.put(Constants.FRAMEWORK_STORAGE, cache.getAbsolutePath());
            Felix felix = new Felix(params);
            felix.init();
            felix.start();
            report("STARTED", "true");
            report("PLURL_REGISTERED", String.valueOf(URLHandlers.getPlurlHandlers(felix) != null));

            report("FOREIGN_FACTORY_STILL_USED", foreignUrlReachesForeignHandler(foreignCalls));

            // A bundle resource URL, which is what the framework's own handler serves.
            File jar = new File(cache, "res.jar");
            Manifest mf = new Manifest();
            mf.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
            mf.getMainAttributes().putValue("Bundle-ManifestVersion", "2");
            mf.getMainAttributes().putValue("Bundle-SymbolicName", "res");
            try (JarOutputStream jos = new JarOutputStream(new FileOutputStream(jar), mf))
            {
                jos.putNextEntry(new JarEntry("hello.txt"));
                jos.write("hello".getBytes(StandardCharsets.UTF_8));
                jos.closeEntry();
            }
            try
            {
                Bundle b = felix.getBundleContext().installBundle(jar.toURI().toString());
                b.start();
                URL res = b.getEntry("hello.txt");
                report("BUNDLE_ENTRY_URL", String.valueOf(res));
                try (InputStream in = res.openStream())
                {
                    report("BUNDLE_ENTRY_READ", new String(readAll(in), StandardCharsets.UTF_8));
                }
                try
                {
                    // A URL a third party parses from a string, so the framework's own
                    // handler is not passed in and the JVM factory has to supply it.
                    URL parsed = new URL(res.toExternalForm());
                    try (InputStream in = parsed.openStream())
                    {
                        report("BUNDLE_URL_PARSED_FROM_STRING", new String(readAll(in), StandardCharsets.UTF_8));
                    }
                }
                catch (Throwable t)
                {
                    report("BUNDLE_URL_PARSED_FROM_STRING", "FAILED " + t);
                }
            }
            catch (Throwable t)
            {
                report("BUNDLE_ENTRY_READ", "FAILED " + t);
            }

            felix.stop();
            felix.waitForStop(10000);
            System.exit(0);
        }

        private static String foreignUrlReachesForeignHandler(int[] foreignCalls)
        {
            try
            {
                new URL("foreign:x").openConnection();
                return "false";
            }
            catch (IOException ex)
            {
                return String.valueOf("foreign handler reached".equals(ex.getMessage()) && foreignCalls[0] > 0);
            }
            catch (Throwable t)
            {
                return "FAILED " + t;
            }
        }

        private static byte[] readAll(InputStream in) throws IOException
        {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            for (int n; (n = in.read(buf)) > 0;)
            {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }

        private static void report(String key, String value)
        {
            System.out.println("RESULT " + key + "=" + value);
        }
    }
}
