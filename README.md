# Global Macro Trend Dashboard (MVP)

금리·물가·신용·무역정책·변동성·글로벌 지수를 한 화면에서 추적해 **시장의 전체적인 추세와 국면(Regime)**을 읽기 위한 개인용 대시보드입니다.

- **Backend:** Spring Boot 3.4 (Java 21) — FRED / Yahoo Finance / CNN Fear & Greed 주기 수집 + 캐시 + 국면 판정 API
- **Frontend:** React + TypeScript + Vite + Tailwind CSS + `shadcn/ui` 컴포넌트 구조 + Recharts
- **Design System:** `shadcn/ui` 클린 표준 (시맨틱 컬러 토큰, 라이트/다크 전환, `gap-*` 레이아웃, 고정폭 숫자 정렬)

## 포함된 지표

| 소스 | 지표 | 용도 |
|---|---|---|
| **FRED** | `DGS10`, `DGS2`, `DFII10`, `T10Y2Y` | 할인율 · 금리 기대 · 실질금리 · 장단기 금리차 |
| **FRED** | `BAMLH0A0HYM2`, `NFCI` | 하이일드 신용스프레드 · 금융여건(유동성) |
| **FRED** | `ICSA`, `CPIAUCSL`, `PCEPILFE` | 주간 신규 실업수당 · CPI · 근원 PCE |
| **FRED** | `EPUTRADE` | 무역·관세 정책 불확실성 |
| **Yahoo Finance** | `^GSPC`, `^IXIC`, `^KS11`, `^SOX` | 미국·한국·반도체 대표 지수 추세 |
| **Yahoo Finance** | `^VIX`, `DX-Y.NYB`, `KRW=X`, `JPY=X`, `CNY=X` | 변동성 · 달러 강세 · 환율 압력 |
| **Yahoo Finance** | `CL=F`, `HG=F`, `GC=F`, `RSP`/`SPY` | WTI 유가 · 구리/금 비율 · 시장 폭(Breadth) |
| **CNN** | Fear & Greed JSON | 종합 투자 심리 지수 (0~100) |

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

- `GET /api/macro/overview` — 현재 국면 판정, 핵심 카드, 리스크 경보등, 글로벌 지수 요약
- `GET /api/macro/history?key=DGS10&range=1Y` — 개별 지표 시계열 (`1M`, `3M`, `6M`, `1Y`)
- `POST /api/macro/refresh` — 외부 API 즉시 재수집

> **참고:** 외부 API 키가 없거나 일시적으로 요청이 실패하면, 서버가 기동 실패로 멈추지 않고 `dataSource: "DEMO"` 플래그와 함께 샘플 데이터를 반환해 UI가 항상 확인 가능하도록 구성되어 있습니다.
