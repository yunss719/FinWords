# Global Macro Trend Dashboard (MVP)

금리·물가·신용·무역정책·변동성·글로벌 지수를 한 화면에서 추적해 **시장의 전체적인 추세와 국면(Regime)**을 읽기 위한 개인용 대시보드입니다.

- **Backend:** Spring Boot 3.4 (Java 21) — FRED / Yahoo Finance / CNN Fear & Greed 주기 수집 + 캐시 + 국면 판정 API
- **Frontend:** React + TypeScript + Vite + Tailwind CSS + `shadcn/ui` 컴포넌트 구조 + Recharts
- **Design System:** `shadcn/ui` 클린 표준 (시맨틱 컬러 토큰, 라이트/다크 전환, `gap-*` 레이아웃, 고정폭 숫자 정렬)

## 포함된 지표

| 소스 | 지표 | 용도 |
|---|---|---|
| **FRED** | `DGS10`, `DGS2`, `DFEDTARU`, `DFII10`, `T10Y2Y` | 할인율 · 기준금리 상단과 2년물의 차이(정책 기대) · 실질금리 · 장단기 금리차 |
| **FRED** | `BAMLH0A0HYM2`, `NFCI` | 하이일드 신용스프레드 · 금융여건(유동성) |
| **FRED** | `ICSA`, `UNRATE`, `PAYEMS` | 주간 신규 실업수당 · 실업률 · 비농업 고용 3개월 평균 증감 |
| **FRED** | `CPIAUCSL`, `PCEPILFE` | CPI · 근원 PCE (전년비) |
| **FRED** | `EPUTRADE` | 무역·관세 정책 불확실성 |
| **Yahoo Finance** | `^GSPC`, `^IXIC`, `^KS11`, `^SOX` | 미국·한국·반도체 대표 지수 추세 |
| **Yahoo Finance** | `^VIX`, `^MOVE`, `DX-Y.NYB`, `KRW=X`, `JPY=X`, `CNY=X` | 주식·채권 변동성 · 달러 강세 · 환율 압력 |
| **Yahoo Finance** | `BZ=F`, `GC=F`, `HG=F`/`GC=F`, `RSP`/`SPY` | 브렌트유(유가는 브렌트로 통일) · 금 · 구리/금 비율 · 시장 폭(Breadth) |
| **OECD** | 경기선행지수 G20 · 중국 (키 불필요) | 세계 성장 방향 (월간 추세) |
| **CNN** | Fear & Greed JSON | 종합 투자 심리 지수 (0~100) |

**핵심 7개**는 실질금리 · 달러인덱스 · 하이일드 스프레드 · 브렌트유 · 근원 PCE · 미국 고용 · OECD 경기선행지수이고, 나머지는 보조 지표로 표시합니다.

### 읽는 법과 계산 기준
- **색**은 신호등 전용입니다(안정 초록 · 주의 주황 · 위험 빨강 · 보통 회색, 기준은 `MacroThresholds`). 변화량과 MA20 추세 같은 단순 방향은 중립색과 ▲/▼로 표시합니다. **점**은 최근 1년 중 위치입니다.
- **지수·환율 테이블**의 `역할`은 지표의 고정 성격이고, `추세 (1M)`는 최근 20거래일 평균(MA20) 대비 현재값의 방향(상승·하락·보합)입니다. 지수·원자재·비율은 ±1%, 환율은 ±0.5% 안이면 보합이며, 임계값(USD/KRW 1,400 · USD/CNY 7.25 · 브렌트유 90달러) 이상이면 주의 문구를 우선 표시합니다.
- **무역 불확실성 경계선**은 최근 10년 분포의 상위 10%로 매번 다시 계산합니다.
- **테마 영향**에서 주간·월간 자료는 발표 주기(7일·30일)가 지날 때마다 비중이 절반으로 줄고(`StalenessDecay`), 실제 1D와의 일치 여부는 ETF와 기준일이 같은 일간 원인만으로 점수를 다시 계산해 판정합니다. 점수는 주가 전망이 아니라 거시 여건 민감도입니다.
- **변화 기간**은 중간 관측이 빠지면 `1D`·`월간` 대신 `12/22 대비`·`9월 대비`처럼 실제 비교 대상을 표시합니다.
- **스트레스 점수(0~100)**는 금리·신용·유동성·변동성·물가·달러·유가·성장·고용·무역 지표를 각각 0~1로 환산해 가중 평균한 값입니다(`MacroRegimeService`).
- **국면**은 순서대로 판정합니다. ① 경색 신호(하이일드 3.8%↑ · NFCI 0 초과 · 실업률 저점 대비 0.5%p↑ · VIX 25↑ · MOVE 100↑)가 둘 이상이거나 하이일드 4.5%↑ · NFCI 0.25 초과 · 점수 65↑이면 `위험 회피 · 경계`, ② 고금리·물가·고유가·관세 중 둘 이상이면 `○○·○○ 부담`, ③ 금리·물가·신용·변동성이 모두 안정이고 점수 35 이하면 `안정 · 성장`, ④ 나머지는 `중립 · 혼조`입니다.
- **국면 판정**은 한 번도 수집하지 못한 지표(샘플 값)를 제외하고 계산하며, 제외한 지표를 근거에 표시합니다. 수집률(가중치 기준)이 60% 미만이거나 실질금리·근원 PCE·하이일드 스프레드 중 둘 이상이 없으면 `판정 보류`로 두고, 확인된 경색·부담 신호만 보여 줍니다.
- **미수집 원인**은 테마 점수에서 0점으로 제외하고, 시뮬레이터에는 현재값 대신 `미수집`과 변화량만 표시합니다.
- **월물 교체**: 브렌트·금·구리 연속물의 마지막 두 거래일을 개별 월물(예: `BZG27.NYM`) 종가와 맞춰 보고, 서로 다른 월물이면 1D 변화와 원인 점수에서 빼고 `월물 교체`로 표시합니다. 변화폭으로 추정하지 않으므로 같은 월물의 실제 급락은 그대로 반영합니다. 차트·5D·MA20은 연속물 원값이라 교체 갭이 남아 있습니다.
- **수집 상태(`dataSource`)**: `LIVE` 모두 새로 수집 · `PARTIAL` 일부만 수집 · `CACHED` 이번에는 모두 실패해 이전 값 유지 · `DEMO` 수집 이력 없음. 마지막 성공·시도 시각과 개수는 `refresh`에 있습니다.

## M8 구동 방법

### 1. 환경변수 준비
```bash
cp .env.example .env
# .env 파일에 FRED_API_KEY 및 CORS_ALLOWED_ORIGINS(Cloudflare 도메인) 입력
```

### 2-A. Docker Compose로 한 번에 실행 (권장 · M8 + Cloudflare Tunnel)
```bash
docker compose up -d --build
```
- 모든 시간대는 `Asia/Seoul`(KST) 기준으로 통일됩니다.
- 컨테이너 포트는 `127.0.0.1:5173`(프론트) · `127.0.0.1:8080`(백엔드)로만 열려 있어 Cloudflare Tunnel(`cloudflared`) 연결에 안전합니다.
- Cloudflare Tunnel ingress 예시:
  ```yaml
  ingress:
    - hostname: macro.example.com
      service: http://127.0.0.1:5173
    - service: http_status:404
  ```
- 변화량 기준: 이미 일간(`1d`) 시계열을 한 번에 받아 캐싱하므로 **추가 API 호출이나 리소스 부담 없이** 일간 지표는 **`1D`(직전 거래일 대비)**로 계산합니다. 주간(`NFCI`, `ICSA`)·월간(`EPUTRADE`, `CPI`) 지표는 발표 주기에 맞게 표기합니다.

### 2-B. 로컬 개발 실행
```bash
# Backend (Java 21 + Gradle 필요)
cd backend
./gradlew bootRun

# Frontend (Node 20+ 필요)
cd frontend
npm install
npm run dev
```

## API 엔드포인트

- `GET /api/macro/overview` — 현재 국면 판정, 핵심 지표 7개, 보조 지표, 글로벌 지수 요약
- `GET /api/macro/history?key=DGS10&range=1Y` — 개별 지표 시계열 (`1M`, `3M`, `6M`, `1Y`)
- `POST /api/macro/refresh` — 외부 API 즉시 재수집 (60초 안에 다시 부르면 건너뛰고 `refresh.skipped: true`)

> **참고:** 외부 API 키가 없거나 일시적으로 요청이 실패하면, 서버가 기동 실패로 멈추지 않고 `dataSource: "DEMO"` 플래그와 함께 샘플 데이터를 반환해 UI가 항상 확인 가능하도록 구성되어 있습니다.
