package com.finwords.macro.service;

import com.finwords.macro.model.RegimeAssessment;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class MacroRegimeService {

    public RegimeAssessment assess(
            double realYield10Y,
            double hySpread,
            double nfci,
            double eputrade,
            double vix,
            double fearGreed,
            double termSpread10Y2Y
    ) {
        int riskScore = 30;
        List<String> drivers = new ArrayList<>();

        if (hySpread >= 4.5) {
            riskScore += 28;
            drivers.add("하이일드 신용스프레드 급등(신용 경색 경계)");
        } else if (hySpread >= 3.8) {
            riskScore += 14;
            drivers.add("하이일드 스프레드 완만한 확대");
        } else {
            riskScore -= 8;
            drivers.add("신용스프레드 안정적(시스템 위기 신호 낮음)");
        }

        if (nfci > 0.0) {
            riskScore += 16;
            drivers.add("금융여건(NFCI) 긴축 구간 진입");
        } else {
            riskScore -= 5;
            drivers.add("금융여건(NFCI) 완화적 유지");
        }

        if (realYield10Y >= 2.0) {
            riskScore += 12;
            drivers.add("실질금리(DFII10) 2% 이상으로 성장주 할인율 부담");
        }

        if (eputrade >= 250) {
            riskScore += 12;
            drivers.add("무역·관세 정책 불확실성(EPUTRADE) 확대");
        }

        if (vix >= 25) {
            riskScore += 14;
            drivers.add("VIX 25 상회로 단기 변동성 확대");
        } else if (vix >= 18) {
            riskScore += 6;
            drivers.add("VIX 18~25 구간으로 경계 심리 존재");
        }

        if (termSpread10Y2Y < 0) {
            riskScore += 8;
            drivers.add("장단기 금리차 역전 지속");
        }

        riskScore = Math.max(0, Math.min(100, riskScore));

        if (hySpread >= 4.5 || nfci > 0.25) {
            return new RegimeAssessment(
                    "RECESSION_RISK",
                    "위험 회피 / 신용 경계",
                    "신용스프레드와 금융여건이 동시에 긴축되고 있어 방어적 자산 배분과 현금 비중 점검이 필요한 구간입니다.",
                    "RISK",
                    riskScore,
                    drivers
            );
        }

        if (realYield10Y >= 2.0 && eputrade >= 220) {
            return new RegimeAssessment(
                    "STAGFLATION_WATCH",
                    "물가·관세 경계 / 혼조",
                    "신용시장은 안정적이지만 높은 실질금리와 무역 불확실성이 밸류에이션 상단을 누르는 흐름입니다.",
                    "WARNING",
                    riskScore,
                    drivers
            );
        }

        if (riskScore <= 38 && fearGreed >= 45) {
            return new RegimeAssessment(
                    "GOLDILOCKS",
                    "우호적 확장 / 골디락스",
                    "금리·신용·변동성이 모두 안정 범위 안에 있어 위험자산 추세가 우호적으로 이어지는 국면입니다.",
                    "POSITIVE",
                    riskScore,
                    drivers
            );
        }

        return new RegimeAssessment(
                "REFLATION",
                "중립 / 선별적 위험선호",
                "극단적 위기 신호는 없으나 지표별 온도 차가 있어 금리 방향성과 실적 추이를 함께 확인해야 합니다.",
                "NEUTRAL",
                riskScore,
                drivers
        );
    }
}
