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
package org.apache.felix.dm.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.felix.dm.Logger;
import org.junit.Assert;
import org.junit.Test;
import org.osgi.framework.ServiceReference;

/**
 * Multithreaded stress tests for {@link DispatchExecutor}: tasks of a queue must be executed serially
 * (never concurrently, with safe publication between executing threads), in FIFO order for a given
 * producer, none must be lost, and tasks scheduled from the thread executing the queue must run inline.
 */
public class FELIX6893_DispatchExecutorTortureTest {
    private static final int TIMEOUT_SEC = 60;
    private static final int PRODUCERS = 8;
    private static final int TASKS_PER_PRODUCER = 20_000;

    /**
     * Checks, from inside the tasks, the invariants of a DispatchExecutor. Fields other than
     * {@code active} and {@code failure} are deliberately NOT thread safe: they are only accessed from
     * tasks, so a broken serialization (or a missing memory barrier between two executing threads)
     * would corrupt them.
     */
    static class Checker {
        final AtomicInteger active = new AtomicInteger();
        final AtomicReference<String> failure = new AtomicReference<>();
        final long[] lastSeq;
        int executed;
        long sum;

        Checker(int producers) {
            lastSeq = new long[producers];
            java.util.Arrays.fill(lastSeq, -1);
        }

        void fail(String msg) {
            failure.compareAndSet(null, msg);
        }

        /** Body of an "outer" task submitted by a producer. */
        void outer(int producer, long seq) {
            if (active.incrementAndGet() != 1) {
                fail("tasks executed concurrently");
            }
            if (lastSeq[producer] >= seq) {
                fail("FIFO violated for producer " + producer + ": " + seq + " after " + lastSeq[producer]);
            }
            lastSeq[producer] = seq;
            executed++;
            sum += seq;
            active.decrementAndGet();
        }

        void assertOk() {
            Assert.assertNull(failure.get(), failure.get());
        }
    }

    /** A logger which prints nothing: some tests make tasks fail on purpose. */
    private static Logger logger() {
        return new Logger(null) {
            @Override
            protected void doLog(ServiceReference sr, int level, String msg, Throwable throwable) {
            }
        };
    }

    private static ExecutorService pool(int threads) {
        return Executors.newFixedThreadPool(threads);
    }

    /** Stops the pool and waits until all its threads have terminated. */
    private static void shutdown(ExecutorService pool) throws InterruptedException {
        pool.shutdownNow();
        Assert.assertTrue("threadpool did not terminate", pool.awaitTermination(TIMEOUT_SEC, TimeUnit.SECONDS));
    }

    private static void await(CountDownLatch latch, String what) throws InterruptedException {
        Assert.assertTrue("timeout waiting for " + what, latch.await(TIMEOUT_SEC, TimeUnit.SECONDS));
    }

    private static void runProducers(int count, ProducerBody body) throws Exception {
        CyclicBarrier start = new CyclicBarrier(count);
        List<Thread> threads = new ArrayList<>();
        AtomicReference<Throwable> error = new AtomicReference<>();
        for (int i = 0; i < count; i++) {
            final int id = i;
            Thread t = new Thread(() -> {
                try {
                    start.await();
                    body.run(id);
                } catch (Throwable e) {
                    error.compareAndSet(null, e);
                }
            }, "producer-" + i);
            threads.add(t);
            t.start();
        }
        for (Thread t : threads) {
            t.join(TimeUnit.SECONDS.toMillis(TIMEOUT_SEC));
            Assert.assertFalse("producer still running", t.isAlive());
        }
        if (error.get() != null) {
            throw new AssertionError("producer failed", error.get());
        }
    }

    interface ProducerBody {
        void run(int producer) throws Exception;
    }

    private static long expectedSum() {
        long n = TASKS_PER_PRODUCER;
        return PRODUCERS * (n * (n - 1) / 2);
    }

    /** All the tasks go through the threadpool, from many producers. */
    @Test
    public void testSerializationThreadpool() throws Exception {
        ExecutorService pool = pool(4);
        try {
            DispatchExecutor exec = new DispatchExecutor(pool, logger());
            Checker checker = new Checker(PRODUCERS);
            CountDownLatch done = new CountDownLatch(PRODUCERS * TASKS_PER_PRODUCER);
            runProducers(PRODUCERS, p -> {
                for (long seq = 0; seq < TASKS_PER_PRODUCER; seq++) {
                    final long s = seq;
                    exec.execute(() -> {
                        checker.outer(p, s);
                        done.countDown();
                    }, true);
                }
            });
            await(done, "tasks");
            checker.assertOk();
            Assert.assertEquals(PRODUCERS * TASKS_PER_PRODUCER, checker.executed);
            Assert.assertEquals(expectedSum(), checker.sum);
        } finally {
            shutdown(pool);
        }
    }

    /**
     * Producers randomly choose between the threadpool and the caller thread (bypass), so the queue
     * is constantly handed over between pool threads and producer threads.
     */
    @Test
    public void testSerializationMixedThreadpoolAndCallerThread() throws Exception {
        ExecutorService pool = pool(4);
        try {
            DispatchExecutor exec = new DispatchExecutor(pool, logger());
            Checker checker = new Checker(PRODUCERS);
            CountDownLatch done = new CountDownLatch(PRODUCERS * TASKS_PER_PRODUCER);
            runProducers(PRODUCERS, p -> {
                ThreadLocalRandom rnd = ThreadLocalRandom.current();
                for (long seq = 0; seq < TASKS_PER_PRODUCER; seq++) {
                    final long s = seq;
                    exec.execute(() -> {
                        checker.outer(p, s);
                        done.countDown();
                    }, rnd.nextBoolean());
                }
            });
            await(done, "tasks");
            checker.assertOk();
            Assert.assertEquals(PRODUCERS * TASKS_PER_PRODUCER, checker.executed);
            Assert.assertEquals(expectedSum(), checker.sum);
        } finally {
            shutdown(pool);
        }
    }

    /**
     * Only caller threads execute the queue (no threadpool): one producer runs the queue while the
     * others just enqueue.
     */
    @Test
    public void testSerializationCallerThreadsOnly() throws Exception {
        ExecutorService pool = pool(1);
        try {
            DispatchExecutor exec = new DispatchExecutor(pool, logger());
            Checker checker = new Checker(PRODUCERS);
            CountDownLatch done = new CountDownLatch(PRODUCERS * TASKS_PER_PRODUCER);
            runProducers(PRODUCERS, p -> {
                for (long seq = 0; seq < TASKS_PER_PRODUCER; seq++) {
                    final long s = seq;
                    exec.execute(() -> {
                        checker.outer(p, s);
                        done.countDown();
                    }, false);
                }
            });
            await(done, "tasks");
            checker.assertOk();
            Assert.assertEquals(PRODUCERS * TASKS_PER_PRODUCER, checker.executed);
        } finally {
            shutdown(pool);
        }
    }

    /**
     * Tasks which schedule child tasks (several levels deep) on their own queue: each child must be
     * completed, by the same thread, before execute() returns, whatever the other threads are doing.
     */
    @Test
    public void testReentrantTasksRunInlineUnderContention() throws Exception {
        ExecutorService pool = pool(4);
        try {
            DispatchExecutor exec = new DispatchExecutor(pool, logger());
            Checker checker = new Checker(PRODUCERS);
            int tasks = TASKS_PER_PRODUCER / 2;
            CountDownLatch done = new CountDownLatch(PRODUCERS * tasks);
            runProducers(PRODUCERS, p -> {
                ThreadLocalRandom rnd = ThreadLocalRandom.current();
                for (long seq = 0; seq < tasks; seq++) {
                    final long s = seq;
                    exec.execute(() -> {
                        checker.outer(p, s);
                        // outer() has released "active": children are run in the same task, so
                        // re-take it to detect any other task running at the same time.
                        checker.active.incrementAndGet();
                        try {
                            reentrant(exec, checker, 3);
                        } finally {
                            checker.active.decrementAndGet();
                            done.countDown();
                        }
                    }, rnd.nextBoolean());
                }
            });
            await(done, "tasks");
            checker.assertOk();
            Assert.assertEquals(PRODUCERS * tasks, checker.executed);
        } finally {
            shutdown(pool);
        }
    }

    private static void reentrant(DispatchExecutor exec, Checker checker, int depth) {
        if (depth == 0) {
            return;
        }
        Thread parent = Thread.currentThread();
        boolean[] ran = new boolean[1];
        exec.execute(() -> {
            if (Thread.currentThread() != parent) {
                checker.fail("reentrant task not run by the thread executing the queue");
            }
            if (checker.active.get() != 1) {
                checker.fail("reentrant task run while another task is active: " + checker.active.get());
            }
            ran[0] = true;
            reentrant(exec, checker, depth - 1);
        }, ThreadLocalRandom.current().nextBoolean());
        if (!ran[0]) {
            checker.fail("reentrant task deferred instead of run inline (depth " + depth + ")");
        }
    }

    /**
     * Many queues sharing a small pool, each hammered by several producers: queues must be
     * independent from each other, and each of them serial.
     */
    @Test
    public void testManyQueuesSharingAPool() throws Exception {
        int queues = 16;
        int producersPerQueue = 4;
        int tasks = 5_000;
        ExecutorService pool = pool(3);
        try {
            DispatchExecutor[] execs = new DispatchExecutor[queues];
            Checker[] checkers = new Checker[queues];
            for (int i = 0; i < queues; i++) {
                execs[i] = new DispatchExecutor(pool, logger());
                checkers[i] = new Checker(producersPerQueue);
            }
            CountDownLatch done = new CountDownLatch(queues * producersPerQueue * tasks);
            runProducers(queues * producersPerQueue, id -> {
                int q = id / producersPerQueue;
                int p = id % producersPerQueue;
                ThreadLocalRandom rnd = ThreadLocalRandom.current();
                for (long seq = 0; seq < tasks; seq++) {
                    final long s = seq;
                    execs[q].execute(() -> {
                        checkers[q].outer(p, s);
                        done.countDown();
                    }, rnd.nextInt(4) != 0); // mostly threadpool, sometimes caller thread
                }
            });
            await(done, "tasks");
            for (int i = 0; i < queues; i++) {
                checkers[i].assertOk();
                Assert.assertEquals(producersPerQueue * tasks, checkers[i].executed);
            }
        } finally {
            shutdown(pool);
        }
    }

    /**
     * Tasks which throw (RuntimeException or Error) must neither be lost for the others, nor break the
     * queue: all the other tasks are still executed, and the queue stays usable.
     */
    @Test
    public void testFailingTasksDoNotBreakTheQueue() throws Exception {
        ExecutorService pool = pool(4);
        try {
            DispatchExecutor exec = new DispatchExecutor(pool, logger());
            Checker checker = new Checker(PRODUCERS);
            int tasks = TASKS_PER_PRODUCER / 2;
            CountDownLatch done = new CountDownLatch(PRODUCERS * tasks);
            runProducers(PRODUCERS, p -> {
                ThreadLocalRandom rnd = ThreadLocalRandom.current();
                for (long seq = 0; seq < tasks; seq++) {
                    final long s = seq;
                    final int kind = (int) (s % 7);
                    exec.execute(() -> {
                        try {
                            checker.outer(p, s);
                        } finally {
                            done.countDown();
                        }
                        if (kind == 0) {
                            throw new IllegalStateException("expected failure (test)");
                        } else if (kind == 1) {
                            throw new AssertionError("expected error (test)");
                        }
                    }, rnd.nextBoolean());
                }
            });
            await(done, "tasks");
            checker.assertOk();
            Assert.assertEquals(PRODUCERS * tasks, checker.executed);

            // the queue is still usable
            CountDownLatch after = new CountDownLatch(1);
            exec.execute(after::countDown, true);
            await(after, "task submitted after failures");
        } finally {
            shutdown(pool);
        }
    }

    /**
     * Once the queue is idle, no stale "executing thread" may remain: a thread which has executed
     * the queue earlier must not see its next tasks run inline when it is not executing the queue,
     * and a threadpool submission must really run in the pool.
     */
    @Test
    public void testNoStaleExecutingThreadWhenIdle() throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor(r -> new Thread(r, "tpool"));
        try {
            DispatchExecutor exec = new DispatchExecutor(pool, logger());
            Thread self = Thread.currentThread();
            for (int i = 0; i < 2_000; i++) {
                // This thread executes the queue itself ...
                Thread[] ranBy = new Thread[1];
                exec.execute(() -> ranBy[0] = Thread.currentThread(), false);
                Assert.assertSame(self, ranBy[0]);

                // ... then, once idle, a threadpool submission must run in the pool, not inline.
                CountDownLatch done = new CountDownLatch(1);
                exec.execute(() -> {
                    ranBy[0] = Thread.currentThread();
                    done.countDown();
                }, true);
                await(done, "pool task");
                Assert.assertNotSame("task run inline by a thread which is not executing the queue", self, ranBy[0]);
                Assert.assertEquals("tpool", ranBy[0].getName());

                // The task counts down the latch while the pool thread still owns the queue: since the pool
                // has a single thread, once this no-op runs, the pool thread has returned from run().
                pool.submit(() -> { }).get(TIMEOUT_SEC, TimeUnit.SECONDS);
            }
        } finally {
            shutdown(pool);
        }
    }

    /**
     * The threadpool is stopped (framework shutting down): tasks must be executed from the caller
     * threads, serially, and none must be lost.
     */
    @Test
    public void testStoppedThreadpoolFallsBackToCallerThreads() throws Exception {
        ExecutorService pool = pool(1);
        shutdown(pool);
        DispatchExecutor exec = new DispatchExecutor(pool, logger());
        Checker checker = new Checker(PRODUCERS);
        int tasks = TASKS_PER_PRODUCER / 2;
        CountDownLatch done = new CountDownLatch(PRODUCERS * tasks);
        runProducers(PRODUCERS, p -> {
            for (long seq = 0; seq < tasks; seq++) {
                final long s = seq;
                exec.execute(() -> {
                    checker.outer(p, s);
                    done.countDown();
                }, true);
            }
        });
        await(done, "tasks");
        checker.assertOk();
        Assert.assertEquals(PRODUCERS * tasks, checker.executed);
    }
}
