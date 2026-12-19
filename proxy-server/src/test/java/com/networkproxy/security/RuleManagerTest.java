package com.networkproxy.security;

import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuleManagerTest {

    @Test
    void loadsOnlyEnabledRulesAndReloadsSuccessfully() throws SQLException {
        List<AccessRule> first = List.of(rule(1, true), rule(2, false));
        AtomicReference<List<AccessRule>> source = new AtomicReference<>(first);
        RuleManager manager = new RuleManager(source::get);

        assertEquals(List.of(first.get(0)), manager.getRules());

        source.set(List.of(rule(3, true)));
        manager.reload();

        assertEquals(List.of(rule(3, true)), manager.getRules());
    }

    @Test
    void failedReloadKeepsPreviousRules() throws SQLException {
        AtomicReference<Boolean> fail = new AtomicReference<>(false);
        RuleManager manager = new RuleManager(() -> {
            if (fail.get()) {
                throw new SQLException("database unavailable");
            }
            return List.of(rule(1, true));
        });

        fail.set(true);
        assertThrows(SQLException.class, manager::reload);
        assertEquals(List.of(rule(1, true)), manager.getRules());
    }



    @Test
    void concurrentReadsObserveCompleteSnapshots() throws Exception {
        AtomicReference<List<AccessRule>> source =
                new AtomicReference<>(List.of(rule(1, true)));
        RuleManager manager = new RuleManager(source::get);
        ExecutorService executor = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();

        for (int i = 0; i < 7; i++) {
            executor.submit(() -> {
                try {
                    start.await();
                    for (int j = 0; j < 1_000; j++) {
                        int size = manager.getRules().size();
                        if (size != 1) {
                            throw new AssertionError("Incomplete rule snapshot");
                        }
                    }
                } catch (Throwable throwable) {
                    failure.compareAndSet(null, throwable);
                }
            });
        }
        executor.submit(() -> {
            try {
                start.await();
                for (int i = 0; i < 100; i++) {
                    source.set(List.of(rule(i + 2, true)));
                    manager.reload();
                }
            } catch (Throwable throwable) {
                failure.compareAndSet(null, throwable);
            }
        });

        start.countDown();
        executor.shutdown();
        assertEquals(true, executor.awaitTermination(10, TimeUnit.SECONDS));
        if (failure.get() != null) {
            throw new AssertionError("Concurrent access failed", failure.get());
        }
    }

    private static AccessRule rule(long id, boolean enabled) {
        return new AccessRule(id, null, "example.com", null, null,
                AccessRule.Action.ALLOW, 10, enabled);
    }

    private static AccessRule protocolRule(
            long id,
            String protocol,
            Integer port,
            boolean enabled
    ) {
        return new AccessRule(id, null, "example.com", port, protocol,
                AccessRule.Action.ALLOW, 10, enabled);
    }
}
