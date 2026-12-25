package com.finwords.macro.service;

import com.finwords.macro.model.CoupledReaction;
import com.finwords.macro.model.IndicatorHelp;
import com.finwords.macro.model.ShockComponent;
import com.finwords.macro.model.SimulatorFactor;
import com.finwords.macro.model.SimulatorPayload;
import com.finwords.macro.model.SimulatorPreset;
import com.finwords.macro.model.ThemeImpactItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import org.springframework.stereotype.Service;

/**
 * 거시경제학 정석 정의에 기반한 인과 가중치(원인 5축 -> 연쇄 반응 6축 -> GICS 11개 + 핵심 테마 14개)와
 * 입문자용 지표 도움말 사전을 관리합니다.
 */
@Service
public class MacroSimulatorService {

    public record FetchMeta(String asOfDate, boolean cached, String fetchedAt) {}

    public record EtfMetric(
            double price,
            double change1DPct,
            String changePeriod,
            double ma20GapPct,
            boolean demo,
            String asOfDate,
            boolean cached,
            String fetchedAt
    ) {}

    /** 연쇄 반응 한 축의 현재 상태: 위치(1년 백분위), 방향(직전 변화), 절대 위험 기준 */
    record ReactionState(
            int percentile1Y, SeriesMath.Direction direction, MacroThresholds.Signal signal, String excludedReason) {

        ReactionState(int percentile1Y, SeriesMath.Direction direction, MacroThresholds.Signal signal) {
            this(percentile1Y, direction, signal, null);
        }

        /** 직전 변화 방향 배지. 고점·저점 위치는 아래 1년 막대가 보여 주므로 방향만 간결히 적습니다. */
        String statusText() {
            if (excludedReason != null) {
                return excludedReason;
            }
            return switch (direction) {
                case UP -> "상승";
                case DOWN -> "하락";
                case FLAT -> "보합";
            };
        }
    }

    record LiveMacroInputs(
            // Drivers (원인 5축)
            double dgs2, String dgs2Chg, List<ShockComponent> dgs2Shock,
            double brent, String brentChg, List<ShockComponent> brentShock,
            double eputrade, String epuChg, List<ShockComponent> tariffShock,
            double icsaK, String icsaChg, List<ShockComponent> laborShock,
            double vix, String vixChg, List<ShockComponent> fearShock,
            // Reactions (연쇄 반응 6축)
            double nfci, String nfciChg, ReactionState liquidity,
            double dfii10, String dfii10Chg, ReactionState realYield,
            double t10yie, String t10yieChg, ReactionState inflation,
            double dxy, String dxyChg, ReactionState usdFx,
            double hySpread, String hyChg, ReactionState creditRisk,
            double copperGold, String cgChg, ReactionState riskAppetite
    ) {}

    SimulatorPayload buildPayload(
            LiveMacroInputs in,
            Function<String, EtfMetric> etfLookup,
            Function<String, FetchMeta> metaLookup
    ) {
        FetchMeta mDgs2 = metaLookup.apply("DGS2");
        FetchMeta mBrent = metaLookup.apply("BZ=F");
        FetchMeta mEpu = metaLookup.apply("EPUTRADE");
        FetchMeta mIcsa = metaLookup.apply("ICSA");
        FetchMeta mVix = metaLookup.apply("^VIX");
        List<SimulatorFactor> drivers = List.of(
                new SimulatorFactor(
                        "POLICY_RATE",
                        "통화정책 · 금리 기대 (미 2년물)",
                        "DGS2",
                        String.format(Locale.US, "%.2f%%", in.dgs2()),
                        in.dgs2Chg(),
                        totalScore(in.dgs2Shock(), ShockComponent::rawScore),
                        totalScore(in.dgs2Shock(), ShockComponent::effectiveScore),
                        dailyScore(in.dgs2Shock()),
                        in.dgs2Shock(),
                        "금리 인하 기대",
                        "금리 인상·긴축",
                        helpFor("DGS2"),
                        mDgs2.asOfDate(), mDgs2.cached(), mDgs2.fetchedAt()
                ),
                new SimulatorFactor(
                        "OIL_SUPPLY",
                        "에너지 · 유가 충격 (브렌트유)",
                        "BZ=F",
                        String.format(Locale.US, "$%.1f", in.brent()),
                        in.brentChg(),
                        totalScore(in.brentShock(), ShockComponent::rawScore),
                        totalScore(in.brentShock(), ShockComponent::effectiveScore),
                        dailyScore(in.brentShock()),
                        in.brentShock(),
                        "유가 급락",
                        "유가 급등",
                        helpFor("BZ=F"),
                        mBrent.asOfDate(), mBrent.cached(), mBrent.fetchedAt()
                ),
                new SimulatorFactor(
                        "TRADE_TARIFF",
                        "관세 · 무역 갈등 (EPUTRADE)",
                        "EPUTRADE",
                        String.format(Locale.US, "%.0f", in.eputrade()),
                        in.epuChg(),
                        totalScore(in.tariffShock(), ShockComponent::rawScore),
                        totalScore(in.tariffShock(), ShockComponent::effectiveScore),
                        dailyScore(in.tariffShock()),
                        in.tariffShock(),
                        "무역 완화",
                        "관세 격화",
                        helpFor("EPUTRADE"),
                        mEpu.asOfDate(), mEpu.cached(), mEpu.fetchedAt()
                ),
                new SimulatorFactor(
                        "LABOR_STRESS",
                        "고용 둔화 · 경기 약화 (신규 실업수당)",
                        "ICSA",
                        String.format(Locale.US, "%.0fK", in.icsaK()),
                        in.icsaChg(),
                        totalScore(in.laborShock(), ShockComponent::rawScore),
                        totalScore(in.laborShock(), ShockComponent::effectiveScore),
                        dailyScore(in.laborShock()),
                        in.laborShock(),
                        "고용 견조",
                        "실업 증가(둔화)",
                        helpFor("ICSA"),
                        mIcsa.asOfDate(), mIcsa.cached(), mIcsa.fetchedAt()
                ),
                new SimulatorFactor(
                        "MARKET_FEAR",
                        "지정학 · 시장 공포 (VIX)",
                        "^VIX",
                        String.format(Locale.US, "%.1f", in.vix()),
                        in.vixChg(),
                        totalScore(in.fearShock(), ShockComponent::rawScore),
                        totalScore(in.fearShock(), ShockComponent::effectiveScore),
                        dailyScore(in.fearShock()),
                        in.fearShock(),
                        "심리 안정",
                        "공포 확대",
                        helpFor("^VIX"),
                        mVix.asOfDate(), mVix.cached(), mVix.fetchedAt()
                )
        );

        // 경제학 정석 인과 관계:
        // - 금리 인상(POLICY_RATE ↑) -> 시중 유동성 축소(↓), 실질금리 상승(↑), 달러 강세(↑), 신용부담(↑), 시차를 두고 물가 억제(↓)
        // - 유가 급등(OIL_SUPPLY ↑) -> 생산·운송비 상승으로 물가 압력(↑), 실질 소비 여력 감소(위험선호 ↓)
        // - 관세 격화(TRADE_TARIFF ↑) -> 수입물가 상승(물가 ↑), 달러 강세(↑), 교역 위축(위험선호 ↓)
        // - 고용 둔화(LABOR_STRESS ↑) -> 수요 위축으로 물가 하락(↓), 금리인하 기대로 실질금리 하락(↓), 부도 우려로 신용리스크(↑)
        // - 시장 공포(MARKET_FEAR ↑) -> 안전자산 쏠림으로 달러(↑), 신용리스크(↑), 유동성 축소(↓), 위험선호(↓)
        FetchMeta mNfci = metaLookup.apply("NFCI");
        FetchMeta mDfii = metaLookup.apply("DFII10");
        FetchMeta mT10yie = metaLookup.apply("T10YIE");
        FetchMeta mDxy = metaLookup.apply("DX-Y.NYB");
        FetchMeta mHy = metaLookup.apply("BAMLH0A0HYM2");
        FetchMeta mCg = metaLookup.apply("COPPER_GOLD");
        List<CoupledReaction> reactions = List.of(
                new CoupledReaction(
                        "LIQUIDITY",
                        "시중 유동성 (금융여건)",
                        "NFCI",
                        String.format(Locale.US, "%+.2f", in.nfci()),
                        in.nfciChg(),
                        in.liquidity().percentile1Y(),
                        in.liquidity().signal().level(),
                        in.liquidity().signal().text(),
                        in.liquidity().signal().rule(),
                        in.liquidity().direction().name(),
                        in.liquidity().statusText(),
                        "긴축 (돈줄 마름)",
                        "완화 (자금 풍부)",
                        false,
                        Map.of(
                                "POLICY_RATE", -0.75,
                                "MARKET_FEAR", -0.45,
                                "LABOR_STRESS", -0.25,
                                "TRADE_TARIFF", -0.15
                        ),
                        helpFor("NFCI"),
                        mNfci.asOfDate(), mNfci.cached(), mNfci.fetchedAt()
                ),
                new CoupledReaction(
                        "REAL_YIELD",
                        "실질 할인율 (10Y TIPS)",
                        "DFII10",
                        String.format(Locale.US, "%.2f%%", in.dfii10()),
                        in.dfii10Chg(),
                        in.realYield().percentile1Y(),
                        in.realYield().signal().level(),
                        in.realYield().signal().text(),
                        in.realYield().signal().rule(),
                        in.realYield().direction().name(),
                        in.realYield().statusText(),
                        "할인율 하락",
                        "할인율 상승",
                        true,
                        Map.of(
                                "POLICY_RATE", 0.80,
                                "LABOR_STRESS", -0.40,
                                "MARKET_FEAR", -0.20,
                                "OIL_SUPPLY", 0.10
                        ),
                        helpFor("DFII10"),
                        mDfii.asOfDate(), mDfii.cached(), mDfii.fetchedAt()
                ),
                new CoupledReaction(
                        "INFLATION",
                        "기대인플레이션 (T10YIE)",
                        "T10YIE",
                        String.format(Locale.US, "%.2f%%", in.t10yie()),
                        in.t10yieChg(),
                        in.inflation().percentile1Y(),
                        in.inflation().signal().level(),
                        in.inflation().signal().text(),
                        in.inflation().signal().rule(),
                        in.inflation().direction().name(),
                        in.inflation().statusText(),
                        "물가 안정·둔화",
                        "인플레 압력",
                        true,
                        Map.of(
                                "OIL_SUPPLY", 0.65,
                                "TRADE_TARIFF", 0.45,
                                "POLICY_RATE", -0.45,
                                "LABOR_STRESS", -0.45
                        ),
                        helpFor("T10YIE"),
                        mT10yie.asOfDate(), mT10yie.cached(), mT10yie.fetchedAt()
                ),
                new CoupledReaction(
                        "USD_FX",
                        "달러 강세 (DXY)",
                        "DX-Y.NYB",
                        String.format(Locale.US, "%.1f", in.dxy()),
                        in.dxyChg(),
                        in.usdFx().percentile1Y(),
                        in.usdFx().signal().level(),
                        in.usdFx().signal().text(),
                        in.usdFx().signal().rule(),
                        in.usdFx().direction().name(),
                        in.usdFx().statusText(),
                        "약달러 (신흥국 우호)",
                        "강달러 (환율 부담)",
                        true,
                        Map.of(
                                "POLICY_RATE", 0.65,
                                "MARKET_FEAR", 0.45,
                                "TRADE_TARIFF", 0.40,
                                "LABOR_STRESS", -0.25
                        ),
                        helpFor("DX-Y.NYB"),
                        mDxy.asOfDate(), mDxy.cached(), mDxy.fetchedAt()
                ),
                new CoupledReaction(
                        "CREDIT_RISK",
                        "신용 리스크 (하이일드 스프레드)",
                        "BAMLH0A0HYM2",
                        String.format(Locale.US, "%.2f%%", in.hySpread()),
                        in.hyChg(),
                        in.creditRisk().percentile1Y(),
                        in.creditRisk().signal().level(),
                        in.creditRisk().signal().text(),
                        in.creditRisk().signal().rule(),
                        in.creditRisk().direction().name(),
                        in.creditRisk().statusText(),
                        "신용 안정",
                        "부도·경색 경계",
                        true,
                        Map.of(
                                "MARKET_FEAR", 0.60,
                                "LABOR_STRESS", 0.55,
                                "POLICY_RATE", 0.35,
                                "OIL_SUPPLY", 0.20,
                                "TRADE_TARIFF", 0.20
                        ),
                        helpFor("BAMLH0A0HYM2"),
                        mHy.asOfDate(), mHy.cached(), mHy.fetchedAt()
                ),
                new CoupledReaction(
                        "RISK_APPETITE",
                        "경기 확장 · 위험선호 (구리/금)",
                        "COPPER_GOLD",
                        String.format(Locale.US, "%.2f", in.copperGold()),
                        in.cgChg(),
                        in.riskAppetite().percentile1Y(),
                        in.riskAppetite().signal().level(),
                        in.riskAppetite().signal().text(),
                        in.riskAppetite().signal().rule(),
                        in.riskAppetite().direction().name(),
                        in.riskAppetite().statusText(),
                        "안전자산 선호",
                        "위험자산 선호",
                        false,
                        Map.of(
                                "MARKET_FEAR", -0.65,
                                "LABOR_STRESS", -0.60,
                                "TRADE_TARIFF", -0.35,
                                "OIL_SUPPLY", -0.25,
                                "POLICY_RATE", -0.20
                        ),
                        helpFor("COPPER_GOLD"),
                        mCg.asOfDate(), mCg.cached(), mCg.fetchedAt()
                )
        );

        List<ThemeImpactItem> themes = new ArrayList<>();
        // GICS 11개 표준 섹터
        themes.add(theme("GICS_XLK", "GICS", "정보기술 (IT)", "XLK", etfLookup,
                Map.of("REAL_YIELD", -0.80, "LIQUIDITY", 0.60, "TRADE_TARIFF", -0.45, "RISK_APPETITE", 0.45),
                themeHelp("정보기술 (XLK)", "소프트웨어·하드웨어·빅테크 기업군입니다.",
                        "미래 이익 비중이 커서 실질금리가 낮고 시중 유동성이 풍부할수록 유리합니다.",
                        "실질금리 상승과 관세 분쟁(공급망 비용 증가)에 부담을 받습니다.")));
        themes.add(theme("GICS_XLF", "GICS", "금융", "XLF", etfLookup,
                Map.of("POLICY_RATE", 0.55, "CREDIT_RISK", -0.80, "RISK_APPETITE", 0.40),
                themeHelp("금융 (XLF)", "은행·증권·카드·보험 등 금융기관 섹터입니다.",
                        "적당한 금리 상승은 예대마진·운용수익을 개선하지만, 경기 침체로 부실채권(신용리스크)이 늘면 타격을 입습니다.",
                        "금리 상승(완만) 우호 / 하이일드 스프레드 급등(신용 경색) 부담.")));
        themes.add(theme("GICS_XLV", "GICS", "헬스케어", "XLV", etfLookup,
                Map.of("MARKET_FEAR", 0.25, "CREDIT_RISK", -0.20, "REAL_YIELD", -0.25, "LABOR_STRESS", 0.20),
                themeHelp("헬스케어 (XLV)", "대형 제약·의료기기·건강보험 섹터입니다.",
                        "경기가 나빠져도 의료 수요는 줄지 않아 대표적 방어 섹터로 분류됩니다.",
                        "경기 둔화·변동성 확대 국면에서 상대적 방어력이 높습니다.")));
        themes.add(theme("GICS_XLY", "GICS", "경기소비재", "XLY", etfLookup,
                Map.of("INFLATION", -0.65, "OIL_SUPPLY", -0.55, "LABOR_STRESS", -0.70, "REAL_YIELD", -0.45),
                themeHelp("경기소비재 (XLY)", "자동차·유통·외식·여행·의류 등 선택적 소비 섹터입니다.",
                        "고용이 탄탄하고 유가·물가가 안정돼 가계 여력이 클 때 강세를 보입니다.",
                        "유가 급등, 인플레이션, 실업 증가 시 소비 위축으로 직접 타격을 받습니다.")));
        themes.add(theme("GICS_XLP", "GICS", "필수소비재", "XLP", etfLookup,
                Map.of("MARKET_FEAR", 0.45, "LABOR_STRESS", 0.35, "INFLATION", -0.20, "REAL_YIELD", -0.20),
                themeHelp("필수소비재 (XLP)", "식음료·생활용품·마트 등 경기를 덜 타는 필수 소비 섹터입니다.",
                        "경기 침체나 시장 공포(VIX 상승) 구간에서 자금이 대피하는 대표 방어주입니다.",
                        "위험선호 강세장에서는 상대적으로 덜 오르고, 약세장에서 잘 버팁니다.")));
        themes.add(theme("GICS_XLE", "GICS", "에너지", "XLE", etfLookup,
                Map.of("OIL_SUPPLY", 0.95, "INFLATION", 0.40, "LABOR_STRESS", -0.35),
                themeHelp("에너지 (XLE)", "원유·천연가스 시추 및 정유 기업 섹터입니다.",
                        "국제 유가 상승과 지정학적 공급 차질 시 매출과 이익이 직접 늘어납니다.",
                        "유가 급락이나 심각한 경기 침체(원유 수요 감소)에는 약세를 보입니다.")));
        themes.add(theme("GICS_XLI", "GICS", "산업재", "XLI", etfLookup,
                Map.of("RISK_APPETITE", 0.65, "LABOR_STRESS", -0.55, "TRADE_TARIFF", -0.40, "OIL_SUPPLY", -0.20),
                themeHelp("산업재 (XLI)", "기계·건설·물류·항공·방산 등 실물 제조/인프라 섹터입니다.",
                        "경기 확장과 설비투자 증가 국면에서 강세를 보입니다.",
                        "고용 둔화, 관세 갈등(교역 위축) 시 수익성 압박을 받습니다.")));
        themes.add(theme("GICS_XLB", "GICS", "소재", "XLB", etfLookup,
                Map.of("USD_FX", -0.65, "INFLATION", 0.35, "RISK_APPETITE", 0.55, "TRADE_TARIFF", -0.45),
                themeHelp("소재 (XLB)", "철강·화학·구리·광물 등 기초 원자재 생산 섹터입니다.",
                        "달러 약세와 글로벌 경기 확장(구리 강세) 국면에서 수혜를 입습니다.",
                        "강달러와 관세 분쟁 시 원자재 가격 하락 압력을 받습니다.")));
        themes.add(theme("GICS_XLU", "GICS", "유틸리티", "XLU", etfLookup,
                Map.of("REAL_YIELD", -0.75, "MARKET_FEAR", 0.35, "LABOR_STRESS", 0.25),
                themeHelp("유틸리티 (XLU)", "전력·가스·수도 등 안정적 배당을 주는 공공 인프라 섹터입니다.",
                        "채권 성격이 강해 금리가 내려갈 때 배당 매력이 커지고, 경기 둔화 시 방어력이 높습니다.",
                        "실질금리 급등 시 배당 대비 국채 매력이 커져 약세를 보입니다.")));
        themes.add(theme("GICS_XLRE", "GICS", "부동산 · 리츠", "XLRE", etfLookup,
                Map.of("REAL_YIELD", -0.95, "CREDIT_RISK", -0.55, "LIQUIDITY", 0.60),
                themeHelp("부동산 · 리츠 (XLRE)", "상업용 부동산·데이터센터·임대 리츠 섹터입니다.",
                        "차입 비중이 높고 배당 수익률을 중시해 모든 섹터 중 금리에 가장 민감합니다.",
                        "금리 인하·유동성 완화 시 강한 수혜, 실질금리 상승·신용경색 시 큰 부담.")));
        themes.add(theme("GICS_XLC", "GICS", "커뮤니케이션", "XLC", etfLookup,
                Map.of("REAL_YIELD", -0.65, "LIQUIDITY", 0.55, "RISK_APPETITE", 0.45, "LABOR_STRESS", -0.35),
                themeHelp("커뮤니케이션 (XLC)", "플랫폼·검색·SNS·미디어·통신 기업군입니다.",
                        "유동성 완화와 광고 경기 확장 국면에서 강세를 보입니다.",
                        "실질금리 상승과 경기 둔화(광고비 축소)에 부담을 받습니다.")));

        // 핵심 테마 (이미지 후보군 전체 14개)
        themes.add(theme("TH_SOXX", "THEME", "반도체", "SOXX", etfLookup,
                Map.of("REAL_YIELD", -0.70, "TRADE_TARIFF", -0.80, "RISK_APPETITE", 0.60, "LIQUIDITY", 0.50, "OIL_SUPPLY", -0.20),
                themeHelp("반도체 (SOXX)", "글로벌 반도체 설계·장비·파운드리 대표 테마입니다.",
                        "글로벌 교역과 AI·IT 설비투자에 민감해 위험선호·유동성 완화 시 강하게 오릅니다.",
                        "관세·수출 규제 격화와 실질금리 상승 시 변동성이 크게 확대됩니다.")));
        themes.add(theme("TH_AIQ", "THEME", "AI · 빅테크", "AIQ", etfLookup,
                Map.of("REAL_YIELD", -0.85, "LIQUIDITY", 0.70, "RISK_APPETITE", 0.50, "TRADE_TARIFF", -0.35),
                themeHelp("AI · 빅테크 (AIQ)", "인공지능 소프트웨어·클라우드·빅테크 테마입니다.",
                        "장기 성장 기대를 현재 가치로 할인하므로 실질금리 하락과 풍부한 유동성에 가장 유리합니다.",
                        "실질금리 급등 및 시장 공포(VIX) 확대 시 밸류에이션 조정을 받습니다.")));
        themes.add(theme("TH_BOTZ", "THEME", "로봇 · 자동화", "BOTZ", etfLookup,
                Map.of("REAL_YIELD", -0.70, "LIQUIDITY", 0.60, "TRADE_TARIFF", -0.50, "RISK_APPETITE", 0.55),
                themeHelp("로봇 · 자동화 (BOTZ)", "산업용 로봇·공장 자동화·자율주행 관련 테마입니다.",
                        "기업 설비투자 확대와 금리 안정 국면에서 수혜를 받습니다.",
                        "경기 둔화(설비투자 지연), 관세 갈등, 실질금리 상승에 취약합니다.")));
        themes.add(theme("TH_BOAT", "THEME", "글로벌 해운", "BOAT", etfLookup,
                Map.of("OIL_SUPPLY", 0.35, "INFLATION", 0.25, "TRADE_TARIFF", -0.55, "RISK_APPETITE", 0.45),
                themeHelp("글로벌 해운 (BOAT)", "컨테이너·벌크·유조선 등 글로벌 해상 운송 테마입니다.",
                        "항로 우회·운임 상승 국면에서 단기 수혜를 입지만, 관세로 교역량 자체가 줄면 타격을 받습니다.",
                        "해상 물동량과 운임, 관세 정책 변화에 매우 민감합니다.")));
        themes.add(theme("TH_KSHIP", "THEME", "국내 조선 (KR)", "466920.KS", etfLookup,
                Map.of("USD_FX", 0.55, "OIL_SUPPLY", 0.45, "RISK_APPETITE", 0.35, "TRADE_TARIFF", -0.20),
                themeHelp("국내 조선 (466920.KS)", "한국 대형 조선사(LNG선·친환경 선박·특수선) 중심 ETF입니다.",
                        "달러 결제 비중이 높아 강달러(고환율)와 에너지/해양 발주 증가 시 수혜 성격이 있습니다.",
                        "글로벌 교역 급랭이나 강재 가격 급등 시 수익성 부담이 커집니다.")));
        themes.add(theme("TH_KIE", "THEME", "보험", "KIE", etfLookup,
                Map.of("POLICY_RATE", 0.70, "REAL_YIELD", 0.60, "CREDIT_RISK", -0.55),
                themeHelp("보험 (KIE)", "손해보험·생명보험 기업군입니다.",
                        "보험료를 채권 등에 굴려 수익을 내므로 금리가 높을수록 운용수익률이 개선됩니다.",
                        "금리 급락이나 채권 시장 신용 경색(HY 급등) 시 부담이 커집니다.")));
        themes.add(theme("TH_ITA", "THEME", "방산 · 우주항공", "ITA", etfLookup,
                Map.of("MARKET_FEAR", 0.65, "OIL_SUPPLY", 0.45, "TRADE_TARIFF", 0.35, "LABOR_STRESS", 0.15),
                themeHelp("방산 · 우주항공 (ITA)", "군수·국방·항공우주 기업 테마입니다.",
                        "지정학 갈등·전쟁 우려·무역 대립이 커질수록 국방 예산 확대 기대로 수혜를 받습니다.",
                        "지정학 위기 시 주식 포트폴리오의 대표적 헤지(방어) 테마입니다.")));
        themes.add(theme("TH_XBI", "THEME", "바이오 · 제약", "XBI", etfLookup,
                Map.of("REAL_YIELD", -0.90, "LIQUIDITY", 0.85, "CREDIT_RISK", -0.50),
                themeHelp("바이오 · 제약 (XBI)", "신약 개발 중소형 바이오텍 비중이 높은 고베타 테마입니다.",
                        "외부 자금 조달 비중이 커서 금리 인하·유동성 완화 시 가장 민감하게 반등합니다.",
                        "실질금리 상승과 신용 경색(자금 조달 어려움)에 가장 큰 타격을 받습니다.")));
        themes.add(theme("TH_LIT", "THEME", "2차전지 · 친환경", "LIT", etfLookup,
                Map.of("REAL_YIELD", -0.65, "TRADE_TARIFF", -0.75, "OIL_SUPPLY", 0.30, "LIQUIDITY", 0.50),
                themeHelp("2차전지 · 친환경 (LIT)", "리튬·배터리·전기차 밸류체인 테마입니다.",
                        "금리 인하(할부·투자 비용 감소)와 유가 상승(전기차 전환 유인)에 우호적입니다.",
                        "관세·보조금 축소 갈등과 실질금리 상승에 매우 민감합니다.")));
        themes.add(theme("TH_GRID", "THEME", "전력망 · 인프라", "GRID", etfLookup,
                Map.of("RISK_APPETITE", 0.45, "LIQUIDITY", 0.40, "REAL_YIELD", -0.35, "INFLATION", 0.20),
                themeHelp("전력망 · 인프라 (GRID)", "송배전·변압기·데이터센터 전력 인프라 테마입니다.",
                        "AI 데이터센터 전력 수요와 노후 전력망 교체 투자 사이클에 연동됩니다.",
                        "경기 급랭(투자 축소)이나 금리 급등 시 단기 조정을 받습니다.")));
        themes.add(theme("TH_URA", "THEME", "원자력 · 우라늄", "URA", etfLookup,
                Map.of("OIL_SUPPLY", 0.50, "INFLATION", 0.25, "RISK_APPETITE", 0.45, "REAL_YIELD", -0.30),
                themeHelp("원자력 · 우라늄 (URA)", "우라늄 채굴·원전 설비·SMR 관련 테마입니다.",
                        "에너지 안보 위기(유가 급등)와 AI 전력 확보 수요가 맞물릴 때 강세를 보입니다.",
                        "변동성이 큰 테마라 위험회피(VIX 급등) 국면에서는 흔들릴 수 있습니다.")));
        themes.add(theme("TH_JETS", "THEME", "항공 · 여행", "JETS", etfLookup,
                Map.of("OIL_SUPPLY", -0.95, "MARKET_FEAR", -0.60, "INFLATION", -0.45, "LABOR_STRESS", -0.55),
                themeHelp("항공 · 여행 (JETS)", "항공사·여행 산업 대표 ETF로, 유가 민감도 대조군입니다.",
                        "연료비 비중이 커서 유가가 안정되고 고용·소비가 견조할 때 강세를 보입니다.",
                        "유가 급등, 전쟁·지정학 공포, 경기 둔화 시 가장 먼저 타격을 입습니다.")));
        themes.add(theme("TH_GLD", "THEME", "금 (안전자산)", "GLD", etfLookup,
                Map.of("MARKET_FEAR", 0.70, "REAL_YIELD", -0.75, "USD_FX", -0.50, "INFLATION", 0.45, "TRADE_TARIFF", 0.40),
                themeHelp("금 (GLD)", "실물 금 가격을 추종하는 대표 안전자산·인플레 헤지 수단입니다.",
                        "지정학 위기, 인플레이션 우려, 실질금리 하락, 약달러 국면에서 강세를 보입니다.",
                        "이자가 없기 때문에 실질금리가 가파르게 오르거나 초강달러일 때는 부담을 받습니다.")));
        themes.add(theme("TH_TLT", "THEME", "미국 장기국채", "TLT", etfLookup,
                Map.of("REAL_YIELD", -0.95, "INFLATION", -0.70, "LABOR_STRESS", 0.65, "MARKET_FEAR", 0.40),
                themeHelp("미국 장기국채 (TLT)", "만기 20년 이상 미국 국채 ETF입니다.",
                        "채권 가격은 금리와 반대로 움직이므로, 경기 둔화·물가 안정·금리 인하 국면에서 크게 오릅니다.",
                        "유가 급등이나 관세로 인플레이션과 장기금리가 오르면 가격이 하락합니다.")));

        List<SimulatorPreset> presets = List.of(
                new SimulatorPreset(
                        "RATE_HIKE",
                        "기준금리 인상 (긴축)",
                        "중앙은행이 물가를 잡기 위해 금리를 올릴 때의 전형적인 연쇄 반응",
                        Map.of("POLICY_RATE", 80, "OIL_SUPPLY", 0, "TRADE_TARIFF", 0, "LABOR_STRESS", 15, "MARKET_FEAR", 30)
                ),
                new SimulatorPreset(
                        "OIL_SHOCK",
                        "유가 공급 충격",
                        "중동 갈등·산유국 감산 등으로 유가가 급등하고 위험회피가 커질 때",
                        Map.of("POLICY_RATE", 15, "OIL_SUPPLY", 90, "TRADE_TARIFF", 10, "LABOR_STRESS", 10, "MARKET_FEAR", 70)
                ),
                new SimulatorPreset(
                        "TARIFF_WAR",
                        "관세 · 무역 갈등 격화",
                        "주요국 간 관세 인상과 수출 규제가 강화되어 교역 불확실성이 커질 때",
                        Map.of("POLICY_RATE", 15, "OIL_SUPPLY", 10, "TRADE_TARIFF", 90, "LABOR_STRESS", 20, "MARKET_FEAR", 55)
                ),
                new SimulatorPreset(
                        "RECESSION",
                        "고용 둔화 (침체 우려)",
                        "실업수당이 늘고 경기가 꺾이면서 안전자산 선호와 금리 인하 기대가 커질 때",
                        Map.of("POLICY_RATE", -45, "OIL_SUPPLY", -40, "TRADE_TARIFF", 15, "LABOR_STRESS", 85, "MARKET_FEAR", 65)
                ),
                new SimulatorPreset(
                        "RATE_CUT",
                        "완화적 금리 인하",
                        "물가가 안정되고 중앙은행이 금리를 내려 시중 유동성이 풀릴 때",
                        Map.of("POLICY_RATE", -80, "OIL_SUPPLY", -15, "TRADE_TARIFF", -15, "LABOR_STRESS", -15, "MARKET_FEAR", -25)
                )
        );

        return new SimulatorPayload(drivers, reactions, themes, presets);
    }

    public IndicatorHelp helpFor(String key) {
        return switch (key) {
            case "DGS10" -> new IndicatorHelp(
                    "미국 10년물 국채금리 (DGS10)",
                    "미국 정부가 10년 동안 돈을 빌릴 때 적용되는 금리로, 전 세계 자산 가격을 계산하는 기준(할인율) 역할을 합니다.",
                    "미래 이익의 현재 가치가 줄어들어 기술주·성장주·부동산에 부담이 커집니다.",
                    "할인율 부담이 줄어 성장주·리츠·채권 가격에 우호적인 환경이 됩니다.",
                    List.of("기준금리 기대(2년물) ↑ → 10년물 ↑", "기대인플레 ↑ → 10년물 ↑"),
                    "성장주·반도체·리츠에는 반대 방향, 보험·금융에는 완만한 상승 시 우호적입니다."
            );
            case "DGS2" -> new IndicatorHelp(
                    "미국 2년물 국채금리 (DGS2)",
                    "향후 1~2년간 연준(Fed)이 기준금리를 올릴지 내릴지에 대한 시장의 기대를 가장 빠르게 반영하는 금리입니다.",
                    "시장이 '금리 인상 또는 고금리 장기화'를 예상하고 있다는 뜻입니다.",
                    "시장이 '향후 금리 인하'를 선반영하고 있다는 뜻입니다.",
                    List.of("2년물 ↑ → 시중 유동성(NFCI) 축소", "2년물 ↑ → 실질금리 ↑ · 달러(DXY) 강세 · 시차를 두고 물가 억제"),
                    "급등 시 증시 전반(특히 성장주·바이오·리츠)에 부담, 보험·은행에는 상대적 방어."
            );
            case "DFII10" -> new IndicatorHelp(
                    "미국 10년물 실질금리 (TIPS · DFII10)",
                    "명목 10년물 국채금리에서 예상 물가상승률(기대인플레)을 뺀 '진짜 이자율'입니다.",
                    "안전한 국채만 들고 있어도 실질 수익이 높아지므로, 위험자산(주식·금)의 매력이 떨어집니다.",
                    "현금·채권의 실질 매력이 줄어 주식·금·부동산 같은 자산으로 자금이 이동하기 쉽습니다.",
                    List.of("금리 기대(2년물) ↑ → 실질금리 ↑", "고용 둔화(침체 우려) → 금리인하 기대 → 실질금리 ↓"),
                    "나스닥·AI·반도체·바이오·리츠·금과 가장 뚜렷한 역(-)의 관계를 보입니다."
            );
            case "T10Y2Y" -> new IndicatorHelp(
                    "장단기 금리차 (10년물 − 2년물)",
                    "장기(10년) 국채금리에서 단기(2년) 국채금리를 뺀 값입니다. 보통 길게 빌려줄수록 이자가 높아 양수(+)가 정상입니다.",
                    "양수(+) 확대: 경기가 정상적이거나, 반대로 침체 직전 단기금리가 급락하며 정상화되는 구간일 수 있습니다.",
                    "음수(−, 역전): 단기 긴축이 너무 강해 향후 경기 둔화·침체 우려가 크다는 대표 경고 신호입니다.",
                    List.of("긴축 지속 → 단기금리 급등 → 금리차 역전", "경기 둔화 가시화 → 단기금리 급락 → 금리차 재확대"),
                    "역전 자체보다 역전이 오래 지속된 뒤 고용 지표가 꺾일 때 증시 변동성이 커집니다."
            );
            case "CNN_FG" -> new IndicatorHelp(
                    "CNN Fear & Greed (공포·탐욕 지수)",
                    "주가 모멘텀, 옵션 풋/콜 비율, 정크본드 수요, VIX 등 7가지 시장 데이터를 종합해 0(극단적 공포)~100(극단적 탐욕)으로 수치화한 심리 지표입니다.",
                    "75 이상(탐욕): 시장이 과열되어 작은 악재에도 차익실현 매물이 나오기 쉽습니다.",
                    "25 이하(공포): 투자 심리가 얼어붙은 상태로, 단기 급락 위험이 크지만 역발상 바닥 신호로도 참고합니다.",
                    List.of("VIX ↑ · 신용스프레드 ↑ → 공포 구간 진입"),
                    "단독 매매 기준보다는 현재 시장 온도가 과열인지 침체인지 확인하는 체온계로 씁니다."
            );
            case "BAMLH0A0HYM2" -> new IndicatorHelp(
                    "하이일드 신용스프레드 (HY OAS)",
                    "안전한 미국 국채와 신용등급이 낮은 회사채(투기등급) 사이의 금리 격차입니다.",
                    "기업 부도 위험이 커지고 자금 조달이 막히고 있다는 뜻입니다(3.8% 이상 주의, 4.5% 이상 위험).",
                    "기업 자금 사정이 원활하고 시스템 위기 가능성이 낮다는 뜻입니다(주가가 빠져도 단순 조정일 가능성).",
                    List.of("고용 둔화 ↑ · 시장 공포(VIX) ↑ · 고금리 지속 → 스프레드 확대"),
                    "급등 시 금융·중소형주·바이오·리츠 등 부채/자금조달 민감 테마가 크게 흔들립니다."
            );
            case "NFCI" -> new IndicatorHelp(
                    "시카고연은 금융여건지수 (NFCI)",
                    "금리, 신용스프레드, 주식·채권 변동성 등 100여 개 금융 지표를 종합해 '시중에 돈이 얼마나 잘 도는지'를 보여 줍니다.",
                    "0 이상(양수): 평소보다 금융 환경이 빡빡하고(긴축) 유동성이 마르고 있다는 뜻입니다.",
                    "0 미만(음수): 평소보다 자금 조달이 수월하고 시중 유동성이 완화적이라는 뜻입니다.",
                    List.of("금리 인상 ↑ · 시장 공포 ↑ → NFCI 상승(긴축)"),
                    "음수 구간이 유지되면 증시 하락이 제한적이고, 양수로 급등하면 약세장 경계 신호입니다."
            );
            case "EPUTRADE" -> new IndicatorHelp(
                    "무역정책 불확실성 지수 (EPUTRADE)",
                    "주요 언론 보도 중 관세, 무역 분쟁, 수출 규제 관련 기사 빈도를 수치화한 공식 불확실성 지수(월간)입니다.",
                    "관세 전쟁이나 공급망 규제 우려가 커져 기업의 원가·수출 전망이 불투명해집니다.",
                    "무역 갈등이 진정되어 글로벌 교역과 수출 기업 환경이 안정됩니다.",
                    List.of("관세 격화 ↑ → 수입물가(인플레) ↑ · 강달러 ↑ · 글로벌 교역 위축"),
                    "반도체·2차전지·해운·소재 등 글로벌 공급망/수출 테마에 부담, 방산·금은 방어."
            );
            case "^VIX" -> new IndicatorHelp(
                    "VIX 변동성 지수 (공포지수)",
                    "S&P 500 옵션 가격을 바탕으로 향후 30일간 미국 증시가 얼마나 크게 출렁일지 시장이 예상하는 수치입니다.",
                    "18 이상이면 주의, 25 이상이면 위험(단기 공포·투매) 구간으로 봅니다.",
                    "12~16 구간은 시장이 매우 평온하고 위험선호 심리가 안정적이라는 뜻입니다.",
                    List.of("지정학 위기 · 돌발 악재 → VIX 급등 → 안전자산(달러·금·국채) 선호 · 신용리스크 확대"),
                    "급등 시 고베타 성장주·반도체·항공에 부담, 방산·필수소비재·금에 우호적입니다."
            );
            case "ICSA" -> new IndicatorHelp(
                    "주간 신규 실업수당 청구건수 (ICSA)",
                    "미국에서 지난 한 주 동안 새로 실업수당을 신청한 사람 수입니다. 매주 목요일 발표되어 경기 둔화를 가장 빨리 포착합니다.",
                    "26만~30만 건 이상으로 추세 상승하면 기업 해고가 늘며 경기 침체 우려가 커집니다.",
                    "20만 건 초반에서 안정적이면 노동시장과 소비 여력이 탄탄하다는 뜻입니다.",
                    List.of("실업수당 ↑(고용 둔화) → 소비·물가 둔화(↓) · 금리인하 기대(실질금리 ↓) · 신용리스크 ↑"),
                    "경기 둔화 초기엔 경기소비재·산업재에 부담, 장기국채·필수소비재·유틸리티에 우호."
            );
            case "CPIAUCSL", "T10YIE" -> new IndicatorHelp(
                    "물가 압력 (CPI · 10년 기대인플레이션)",
                    "소비자가 체감하는 물가 상승률(CPI)과 채권 시장이 예상하는 향후 10년 평균 물가상승률(T10YIE)입니다.",
                    "물가 압력이 높으면 중앙은행이 금리를 내리기 어렵고 가계 실질 소비 여력이 줄어듭니다.",
                    "물가가 2% 안팎으로 안정되면 금리 인하 여력이 생겨 주식·채권 모두에 우호적입니다.",
                    List.of("유가 ↑ · 관세 ↑ → 물가 압력 ↑", "금리 인상 ↑ · 고용 둔화 ↑ → 물가 압력 ↓"),
                    "예상보다 높은 물가는 경기소비재·장기국채·성장주에 부담, 에너지·금에는 헤지 성격."
            );
            case "DX-Y.NYB" -> new IndicatorHelp(
                    "달러 인덱스 (DXY)",
                    "유로·엔·파운드 등 주요 6개국 통화 대비 미국 달러의 상대적 가치를 나타냅니다(기준 100).",
                    "강달러는 미국 밖(한국·신흥국) 자금 유출 압력과 원자재 가격 하락 압력을 만듭니다.",
                    "약달러는 글로벌 유동성 확장과 신흥국·한국 증시 외국인 수급에 우호적입니다.",
                    List.of("미국 금리 ↑ · 시장 공포(VIX) ↑ · 관세 ↑ → 강달러(DXY ↑)"),
                    "강달러 시 소재·신흥국·금에는 부담, 달러 매출 비중이 큰 국내 수출/조선주엔 일부 완충."
            );
            case "DFEDTARU" -> new IndicatorHelp(
                    "연준 기준금리 상단 (DFEDTARU)",
                    "연준이 정한 기준금리 목표 범위의 윗값입니다. 2년물 금리와 비교하면 시장이 앞으로의 정책을 어떻게 보는지 알 수 있습니다.",
                    "기준금리가 높을수록 단기 자금 조달 비용이 커집니다.",
                    "기준금리가 내려가면 시중 유동성이 풀리고 대출·투자 여건이 나아집니다.",
                    List.of("2년물 > 기준금리 → 인상 기대", "2년물 < 기준금리 → 인하 기대"),
                    "인하 기대가 커지면 성장주·바이오·리츠에 우호, 인상 기대가 커지면 부담입니다."
            );
            case "^MOVE" -> new IndicatorHelp(
                    "MOVE 채권 변동성 지수",
                    "미국 국채 옵션 가격으로 계산한 채권 시장의 예상 변동성입니다. 채권판 VIX로 불립니다.",
                    "100 이상이면 주의, 120 이상이면 위험 구간입니다. 금리가 크게 출렁여 담보 가치와 자금 조달이 흔들릴 수 있습니다.",
                    "100 미만이면 금리 경로에 대한 시장의 생각이 비교적 모여 있다는 뜻입니다.",
                    List.of("물가·정책 불확실성 ↑ → MOVE ↑ → 유동성 축소 · 신용스프레드 확대"),
                    "급등 시 은행·리츠·성장주에 부담이며, 주식 변동성(VIX)보다 먼저 움직이기도 합니다."
            );
            case "GC=F" -> new IndicatorHelp(
                    "금 선물 (GC=F)",
                    "대표 안전자산인 금의 온스당 달러 가격입니다. 이자가 없어 실질금리와 달러에 민감합니다.",
                    "지정학 불안, 실질금리 하락, 달러 약세, 중앙은행 매입이 겹칠 때 오르기 쉽습니다.",
                    "실질금리 상승이나 달러 강세로 보유 매력이 줄 때 내리기 쉽습니다.",
                    List.of("실질금리 ↑ · 달러 ↑ → 금 ↓", "시장 공포 ↑ → 안전자산 선호 → 금 ↑"),
                    "금 ETF와 금광주에 직접 영향을 주며, 주식 급락기에 분산 효과를 기대할 수 있습니다."
            );
            case "BZ=F" -> new IndicatorHelp(
                    "브렌트유 (BZ=F)",
                    "북해산 원유 선물 가격으로, 전 세계 원유 거래의 기준이 되는 대표 유가입니다. 호르무즈 해협 같은 해상 길목(초크포인트)이 막히면 공급 차질과 우회 운송비가 이 가격에 먼저 반영됩니다.",
                    "세계 에너지·운송 비용이 올라 물가를 자극하고, 한국 같은 원유 수입국의 무역수지에 부담이 됩니다.",
                    "기업 원가와 물가 압력이 줄지만, 급락이라면 세계 수요 둔화 신호일 수 있습니다.",
                    List.of("공급 차질·지정학 불안 ↑ → 브렌트유 ↑ → 물가 압력 ↑", "세계 경기 둔화 → 원유 수요 ↓ → 브렌트유 ↓"),
                    "에너지·방산·원자력에는 수혜, 항공·여행·경기소비재에는 직접적인 부담입니다."
            );
            case "PCEPILFE" -> new IndicatorHelp(
                    "근원 PCE 물가 (전년 대비)",
                    "미국 가계가 쓴 돈의 가격 변화에서 변동이 큰 식품·에너지를 뺀 물가입니다. 연준이 정책을 정할 때 가장 중시하며, 물가 목표는 2%입니다.",
                    "3% 이상이면 목표와 거리가 멀어 연준이 금리를 내리기 어렵습니다.",
                    "2%대 초반까지 내려오면 연준이 금리를 내릴 여지가 커집니다.",
                    List.of("임금·서비스 물가 ↑ · 관세 ↑ → 근원 PCE ↑", "근원 PCE ↑ → 금리 인하 지연 → 실질금리 ↑"),
                    "높게 유지되면 성장주·리츠·장기국채에 부담, 둔화하면 증시 전반에 우호적입니다."
            );
            case "UNRATE" -> new IndicatorHelp(
                    "미국 고용 (실업률 · 비농업 고용)",
                    "실업률(UNRATE)과 비농업 고용자 수(PAYEMS)의 3개월 평균 증감을 함께 봅니다. 월별 고용 수치는 출렁임과 수정이 커서 3개월 평균으로 읽습니다.",
                    "실업률이 최근 1년 최저치보다 0.5%p 이상 오르면 과거 침체 초입과 비슷한 흐름입니다.",
                    "실업률이 낮아도 고용 증가가 함께 줄면 일자리와 구직자가 같이 줄어든 결과일 수 있습니다.",
                    List.of("고용 둔화 → 소비 ↓ · 물가 ↓ → 금리 인하 기대 ↑", "신규 실업수당(주간) ↑ → 실업률(월간) ↑"),
                    "고용이 견조하면 경기소비재·산업재에 우호, 꺾이면 장기국채·필수소비재가 상대적으로 유리합니다."
            );
            case "OECD_CLI_G20" -> new IndicatorHelp(
                    "OECD 경기선행지수 (G20 · 중국)",
                    "주문·재고·심리·금융 지표를 묶어 6~9개월 뒤 경기 방향을 미리 보여 주는 월간 지수입니다. 100이 장기 추세이며, 지난 값이 매달 수정되므로 수치보다 방향을 봅니다.",
                    "100 위에서 오르면 확장, 100 위에서 내리면 둔화 국면으로 읽습니다.",
                    "100 아래에서 내리면 위축, 100 아래에서 오르면 회복 국면으로 읽습니다.",
                    List.of("세계 제조업·교역 ↑ → 선행지수 ↑", "중국 선행지수 ↓ → 원자재 수요·아시아 수출 ↓"),
                    "상승 국면에서는 산업재·소재·반도체와 한국 수출주에 우호적이고, 하락 국면에서는 방어 섹터가 유리합니다."
            );
            case "COPPER_GOLD" -> new IndicatorHelp(
                    "구리 / 금 비율 (Copper / Gold Ratio)",
                    "경기 확장에 쓰이는 산업 금속(구리) 가격을 대표 안전자산(금) 가격으로 나눈 비율입니다.",
                    "비율 상승: 안전자산보다 산업 수요가 강해 글로벌 경기 낙관·위험선호(Risk-On) 신호입니다.",
                    "비율 하락: 경기 우려나 지정학 불안으로 안전자산(금) 선호가 강해지는 Risk-Off 신호입니다.",
                    List.of("고용 견조 · VIX 안정 → 비율 ↑", "경기 둔화 · 지정학 공포 → 비율 ↓"),
                    "상승 국면에서는 산업재·소재·반도체 등 경기민감주가, 하락 국면에서는 금·국채·필수소비재가 유리합니다."
            );
            case "KRW=X" -> new IndicatorHelp(
                    "원·달러 환율 (USD/KRW)",
                    "1달러를 사기 위해 필요한 원화 금액입니다. 한국 증시 외국인 수급과 밀접하게 연동됩니다.",
                    "환율 급등(원화 약세) 시 외국인 투자자 입장에서 환차손 우려로 국내 주식 매도 압력이 커집니다.",
                    "환율 안정·하락(원화 강세) 시 외국인 자금 유입에 우호적인 환경이 됩니다.",
                    List.of("DXY 강달러 ↑ · 관세/지정학 불안 ↑ → USD/KRW ↑"),
                    "급등 시 코스피 전반에 수급 부담이지만, 달러 결제 비중이 높은 조선·일부 수출주에는 실적 완충."
            );
            case "JPY=X" -> new IndicatorHelp(
                    "엔·달러 환율 (USD/JPY)",
                    "1달러당 엔화 가치입니다. 글로벌 저금리 엔화 자금(엔 캐리 트레이드) 흐름을 읽는 지표입니다.",
                    "완만한 엔저 유지 시 글로벌 유동성에 큰 충격이 없습니다.",
                    "급격한 엔화 강세(환율 급락) 시 엔 캐리 청산으로 글로벌 증시가 동반 출렁일 수 있습니다.",
                    List.of("미국-일본 금리차 축소 · 공포 확대 → 엔화 강세(USD/JPY ↓)"),
                    "단기 급락(엔고 쇼크) 시 기술주·위험자산 전반의 변동성 확대 요인이 됩니다."
            );
            case "CNY=X" -> new IndicatorHelp(
                    "위안·달러 환율 (USD/CNY)",
                    "미·중 무역 갈등과 중국 경기 흐름이 가장 먼저 반영되는 실시간 환율 프록시입니다.",
                    "환율 상승(위안화 약세)은 관세 압박이나 중국 경기 둔화 우려가 커졌음을 뜻합니다.",
                    "환율 하락(위안화 강세)은 미·중 갈등 완화 또는 중국 경기 부양 기대를 반영합니다.",
                    List.of("관세 갈등 ↑ → 위안화 약세(USD/CNY ↑) → 한국 원화·아시아 증시 동조 압력"),
                    "반도체·2차전지·소재 등 중국 공급망/수요 연계 테마의 체감 온도를 보여 줍니다."
            );
            case "RSP_SPY" -> new IndicatorHelp(
                    "시장 폭 (RSP / SPY 비율)",
                    "S&P 500 500개 종목을 똑같은 비중으로 담은 ETF(RSP)를 시가총액 가중 ETF(SPY)로 나눈 비율입니다.",
                    "비율 상승: 소수 빅테크뿐 아니라 시장 전체 종목이 고르게 오르는 건강한 상승장입니다.",
                    "비율 하락: 지수는 올라도 초대형주 몇 종목에만 자금이 쏠려 내부 체력이 약해졌다는 신호입니다.",
                    List.of("유동성 완화 · 경기 확산 → 시장 폭 ↑"),
                    "지표가 꺾일 때는 추격 매수보다 방어적 분산이나 선별 대응이 유리합니다."
            );
            default -> new IndicatorHelp(
                    key,
                    "글로벌 금융시장의 방향성과 투자 심리를 추적하는 핵심 지표입니다.",
                    "최근 1년 평균 대비 높은 구간에 위치해 있습니다.",
                    "최근 1년 평균 대비 낮은 구간에 위치해 있습니다.",
                    List.of("거시 금리·유동성·변동성과 연동되어 움직입니다."),
                    "추세(1D 변화)와 1년 백분위 위치를 함께 확인해 시장 온도를 판단하세요."
            );
        };
    }

    private static int totalScore(List<ShockComponent> components, ToDoubleFunction<ShockComponent> score) {
        double sum = components.stream().mapToDouble(score).sum();
        return (int) Math.round(Math.max(-100, Math.min(100, sum)));
    }

    private static int dailyScore(List<ShockComponent> components) {
        return totalScore(components.stream()
                .filter(c -> StalenessDecay.Cadence.DAILY.label.equals(c.cadence()))
                .toList(), ShockComponent::rawScore);
    }

    private ThemeImpactItem theme(
            String id,
            String group,
            String name,
            String ticker,
            Function<String, EtfMetric> lookup,
            Map<String, Double> weights,
            IndicatorHelp help
    ) {
        EtfMetric m = lookup.apply(ticker);
        String priceFmt = ticker.endsWith(".KS")
                ? String.format(Locale.US, "%,.0f원", m.price())
                : String.format(Locale.US, "$%.2f", m.price());
        String chgLabel = String.format(Locale.US, "%+.2f%%", m.change1DPct());
        return new ThemeImpactItem(
                id, group, name, ticker, priceFmt,
                m.change1DPct(), chgLabel, m.changePeriod(), m.ma20GapPct(),
                weights, help, m.demo(), m.asOfDate(), m.cached(), m.fetchedAt()
        );
    }

    private IndicatorHelp themeHelp(String title, String summary, String favorable, String burden) {
        return new IndicatorHelp(
                title,
                summary,
                favorable,
                burden,
                List.of("시뮬레이터 슬라이더를 움직이면 이 테마에 영향을 주는 핵심 거시 지표 기여도가 자동 계산됩니다."),
                favorable + " " + burden
        );
    }
}
