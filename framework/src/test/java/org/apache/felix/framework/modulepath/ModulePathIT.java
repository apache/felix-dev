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
package org.apache.felix.framework.modulepath;

import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.osgi.framework.Constants;
import org.osgi.framework.launch.Framework;
import org.osgi.framework.launch.FrameworkFactory;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the packaged framework jar as a named module. This is an integration test
 * because the module descriptor is only added to the jar in the package phase.
 */
class ModulePathIT
{
    @Test
    void registersUrlHandlersOnTheModulePath(@TempDir Path dir) throws Exception
    {
        Path output = dir.resolve("output.txt");
        Process process = new ProcessBuilder(
            Path.of(System.getProperty("java.home"), "bin", "java").toString(),
            "-cp", Path.of("target", "test-classes").toAbsolutePath().toString(),
            "-p", System.getProperty("framework.jar"),
            "--add-modules", "org.apache.felix.framework",
            Launcher.class.getName())
            .directory(dir.toFile())
            .redirectErrorStream(true)
            .redirectOutput(output.toFile())
            .start();
        try
        {
            assertThat(process.waitFor(60, TimeUnit.SECONDS)).isTrue();
        }
        finally
        {
            process.destroyForcibly();
        }

        assertThat(Files.readString(output, StandardCharsets.ISO_8859_1))
            .doesNotContain("Unable to register this framework with plurl")
            .contains("module: org.apache.felix.framework", "bundle URL parsed");
        assertThat(process.exitValue()).isZero();
    }

    public static class Launcher
    {
        public static void main(String[] args) throws Exception
        {
            Framework framework = ServiceLoader.load(FrameworkFactory.class).findFirst().get()
                .newFramework(Map.of(Constants.FRAMEWORK_STORAGE, "cache"));
            framework.start();
            try
            {
                System.out.println("module: " + framework.getClass().getModule().getName());
                new URL("bundle://0.0:1/resource");
                System.out.println("bundle URL parsed");
            }
            finally
            {
                framework.stop();
                framework.waitForStop(10000);
            }
        }
    }
}
