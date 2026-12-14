# Changelog

All notable changes to the `org.apache.felix.http.jetty12` bundle are documented in this file.

## 2.0.12

### Changed

- Jetty is now stopped as soon as the framework starts to shut down, before any other bundle is stopped and before the servlets are unregistered. Previously Jetty kept accepting requests while the rest of the application was already stopping, and active requests could be cut off, so the graceful stop timeout had no effect. ([FELIX-6899](https://issues.apache.org/jira/browse/FELIX-6899))
- An exception thrown by a servlet or filter after the response has been committed is no longer logged by Felix at error level; it is propagated to Jetty, which aborts the response and logs client disconnects at debug level. A truncated response no longer looks complete to the client. ([FELIX-6900](https://issues.apache.org/jira/browse/FELIX-6900))
- Updated embedded Jetty to **12.1.16** (was 12.1.15). ([FELIX-6897](https://issues.apache.org/jira/browse/FELIX-6897))
- Updated embedded Jetty to **12.1.15** (was 12.1.14). ([FELIX-6878](https://issues.apache.org/jira/browse/FELIX-6878))

## 2.0.1 - 2.0.10

### Removed

- Configuration property `org.apache.felix.jetty.gzip.inflateBufferSize` removed. The new Jetty `CompressionHandler` API has no equivalent knob, so the property had no effect after the migration off the deprecated `GzipHandler`. Decompression behaviour now follows `CompressionHandler` defaults. ([FELIX-6832](https://issues.apache.org/jira/browse/FELIX-6832))

### Changed

- Updated embedded Jetty to **12.1.14** (was 12.1.13). ([FELIX-6867](https://issues.apache.org/jira/browse/FELIX-6867))
- Updated embedded Jetty to **12.1.13** (was 12.1.12). ([FELIX-6860](https://issues.apache.org/jira/browse/FELIX-6860))
- Updated embedded Jetty to **12.1.12** (was 12.1.11). ([FELIX-6856](https://issues.apache.org/jira/browse/FELIX-6856))
- Updated embedded Jetty to **12.1.11** (was 12.1.10). ([FELIX-6848](https://issues.apache.org/jira/browse/FELIX-6848))
- Updated embedded Jetty to **12.1.10** (was 12.1.9). ([FELIX-6834](https://issues.apache.org/jira/browse/FELIX-6834))
- Migrated from the deprecated `org.eclipse.jetty.server.handler.gzip.GzipHandler` to `CompressionHandler` + `GzipCompression` + `CompressionConfig` (Jetty 12.1 compression API). All include/exclude lists (methods, paths, mime types), min compress size, and sync flush are preserved. ([FELIX-6832](https://issues.apache.org/jira/browse/FELIX-6832))
- Replaced deprecated `VirtualThreadPool.setMaxThreads` / `getMaxThreads` with `setMaxConcurrentTasks` / `getMaxConcurrentTasks`. ([FELIX-6832](https://issues.apache.org/jira/browse/FELIX-6832))

### Added

- New dependency on `org.eclipse.jetty.compression:jetty-compression-server`.

## 2.0.0

### Changed

- Updated embedded Jetty to **12.1.9** (was 12.0.x). ([FELIX-6750](https://issues.apache.org/jira/browse/FELIX-6750))
- Migrated from Jakarta EE10 to **Jakarta EE11**: the bundle now imports the `org.eclipse.jetty.ee11.servlet.*` packages and depends on `jetty-ee11-servlet` (was `jetty-ee10-servlet`). Jakarta Servlet API moves to **6.1**. ([FELIX-6750](https://issues.apache.org/jira/browse/FELIX-6750))
  - An EE10 variant on Jetty 12.1.9 is maintained on the [`http.jetty12.ee10`](https://github.com/apache/felix-dev/tree/http.jetty12.ee10) branch for consumers that cannot yet move to EE11.
- Updated `maven-bundle-plugin` to 6.0.2.

### Added

- New dependencies on `org.eclipse.jetty.compression:jetty-compression-gzip` and `org.eclipse.jetty.compression:jetty-compression-common`, reflecting the Jetty 12.1 split of compression into separate modules.
