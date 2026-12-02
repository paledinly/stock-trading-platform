# 기능 목록과 상태

무엇이 켜져 있고, 무엇을 판단 근거로 쓰는지 한곳에서 확인한다. 기능을 켜거나 끄거나 새로 추가하면 이 표를 같은 커밋에서 갱신한다.

## 상태 정의

| 상태 | 의미 |
| --- | --- |
| 운영 | 켜져 있고 결과를 현재 판단에 사용한다 |
| 실험 | 켜져 있지만 데이터 수집·비교용이다. 결과를 수익성 근거로 쓰지 않는다 |
| 동결 | 코드는 있지만 꺼져 있다. 다른 작업의 전제가 될 때까지 새 작업을 하지 않는다 |
| 폐기 후보 | 쓰임이 확인되지 않았다. 제거 여부를 사용자가 결정한다 |

## 목록

"코드 기본값"은 `application.yml` 기준(2026-10-14 확인)이다. "운영 PC"는 2026-10-13 당시 운영 PC `.env`를 기록한 값이며 이후 바뀌었을 수 있다(TODO: 확인 필요). "?"는 기록이 없는 항목이다.

### 수집과 기반

| 기능 | 설정 | 코드 기본값 | 운영 PC | 상태 | 문서 |
| --- | --- | --- | --- | --- | --- |
| KIS REST 연동 | `KIS_ENABLED` | 꺼짐 | 켜짐 | 운영 | [MARKET_DATA](MARKET_DATA.md) |
| 실시간 체결 WebSocket | `MARKET_REALTIME_ENABLED` | 꺼짐 | 켜짐 | 운영 | [MARKET_DATA](MARKET_DATA.md) |
| 5분봉 집계·Scanner (마감 정밀 후보 입력) | 실시간 수집에 포함 | — | 켜짐 | 운영 | [MARKET_DATA](MARKET_DATA.md) |
| 분봉 보충 | `MARKET_BACKFILL_ENABLED` | 켜짐 | 켜짐 | 운영 | [MARKET_DATA](MARKET_DATA.md#분봉-보충backfill) |
| 일봉 준비 (마감 후보용) | `CLOSING_DAILY_BACKFILL_ENABLED` | 켜짐 | 켜짐 | 운영 | [OPERATIONS](OPERATIONS.md) |
| KIS 공식 거래일 달력 | `CLOSING_CALENDAR_KIS_REFRESH_ENABLED` | 꺼짐 | 켜짐 | 운영 | [OPERATIONS](OPERATIONS.md#실시간-수집-운영시간) |
| 종목 마스터 정기 동기화 | `KIS_MASTER_SYNC_ENABLED` | 꺼짐 | 꺼짐 | 동결 | [API](API.md#종목시세) |
| 종목 마스터 최초 적재 (종목 테이블이 비었을 때만) | `KIS_MASTER_SYNC_ON_STARTUP` | 켜짐 | ? | 운영 | [README](../README.md) |
| 시장 전체 Broad 스캔 | `MARKET_WIDE_SCHEDULE_ENABLED`, `MARKET_WIDE_ENRICHMENT_ENABLED` | 꺼짐 / 켜짐 | 켜짐 / 켜짐 | 운영 | [MARKET_DATA](MARKET_DATA.md#구독과-후보) |
| 스캔 후보 = 장 전 변동성 명단 300 + 오늘 상승률 상위 ([ADR-013](decisions/ADR-013-VOLATILITY-SUBSCRIPTION-UNIVERSE.md)) | `MARKET_WIDE_VOLATILITY_ENABLED` | 켜짐 | 켜짐 | 운영 (2026-11-17~, 꺼지면 순위표 방식) | [MARKET_DATA](MARKET_DATA.md#구독과-후보) |
| Precision 정밀 구독 | `MARKET_PRECISION_ENABLED` | 꺼짐 | 켜짐 | 운영 | [OPERATIONS](OPERATIONS.md#kis-한도) |

### 전략

| 기능 | 설정 | 코드 기본값 | 운영 PC | 상태 | 문서 |
| --- | --- | --- | --- | --- | --- |
| 마감 추천 v9.1 자동 실행·가상 진입·성과 | `CLOSING_AUTOMATION_ENABLED` | 켜짐 | 켜짐 | 실험 ([ADR-008](decisions/ADR-008-CLOSING-V9-DECISION-CRITERIA.md)·[ADR-010](decisions/ADR-010-CLOSING-PRIMARY-SAMPLE-ALL-PRECISION.md) 판정 2026-11-09 "중단", 자동 실행·기록은 계속) | [TRADING_STRATEGY](TRADING_STRATEGY.md) |
| 마감 후보 관측 (미선정 후보 동일 규칙 평가) | 자동화에 포함, `CLOSING_OBSERVATION_SUBSCRIPTION_LIMIT` | 켜짐, 10 | 켜짐, 10 | 실험 | [TRADING_STRATEGY](TRADING_STRATEGY.md) |
| 마감 후보 바구니 (A 점수·B 마감 강도·C 거래대금 급증 상위 5, 무작위·전체 대비 다음 날 시가 청산 채점) | `closing.baskets.enabled` | 켜짐 | 켜짐 | 실험 (Forward 기록, 12-03부터 40일) | [CLOSING_BASKETS](CLOSING_BASKETS.md) |
| 일별 수집 완결성 | 자동화에 포함 | 켜짐 | 켜짐 | 운영 | [OPERATIONS](OPERATIONS.md#마감-파이프라인-일별-완결성) |

### 연구용 수집

| 기능 | 설정 | 코드 기본값 | 운영 PC | 상태 | 문서 |
| --- | --- | --- | --- | --- | --- |
| Trajectory 1분 Feature | `CLOSING_TRAJECTORY_ENABLED` | 꺼짐 | 켜짐 | 실험 | [CLOSING_TRAJECTORY](CLOSING_TRAJECTORY.md) |
| 수급 (외국인·기관·프로그램) | `CLOSING_TRAJECTORY_FLOW_ENABLED` | 꺼짐 | 켜짐 | 실험 | [INVESTOR_FLOW](INVESTOR_FLOW.md) |
| 지수 수집 | `CLOSING_TRAJECTORY_INDEX_ENABLED` | 꺼짐 | 꺼짐 | 동결 | [CLOSING_TRAJECTORY](CLOSING_TRAJECTORY.md) |
| 대량체결 집계 | `CLOSING_MICROSTRUCTURE_ENABLED` | 꺼짐 | 꺼짐 | 동결 | [MICROSTRUCTURE](MICROSTRUCTURE.md) |
| 호가 REST 표본 | `CLOSING_ORDERBOOK_ENABLED` | 꺼짐 | 꺼짐 | 동결 | [MICROSTRUCTURE](MICROSTRUCTURE.md) |
| 수정주가 일봉 | `MARKET_ADJUSTED_DAILY_ENABLED` | 꺼짐 | ? | 실험 | [MARKET_DATA](MARKET_DATA.md#연구용-데이터-기본-꺼짐) |
| 투자자별 일별 순매수 (2018~, 매일 20:00) | `MARKET_INVESTOR_FLOW_ENABLED` | 켜짐 | 켜짐 | 실험 | [DATABASE](DATABASE.md#investor_daily_flow--investor_flow_state-v44-연구용) |
| 상한가 직전 호가 | `CLOSING_LIMIT_UP_WATCH_ENABLED` | 꺼짐 | ? | 실험 | [OPERATIONS](OPERATIONS.md#상한가-직전-매수-연구-수집) |
| 후보 시장경고 기록 | `CLOSING_CANDIDATE_CONTEXT_ENABLED` | 꺼짐 | ? | 실험 (기록 전용) | [DATABASE](DATABASE.md#closing_candidate_context--dart_filing-v35-기록-전용) |
| DART 공시 목록 | `DART_API_KEY` 입력 여부 | 꺼짐(키 없음) | ? | 실험 (기록 전용) | [DATABASE](DATABASE.md#closing_candidate_context--dart_filing-v35-기록-전용) |

### 기록과 화면 (Web)

| 기능 | 화면 메뉴 (컴포넌트) | 상태 | 문서 |
| --- | --- | --- | --- |
| 관심종목·초기 관심종목 (`WATCHLIST_INITIAL_ENABLED`, 기본 켜짐) | 대시보드 (`Phase3App`) | 운영 | [README](../README.md) |
| 투자기록 (수동 거래 원장) | 투자기록 (`JournalPage`) | 운영 | [ADR-007](decisions/ADR-007-TRADE-LEDGER.md) |
| 시장 전체 스캐너 | 시장 전체 (`MarketWidePage`) | 운영 | [API](API.md#시장-전체-스캔) |
| 오늘의 마감 추천 | 마감 추천 (`ClosingRecommendationPage`) | 실험 | [TRADING_STRATEGY](TRADING_STRATEGY.md) |
| AI 장전 계획 기록·채점 (`AI_PLAN_EVALUATION_ENABLED`, 기본 켜짐, 매일 21:30) | AI 장전 (`AiPlanPage`) | 실험 (Forward 기록, 1단계) | [AI_PREMARKET](AI_PREMARKET.md), [ADR-012](decisions/ADR-012-AI-PREMARKET-FORWARD-RECORD.md) |
| AI 장전 계획 실시간 감시·가상 매수 (`AI_PLAN_WATCH_ENABLED`, 기본 켜짐, 08:50~15:20, 1회 `AI_PLAN_WATCH_POSITION_AMOUNT` 1,000만 원). 계획 종목을 `AI_PLAN` 출처로 구독하고 자리가 없으면 정밀 후보 자리를 양보받음. KOSPI·KOSDAQ 1분 조회, 매수 신호 때 호가 1회 | AI 장전 → 실시간 감시 (`AiWatchPanel`) | 실험 (Forward 기록, 2단계) | [AI_PREMARKET_PHASE2](AI_PREMARKET_PHASE2.md) |
| AI 후보 평가: 변동성 명단 상위 40종목 카드를 AI가 등급·위험·매수 방식·매도 기준으로 평가, 같은 명단 대비 채점(매일 21:35, `AI_PLAN_EVALUATION_ENABLED`) | AI 장전 → 후보 평가 (`AiCandidatePanel`) | 실험 (Forward 기록) | [AI_CANDIDATE_EVALUATION](AI_CANDIDATE_EVALUATION.md), [ADR-014](decisions/ADR-014-AI-CANDIDATE-EVALUATION.md) |

### 제거됨

- 2026-10-13: 장중 추천(`INTRADAY_ENABLED`), 장중 비용 Net 전용(`INTRADAY_COSTS_FOR_NET_ONLY`), 장중 진입·청산 비교 실험, 실시간 장중 추천 화면(`IntradayApp`)을 기준선 검증 실패로 제거했다([진입 비교](../audit/2026-10-13-intraday-entry-comparison/README.md), [실패 분석](../audit/2026-10-13-intraday-failure-analysis/README.md)).
- 2026-10-14 정리: 호출되지 않던 API 5개([API](API.md#삭제된-api-과거-기록)), Web의 옛 `Phase4App`/`Phase6App`/`Phase7App`/`Phase8App` 래퍼 함수와 `zustand`·`react-router-dom` 의존성, Backend의 Spring WebSocket 의존성.
- 2026-11-17: Scanner 탐지를 매수 신호처럼 보여 주던 기능을 제거했다. Web 실시간 레이더(`ScannerPage`)·성과 분석(`AnalyticsPage`)·백테스트(`BacktestPage`) 화면, Mobile 탐지·Scanner 탭, Backend 탐지 성과 계산(`DetectionPerformanceTracker`)·집계 API·Scanner 재생 API. 탐지 성과는 9~11월 평균이 비용 전에도 0 이하였고(11월 종가 기준 −0.71%), 장중 돌파 추천은 2026-10-13에 이미 실패로 판정됐다. Scanner 엔진과 탐지 저장은 마감 추천 정밀 후보 입력이라 그대로 둔다. `detection_performance` 기존 행은 보존한다.

현재 "폐기 후보"는 없다. 동결 기능 중 3개월 동안 재개 계획이 없는 것은 폐기 후보로 옮겨 사용자에게 묻는다.

## 신규 기능 추가 규칙

"마감 v9.1 1차 체크포인트까지 새 수집·전략·화면 금지" 규칙은 2026-11-10 [ADR-012](decisions/ADR-012-AI-PREMARKET-FORWARD-RECORD.md)로 풀었다(v9.1 판정 2026-11-09 "중단", 사용자 결정).

- 새 기능을 추가하면 이 표를 같은 커밋에서 갱신한다.
- 운영 기본값을 바꾸는 가중치·임계값은 같은 Universe·진입·청산·비용 조건의 비교 검증을 먼저 남긴다(AGENTS.md).
- 동결 기능은 다른 작업의 전제가 될 때만 재개하고, 재개하면 이 표의 상태를 바꾼다.
