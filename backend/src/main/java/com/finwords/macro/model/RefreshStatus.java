package com.finwords.macro.model;

/** 마지막 수집 시도의 결과. 실패해 이전 값을 보여 주는 때에도 언제 자료인지 구분할 수 있게 합니다. */
public record RefreshStatus(
        String attemptedAt,   // 마지막 수집 시도 시각 (ISO-8601 KST)
        String lastSuccessAt, // 하나라도 실제로 수집한 마지막 시각 (ISO-8601 KST), 없으면 null
        int succeeded,        // 이번 시도에서 새로 받은 시리즈 수
        int cached,           // 실패해 이전 값을 유지한 시리즈 수
        int missing,          // 한 번도 받지 못한 시리즈 수
        boolean skipped       // 직전 수집 직후라 재수집을 건너뛴 응답인지
) {
    RefreshStatus asSkipped() {
        return new RefreshStatus(attemptedAt, lastSuccessAt, succeeded, cached, missing, true);
    }
}
