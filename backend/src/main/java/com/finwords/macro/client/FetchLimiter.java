package com.finwords.macro.client;

import java.util.concurrent.Semaphore;
import java.util.function.Supplier;

/** 지표 수집과 선행 신호 수집이 겹쳐도 묶음 요청의 동시 호출 수가 상한을 넘지 않게 합니다. */
public final class FetchLimiter {

    /** 외부 서버에 부담을 주지 않으면서 느린 응답이 줄줄이 밀리지 않을 정도의 동시 요청 수 */
    public static final int MAX_CONCURRENT = 6;

    private static final Semaphore SLOTS = new Semaphore(MAX_CONCURRENT, true);

    private FetchLimiter() {}

    public static <T> T call(Supplier<T> job) {
        SLOTS.acquireUninterruptibly();
        try {
            return job.get();
        } finally {
            SLOTS.release();
        }
    }
}
