package com.macro.mall.agent.application;

import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Component;

/** Bounded daemon workers for dependency calls that may block or ignore interruption. */
@Component
public final class AgentExecutionPool implements AutoCloseable {

    private static final int DEFAULT_WORKERS = 8;
    private static final int DEFAULT_QUEUE_CAPACITY = 32;

    private final ThreadPoolExecutor executor;

    public AgentExecutionPool() {
        this(DEFAULT_WORKERS, DEFAULT_QUEUE_CAPACITY);
    }

    AgentExecutionPool(int workers, int queueCapacity) {
        if (workers < 1 || queueCapacity < 0) {
            throw new IllegalArgumentException("Invalid agent execution pool bounds");
        }
        BlockingQueue<Runnable> queue = queueCapacity == 0
                ? new SynchronousQueue<>() : new ArrayBlockingQueue<>(queueCapacity);
        this.executor = new ThreadPoolExecutor(workers, workers, 30L, TimeUnit.SECONDS, queue,
                daemonThreadFactory(), new ThreadPoolExecutor.AbortPolicy());
        this.executor.allowCoreThreadTimeOut(true);
    }

    public <T> Execution<T> submit(Callable<T> operation) throws RejectedExecutionException {
        if (operation == null) {
            throw new IllegalArgumentException("Agent operation is required");
        }
        Execution<T> execution = new Execution<>(operation);
        Future<?> future = executor.submit(execution::run);
        execution.attach(future);
        return execution;
    }

    @Override
    @PreDestroy
    public void close() {
        executor.shutdownNow();
    }

    private static ThreadFactory daemonThreadFactory() {
        AtomicInteger sequence = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable,
                    "agent-execution-" + sequence.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }

    public static final class Execution<T> {

        private final Callable<T> operation;
        private final CountDownLatch actualCompletion = new CountDownLatch(1);
        private final AtomicBoolean executionClaimed = new AtomicBoolean();
        private final AtomicBoolean abandoned = new AtomicBoolean();
        private final AtomicReference<T> result = new AtomicReference<>();
        private final AtomicReference<Throwable> failure = new AtomicReference<>();
        private volatile Future<?> future;

        private Execution(Callable<T> operation) {
            this.operation = operation;
        }

        private void attach(Future<?> submitted) {
            this.future = submitted;
        }

        private void run() {
            if (!executionClaimed.compareAndSet(false, true)) {
                return;
            }
            try {
                result.set(operation.call());
            } catch (Throwable operationFailure) {
                failure.set(operationFailure);
            } finally {
                actualCompletion.countDown();
            }
        }

        public void cancel() {
            Future<?> submitted = future;
            if (submitted != null) {
                submitted.cancel(true);
            }
            if (executionClaimed.compareAndSet(false, true)) {
                actualCompletion.countDown();
            }
        }

        public void await() throws InterruptedException {
            actualCompletion.await();
        }

        public void awaitOutcome() throws InterruptedException, CancellationException {
            try {
                future.get();
            } catch (ExecutionException wrapperFailure) {
                failure.compareAndSet(null, wrapperFailure.getCause());
            }
        }

        public boolean awaitOutcome(Duration timeout)
                throws InterruptedException, CancellationException {
            if (timeout == null || timeout.isNegative()) {
                throw new IllegalArgumentException("Invalid execution wait timeout");
            }
            try {
                future.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
                return true;
            } catch (TimeoutException timedOut) {
                return false;
            } catch (ExecutionException wrapperFailure) {
                failure.compareAndSet(null, wrapperFailure.getCause());
                return true;
            }
        }

        public boolean await(Duration timeout) throws InterruptedException {
            if (timeout == null || timeout.isNegative()) {
                throw new IllegalArgumentException("Invalid execution wait timeout");
            }
            return actualCompletion.await(timeout.toNanos(), TimeUnit.NANOSECONDS);
        }

        public boolean completed() {
            return actualCompletion.getCount() == 0;
        }

        public void markAbandoned() {
            abandoned.set(true);
        }

        public boolean abandoned() {
            return abandoned.get();
        }

        public T result() {
            return result.get();
        }

        public Throwable failure() {
            return failure.get();
        }
    }
}
