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
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;

/** Physically separate bounded daemon workers for turn coordination and dependency calls. */
@Component
public final class AgentExecutionPool implements AutoCloseable {

    private static final int DEFAULT_WORKERS = 8;
    private static final int DEFAULT_QUEUE_CAPACITY = 32;

    private final ThreadPoolExecutor dependencyExecutor;
    private final ThreadPoolExecutor turnExecutor;
    private final Scheduler turnScheduler;

    public AgentExecutionPool() {
        this(DEFAULT_WORKERS, DEFAULT_QUEUE_CAPACITY,
                DEFAULT_WORKERS, DEFAULT_QUEUE_CAPACITY);
    }

    AgentExecutionPool(int workers, int queueCapacity) {
        this(workers, queueCapacity, DEFAULT_WORKERS, DEFAULT_QUEUE_CAPACITY);
    }

    AgentExecutionPool(int dependencyWorkers, int dependencyQueueCapacity,
                       int turnWorkers, int turnQueueCapacity) {
        if (dependencyWorkers < 1 || dependencyQueueCapacity < 0
                || turnWorkers < 1 || turnQueueCapacity < 0) {
            throw new IllegalArgumentException("Invalid agent execution pool bounds");
        }
        this.dependencyExecutor = boundedExecutor(dependencyWorkers, dependencyQueueCapacity,
                "agent-dependency-");
        this.turnExecutor = boundedExecutor(turnWorkers, turnQueueCapacity, "agent-turn-");
        this.turnScheduler = Schedulers.fromExecutorService(turnExecutor);
    }

    public <T> Execution<T> submit(Callable<T> operation) throws RejectedExecutionException {
        if (operation == null) {
            throw new IllegalArgumentException("Agent operation is required");
        }
        Execution<T> execution = new Execution<>(operation);
        Future<?> future = dependencyExecutor.submit(execution::run);
        execution.attach(future);
        return execution;
    }

    Scheduler turnScheduler() {
        return turnScheduler;
    }

    @Override
    @PreDestroy
    public void close() {
        turnScheduler.dispose();
        turnExecutor.shutdownNow();
        dependencyExecutor.shutdownNow();
    }

    private static ThreadPoolExecutor boundedExecutor(int workers, int queueCapacity,
                                                      String threadPrefix) {
        BlockingQueue<Runnable> queue = queueCapacity == 0
                ? new SynchronousQueue<>() : new ArrayBlockingQueue<>(queueCapacity);
        ThreadPoolExecutor executor = new ThreadPoolExecutor(workers, workers, 30L,
                TimeUnit.SECONDS, queue, daemonThreadFactory(threadPrefix),
                new ThreadPoolExecutor.AbortPolicy());
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    private static ThreadFactory daemonThreadFactory(String threadPrefix) {
        AtomicInteger sequence = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, threadPrefix + sequence.incrementAndGet());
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
