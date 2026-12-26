package com.finwords.macro.leading;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/** 선행 신호에 쓰는 종목 목록. 종목을 바꿀 때는 이 파일만 고칩니다. */
final class LeadingUniverse {

    record Company(String symbol, String name, String country) {}

    record Sector(String name, List<Company> companies) {}

    static final Sector FINANCIALS = new Sector("금융", List.of(
            new Company("JPM", "JP모건", "미국"),
            new Company("BAC", "뱅크오브아메리카", "미국")));

    static final Sector INDUSTRIALS = new Sector("산업·운송", List.of(
            new Company("CAT", "캐터필러", "미국"),
            new Company("FDX", "페덱스", "미국"),
            new Company("UNP", "유니언퍼시픽", "미국")));

    static final List<Sector> SECTORS = List.of(
            new Sector("반도체·AI", List.of(
                    new Company("NVDA", "엔비디아", "미국"),
                    new Company("TSM", "TSMC", "대만(미국 상장)"),
                    new Company("005930.KS", "삼성전자", "한국"),
                    new Company("000660.KS", "SK하이닉스", "한국"))),
            FINANCIALS,
            INDUSTRIALS,
            new Sector("소비", List.of(
                    new Company("WMT", "월마트", "미국"),
                    new Company("AMZN", "아마존", "미국"),
                    new Company("HD", "홈디포", "미국"))),
            new Sector("에너지·소재", List.of(
                    new Company("XOM", "엑슨모빌", "미국"),
                    new Company("FCX", "프리포트맥모란", "미국"))));

    /** 경기에 민감한 업종 ETF: 산업재, 임의소비재 */
    static final List<String> CYCLICALS = List.of("XLI", "XLY");
    /** 경기를 덜 타는 업종 ETF: 필수소비재, 유틸리티 */
    static final List<String> DEFENSIVES = List.of("XLP", "XLU");
    /** 시장 전체. 이 종목의 거래일을 계산 기준일로 씁니다. */
    static final String MARKET = "SPY";

    static final String VIX = "^VIX";
    /** Baa 회사채와 10년 국채의 금리 차이. 하이일드 스프레드는 3년치만 제공돼 대신 씁니다. */
    static final String CREDIT = "BAA10Y";

    private LeadingUniverse() {}

    static List<Company> companies() {
        return SECTORS.stream().flatMap(s -> s.companies().stream()).toList();
    }

    static List<String> yahooSymbols() {
        Set<String> symbols = new LinkedHashSet<>(List.of(MARKET, VIX));
        symbols.addAll(CYCLICALS);
        symbols.addAll(DEFENSIVES);
        companies().forEach(c -> symbols.add(c.symbol()));
        return new ArrayList<>(symbols);
    }

    /** 수집 상태 안내에 쓰는 이름 */
    static String nameOf(String symbol) {
        return companies().stream()
                .filter(c -> c.symbol().equals(symbol))
                .map(Company::name)
                .findFirst()
                .orElse(symbol);
    }

    static List<String> symbols(Sector... sectors) {
        return Stream.of(sectors).flatMap(s -> s.companies().stream()).map(Company::symbol).toList();
    }
}
