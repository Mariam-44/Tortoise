package com.tortoise.support;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;

import com.tortoise.common.error.ApiException;
import com.tortoise.common.error.ErrorCode;

/** Starts many threads at the same instant (a latch as a start gun) and collects how each one ended. */
public final class Race {

    private Race() {
    }

    /** @return one result per thread: null if it succeeded, otherwise the error code it got */
    public static List<ErrorCode> run(int threads, IntFunction<Object> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startGun = new CountDownLatch(1);
        List<Future<ErrorCode>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            int n = i;
            Callable<ErrorCode> call = () -> {
                startGun.await();
                try {
                    task.apply(n);
                    return null;
                } catch (ApiException ex) {
                    return ex.code();
                } catch (org.springframework.dao.OptimisticLockingFailureException ex) {
                    return ErrorCode.CONCURRENT_UPDATE;
                }
            };
            futures.add(pool.submit(call));
        }
        startGun.countDown();
        List<ErrorCode> results = new ArrayList<>();
        for (Future<ErrorCode> future : futures) {
            results.add(future.get());
        }
        pool.shutdown();
        return results;
    }

    public static long successes(List<ErrorCode> results) {
        return results.stream().filter(r -> r == null).count();
    }
}
