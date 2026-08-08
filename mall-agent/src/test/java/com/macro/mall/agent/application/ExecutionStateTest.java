package com.macro.mall.agent.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class ExecutionStateTest {

    @Test
    void outerCancellationDirectlyCancelsAlreadyRegisteredDependency() throws Exception {
        AgentExecutionPool pool = new AgentExecutionPool(1, 0);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch interrupted = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AgentExecutionPool.Execution<Void> dependency = pool.submit(() -> {
            started.countDown();
            awaitIgnoringInterrupt(release, interrupted);
            return null;
        });
        ExecutionState state = state();

        try {
            assertThat(started.await(1, TimeUnit.SECONDS)).isTrue();
            assertThat(state.registerDependency(dependency)).isTrue();

            state.requestTurnCancellation();
            assertThat(state.cancelCurrentDependency(Duration.ofMillis(20))).isFalse();

            assertThat(interrupted.await(1, TimeUnit.SECONDS)).isTrue();
        } finally {
            release.countDown();
            assertThat(dependency.await(Duration.ofSeconds(1))).isTrue();
            state.clearDependency(dependency);
            pool.close();
        }
    }

    @Test
    void dependencyRegisteredAfterOuterTimeoutIsCancelledWithoutRaceWindow() throws Exception {
        AgentExecutionPool pool = new AgentExecutionPool(1, 0);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch interrupted = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AgentExecutionPool.Execution<Void> dependency = pool.submit(() -> {
            started.countDown();
            awaitIgnoringInterrupt(release, interrupted);
            return null;
        });
        ExecutionState state = state();

        try {
            assertThat(started.await(1, TimeUnit.SECONDS)).isTrue();
            state.requestTurnCancellation();

            assertThat(state.registerDependency(dependency)).isFalse();

            assertThat(interrupted.await(1, TimeUnit.SECONDS)).isTrue();
        } finally {
            release.countDown();
            assertThat(dependency.await(Duration.ofSeconds(1))).isTrue();
            state.clearDependency(dependency);
            pool.close();
        }
    }

    private static ExecutionState state() {
        return ExecutionState.start(new AgentTurnCommand(42L, 7L, "find a phone"),
                101L, "trace-test", 5, Duration.ofSeconds(2));
    }

    private static void awaitIgnoringInterrupt(CountDownLatch release,
                                               CountDownLatch interrupted) {
        while (release.getCount() > 0) {
            try {
                release.await();
            } catch (InterruptedException ignored) {
                interrupted.countDown();
            }
        }
    }
}
