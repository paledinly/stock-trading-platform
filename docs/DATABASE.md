# Database

## 역할

PostgreSQL은 영구 데이터의 시스템 오브 레코드다. Redis와 프로세스 메모리는 캐시와 실시간 상태이며 영구 이력으로 간주하지 않는다. Schema는 `backend/src/main/resources/db/migration`의 Flyway migration(`V1`~`V49`)으로 관리하고, `spring.jpa.hibernate.ddl-auto=validate`라 엔티티가 스키마를 바꾸지 않는다. 정확한 컬럼과 제약은 최신 migration을 기준으로 한다.

## 테이블 목록

| 영역 | 테이블 (만든 migration) |
| --- | --- |
| 종목 | `stock`(V2, 업종 코드 V46), `sector_code`(V46) |
| 관심종목 | `watchlist_group`, `watchlist_item`(V3, 실시간 고정 컬럼 V25) |
| 수동 거래 기록 | `trade`, `trade_reason`, `investment_journal`(V4) |
| 봉 | `stock_candle`(V5, `5M`·`1D`, 보충 보강 V8) |
| 탐지 | `scanner_setting`, `scanner_detection`(V6, 확장 V10~V12·V23) |
| 탐지 성과 | `detection_performance`(V7, V9). 2026-11-17부터 갱신하지 않는다(계산 코드 제거, 기존 행 보존) |
| 시장 전체 스캔 | `market_broad_snapshot`(V16, V21), `market_wide_scan_run`(V17) |
| 정밀 구독 이력 | `precision_subscription_session`(V19) |
| 마감 추천 | `closing_recommendation_run`(V20, V22), `closing_recommendation`(V13, V18, V22) |
| 다음 거래일 성과 | `overnight_performance`(V14, V22, V24), `overnight_position_decision`(V15) |
| 후보 관측 | `closing_candidate_observation`(V26) |
| 가상 진입 | `closing_paper_entry`(V30) |
| 거래일 달력 | `trading_calendar_day`(V31) |
| 일별 완결성 | `closing_daily_health`(V32, V39, V41) |
| 실시간 빈 구간 기록 | `realtime_coverage_gap`(V38) |
| 연구: Trajectory | `closing_minute_feature`, `closing_context_observation`, `closing_trajectory_snapshot`(V28) |
| 연구: 호가·대량체결 | `closing_microstructure_minute`(V29) |
| 연구: 수정주가 일봉 | `daily_adjusted_candle`, `daily_adjusted_sweep_state`(V33) |
| 연구: 상한가 직전 | `limit_up_watch`(V34, V36) |
| 연구: 정밀 깔때기 그림자 시세 | `funnel_shadow_quote`(V42) |
| 연구: 장중 5분봉 (과거 1년 재현) | `intraday_research_bar`, `intraday_research_state`(V43) |
| 연구: 투자자별 일별 순매수 | `investor_daily_flow`, `investor_flow_state`(V44) |
| 연구: 상장폐지 종목 과거 기록 | `delisted_stock`, `delisted_daily_history`(V45) |
| AI 장전 계획 (Forward 기록) | `ai_premarket_plan`, `ai_premarket_pick`, `ai_premarket_outcome`, `ai_premarket_universe`(V47, v2 칸 V48, v5 NXT 칸 V51) |
| 마감 후보 바구니 | `closing_basket_pick`(V54, 이른 NO_DATA 재채점 V55) |
| AI 장전 계획 실시간 감시 (2단계) | `ai_watch_session`, `ai_signal_event`, `ai_virtual_position`(V49, 규칙 칸 V53) |
| AI 후보 평가 (Forward 기록, ADR-014) | `ai_candidate_pool`, `ai_candidate_pool_stock`(그날 명단과 카드 글, 고정), `ai_candidate_eval`(응답 원본, 판), `ai_candidate_grade`(종목별 등급), `ai_candidate_outcome`(명단 전체 시가→종가)(V50) |
| 기록 전용: 외부 요인 | `closing_candidate_context`, `dart_filing`(V35), `market_index_daily`(V37), `overseas_daily`(V40) |
| 사용하지 않음 | `platform_schema_version`(V1), `intraday_input`, `intraday_recommendation`(V27) |

## 주요 테이블 설명

### closing_paper_entry (V30)

`(run_id, stock_code)` 기본키로 마감 평가 후보별 가상 진입을 저장한다. 평가 완료/진입 마감/원천 발생/수신/가상 진입 시각과 가격·상태를 구분하며 PENDING만 ENTERED로 바뀐다. 상태·마감 인덱스로 대기 행을 조회한다. 선정/미선정 비교 관측이 같은 기록을 쓰며 과거 v8 성과를 소급 변경하지 않는다.

### closing_daily_health (V32, V39)

`trade_date` 기본키로 마감 파이프라인 일별 완결성 판정을 저장한다. 당일 행만 갱신하고 지난 날짜는 다시 쓰지 않는다. 평가 완료시각(`run_completed_at`), 실시간 표본시각(`realtime_window_start/end`), 판정 기록시각(`checked_at`)을 구분한다. 가상 진입·후보 관측 상태별 수는 JSON 텍스트다. V39에서 판정에 쓰는 정밀 후보 관측(`precision_observation_statuses`), 참고용 Broad 관측(`broad_observation_statuses`), 기록 단계(`record_stage`: `PRELIMINARY` 15:45 · `FINAL` 18:15)를 더했다. `observation_statuses`는 합계로 남는다. V41의 `indicators`(JSON)는 판정에 쓰지 않는 참고 지표다. [판정 기준](OPERATIONS.md#마감-파이프라인-일별-완결성).

### trading_calendar_day (V31)

KIS 국내휴장일조회로 받은 날짜별 개장 여부(`market_open`), 출처, 수신시각을 저장한다. `CLOSING_CALENDAR_KIS_REFRESH_ENABLED=true`일 때만 채워진다.

### daily_adjusted_candle · daily_adjusted_sweep_state (V33, 연구용)

`daily_adjusted_candle`은 ETF·ETN을 제외한 상장 종목 전체의 수정주가 일봉을 `(stock_id, trade_date)` 기본키로 저장한다. 시점 기준 Universe(각 날짜 이전 거래대금 순위 등)를 재구성하기 위한 테이블이다. 수정주가는 기업행사 후 과거 값이 다시 계산되므로 `stock_candle`과 달리 행을 갱신하며 `fetched_at`은 마지막 기록시각이다. 운영 이동평균이 쓰는 `stock_candle`의 `1D`(원주가)는 바뀌지 않는다. `daily_adjusted_sweep_state`는 종목별 수집 범위(`covered_from`~`covered_through`)로 중단된 수집을 이어 가고 최근 구간만 다시 읽게 한다.

### ai_premarket_plan · ai_premarket_pick · ai_premarket_outcome · ai_premarket_universe (V47, V48, V51)

[ADR-012](decisions/ADR-012-AI-PREMARKET-FORWARD-RECORD.md)의 AI 장전 계획 기록이다. `ai_premarket_plan.raw_json`은 붙여넣은 원문 그대로이며 고치지 않는다. 같은 `target_date`를 다시 넣으면 `revision`이 늘어난다. `on_time`은 그날 장 시작 전 저장 여부이고, 집계는 날짜별 `on_time` 마지막 판만 쓴다. `ai_premarket_pick`은 원본에서 뽑은 종목(`kind` PICK/AVOID, 종목 마스터 id)이다. AI가 적은 가격·조건은 원본에만 있다. `ai_premarket_outcome`(종목별)과 `ai_premarket_universe`(날짜별 시장 평균)는 장 마감 뒤 `daily_adjusted_candle`로 잰 값이며 다시 채점하면 바꿔 쓴다. 채점 규칙은 [AI_PREMARKET](AI_PREMARKET.md#채점). V48은 v2 규격 칸을 더했다: `analyzed_at` null 허용, `analysis_id`, `analysis_mode`, `market_regime`, `risk_level`, 종목의 `top_priority`, `confidence`. V51은 v5 규격의 NXT 프리마켓 관찰을 원본에서 꺼내 둔 칸이다: 계획의 `nxt_status`, `nxt_as_of`, `nxt_verified`, 종목의 `nxt_status`, `nxt_eligible`, `nxt_last_price`, `nxt_change_pct`(퍼센트), `nxt_turnover`(원), `nxt_turnover_trend`, `nxt_price_retention`, `nxt_as_of`, `nxt_verified`. AI가 적은 값이며 프로그램이 잰 값이 아니다. v4 이하 계획은 null이다.

### closing_basket_pick (V54)

마감 후보 바구니 기록이다([CLOSING_BASKETS](CLOSING_BASKETS.md)). 날짜·바구니(`A`·`B`·`C`·`R`·`ALL`)·종목마다 한 줄로, 고를 때의 순위·순위 값(`metric`)·판정 포함 여부(`counted`)·고른 시각을 남긴다. 다음 거래일 일봉이 들어오면 같은 줄에 상태(`PENDING`·`COMPLETE`·`NO_DATA`·`SUSPECT`), 그날 종가, 다음 날 시가·종가, 비용 뺀 수익(종가·시가 청산), 비용 가정을 채운다. 한 번 고른 날은 다시 고르지 않는다. 추천·점수 로직은 이 표를 읽지 않는다.

### ai_watch_session · ai_signal_event · ai_virtual_position (V49, V53)

2단계 장중 감시 기록이다([AI_PREMARKET_PHASE2](AI_PREMARKET_PHASE2.md)). 틱은 저장하지 않는다. `ai_watch_session`은 날짜별 한 줄(계획 판, 구독 수, 구독 못 한 종목, 1회 금액, 규칙 버전, 시작·종료 시각)이다. `ai_signal_event`는 종목·규칙(P/A)별 상태 변화로, 원천 체결시각(`source_at`)·수신시각(`received_at`)·평가시각(`evaluated_at`)을 따로 두고 그 순간 지표를 JSON으로 남긴다. `ai_virtual_position`은 날짜·종목·규칙마다 가상 진입 한 건이며 청산 E1(구조 손절+마감)·E2(+3%/−2%)를 함께 담는다. `shadow`는 계획이 TRADE가 아니던 날의 진입이다. 청산이 나면 같은 줄을 고친다. V53은 비교 규칙(기록만, `XM`·`XC`·`XV`·`XI`·`XL`·`X0`)을 같은 표에 남기려고 두 표의 `rule`을 10자로 넓혔다. 비교 규칙은 포지션만 남기고 상태 변화는 남기지 않는다.

### limit_up_watch (V34·V36, 연구용)

거래일 15:16:15와 15:18:30에 등락률 +20% 이상 종목(KIS 등락률 순위 KOSPI·KOSDAQ 각 상위 100, 표본당 최대 40종목)의 순위 값과 10단계 호가 최우선·합계 잔량을 저장한다. 상한가 근처 종목을 15:20 진입 마감 전에 실제로 살 수 있었는지 보는 [사전 등록 연구](../audit/2026-10-14-limit-up-entry/README.md)용이다. `ranking_received_at`·`book_received_at`은 수신시각, `book_source_at`은 KIS 호가 원천시각이다. 호가 조회 실패도 `error`와 함께 행으로 남긴다. V36부터 `candidate_source`(`RANKING` 또는 최근 10분 시장 스캔 스냅샷 `BROAD_SNAPSHOT`)와 `ranking_rows`(시장별 순위 응답 건수)를 함께 저장한다. 추천 전략은 이 테이블을 읽지 않는다.

### intraday_research_bar · intraday_research_state (V43, 연구용)

KIS 과거 분봉(주식일별분봉조회)으로 재현한 장중 5분봉이다. 날마다 "그날 거래가 된 종목"(전날 거래대금 5억 원 이상 또는 당일 10억 원 이상, `daily_adjusted_candle` 기준) 전부를 대상으로 한다. 오를 것 같은 종목을 미리 고르지 않아서, 장중 흐름과 다음 날 성과의 관계를 공정하게 볼 수 있다. 당일 거래대금은 장 마감 뒤 값이므로, 분석할 때는 15:15 누적 거래대금으로 다시 걸러 미래 참조를 없앤다. 가격은 수정 전 원주가(원)이고 5분 칸 규칙은 `CandleBackfillService.aggregate`와 같다(15:20~15:29 무체결 분봉 제외, 15:30 종가 체결은 15:25 칸). `intraday_research_state`는 받은 (날짜, 종목)마다 한 행이며, 봉이 없는 날도 남겨 다시 받지 않는다. 추천 전략은 이 테이블을 읽지 않는다.

### investor_daily_flow · investor_flow_state (V44, 연구용)

KIS "종목별 투자자매매동향(일별)"(`FHPTJ04160001`)로 받은 종목별 하루 순매수다. 한 행이 (종목, 거래일)이다.

- **값:** 외국인·기관·개인의 순매수 수량(주)과 금액(백만 원)을 담는다. 기관은 세부 금액으로도 나눈다(금융투자, 투신, 사모, 은행, 보험, 종금, 연기금 등, 기타법인). 음수는 순매도다.
- **기준:** 장 마감 뒤 확정값이다. 15:15 판단에 쓰려면 전 거래일까지의 값만 써야 한다.
- **수집:** 조회 한 번에 기준일까지 30거래일이 온다. 매일 20:00에 모든 종목의 최신 구간을 채운 뒤, `MARKET_INVESTOR_FLOW_FLOOR`(기본 2018-01-01) 또는 그 종목의 첫 일봉까지 과거로 내려간다.
- **수집 상태:** `investor_flow_state`가 종목별로 받은 범위(`oldest_date`, `newest_date`)와 과거 완료 여부(`complete`)를 기억한다. 끊겨도 이어 받는다. 같은 날짜를 다시 받으면 새 값으로 바꾼다(정정 반영).
- 추천 전략은 이 테이블을 읽지 않는다.
- **연구 봉인:** 2024-11-01 ~ 2026-10-30은 시험 구간으로 봉인했다. 연구 코드는 [sealed.py](../audit/2026-11-03-investor-flow-seal/sealed.py)로만 읽고, 사전 등록 전에는 이 구간의 수익률을 보지 않는다([규칙](../audit/2026-11-03-investor-flow-seal/README.md)).

### delisted_stock · delisted_daily_history (V45, 연구용)

`stock`과 다른 모든 표에는 지금 상장된 종목만 있다. 그래서 2018년 이후 연구는 상장폐지 종목이 빠진 생존 편향을 가진다. 이 두 표가 그 빈 곳을 채운다.

- **목록:** KRX KIND 상장폐지현황(회사명, 종목코드, 폐지일자, 폐지사유, 시장)을 `POST /api/v1/market-data/delisted-history/stocks`로 넣는다. 다시 넣어도 받은 범위는 지우지 않는다.
- **값:** `investor_daily_flow`와 같은 KIS 조회(`FHPTJ04160001`)가 폐지 종목에도 응답한다. 한 행이 (종목코드, 거래일)이다. 가격은 **원주가**(수정하지 않음, 원), 거래량(주), 거래대금(원), 외국인·기관·개인·연기금·기타법인 순매수 금액(백만 원)이다. 거래정지일은 거래량 0으로 온다.
- **수집:** `POST /api/v1/market-data/delisted-history/backfill`로만 시작한다(스케줄 없음). 종목마다 폐지일부터 30거래일씩 거슬러 `MARKET_INVESTOR_FLOW_FLOOR`(기본 2018-01-01) 또는 상장일까지 받는다. 장중 보호 시간은 투자자 수급 수집과 같다. 진행은 `GET .../status`.
- 종목코드로 묶는다(`stock.id` 없음). 같은 코드가 지금 `stock`에도 있으면(재상장 등) 연구 코드가 구분한다.
- 추천 전략은 이 표들을 읽지 않는다.

### stock 업종 코드 · sector_code (V46)

- `stock.sector_large_code`, `sector_medium_code`, `sector_small_code`: KIS 종목 마스터의 지수업종 대·중·소분류 코드다. 미분류(`0000`)는 NULL이다. 코스피 코드는 0, 코스닥 코드는 1로 시작한다(예: 삼성전자 `0027` 제조 › `0013` 전기·전자). 2026-11-05 파일 기준으로 소분류는 모두 미분류다.
- `sector_code`: 코드 → 이름표. KIS 지수 코드 마스터(`idxcode.mst.zip`, 종목 마스터와 같은 폴더)에서 받는다.
- 둘 다 종목 마스터 동기화(`POST /api/v1/stocks/master/sync` 또는 `KIS_MASTER_SYNC_ENABLED` 스케줄) 때 갱신된다. 마스터의 **현재** 분류라 과거 업종 변경 이력은 없다. 상장폐지 종목은 마스터에 없어 업종이 없다.
- 추천 전략은 이 값을 읽지 않는다.

### funnel_shadow_quote (V42, 연구용)

거래일 15:20:30(진입 마감 직후, 마감이 늦춰진 날은 16:20:30)에 그날 Broad 후보와 정밀 구독 종목 전부의 KIS 현재가를 한 번씩 저장한다. 정밀이 아닌 종목은 실시간 체결이 없어서, 깔때기 단계(전체 → Broad → 정밀 → 탐지 → 평가)를 같은 진입 시각 가격으로 비교하려면 이 기록이 필요하다. `in_broad`·`in_precision`은 그날 해당 단계에 있었는지, `received_at`은 수신시각(KIS 현재가에는 원천시각이 없다)이다. 실패는 `error`와 함께 남긴다. 추천 전략은 이 테이블을 읽지 않는다.

### closing_candidate_context · dart_filing (V35, 기록 전용)

- `closing_candidate_context`: 공식 마감 평가 직후(15:16:45, 미수집분 15:19:00) 그 run의 후보마다 KIS 현재가 응답의 시장경고(`mrkt_warn_cls_code`), 투자유의, VI 적용, 단기과열, 정리매매, 관리종목, 임시정지, 종목상태 코드를 저장한다. `received_at`은 수신시각이다. 조회 실패는 `error`와 함께 남기고 다음 회차에 다시 읽는다.
- `dart_filing`: DART 공시 목록(유가·코스닥 상장사)을 접수번호 기본키로 저장한다. DART는 접수 **날짜**만 주므로 15:15 판단에 쓸 수 있는 공시는 `rcept_dt`가 판단일보다 이전인 것뿐이다. 평일 07:40과 매일 18:10에 최근 3일을 다시 읽고, 이미 있는 행은 유지한다. `DART_API_KEY`가 없으면 수집하지 않는다.
- 두 테이블 모두 추천 점수·선정에 쓰지 않는다. ADR-010 판단 기간 동안 외부 요인 가설을 나중에 사전 등록해 검증하기 위한 기록이다.

### realtime_coverage_gap (V38, 기록 전용)

장중 재시작(`RESTART`)·연결 끊김(`DISCONNECT`)으로 실시간 수신이 끊긴 구간이 종목·재구독마다 한 행이다. 키는 (`stock_code`, `resumed_at`). `lost_from`은 빈 구간 첫 5분 칸, `resumed_at`은 다시 구독된 시각(호스트 수신시각), `target_bars`는 대상 칸 수, `repaired_bars`는 끝났을 때 확정봉이 있는 칸 수, `still_missing`은 남은 칸 수(체결이 없던 칸 포함)다. 그날 표본이 연속 관측이 아니었음을 구분하는 데 쓴다.

### overseas_daily (V40, 기록 전용)

미국 지수·원/달러·EWY 일봉. 키는 (`symbol`, `trade_date`). `symbol`은 SPX·COMP·NDX·DJI·VIX·SOX·USDKRW·EWY, `source_code`는 KIS 조회 구분(`N:SPX`, `X:FX@KRW`, `AMS:EWY` 등)이다. `trade_date`는 거래소 현지 거래일, `fetched_at`은 호스트 수집 시각이다. 미국 거래일 D의 일봉은 한국시간 D+1 아침에야 확정되므로, 평가 시점에 쓸 수 있었는지는 `fetched_at`이 아니라 이 규칙으로 판단한다. 외부 요인 가설(H-D 등) 검증용이며 점수에 쓰지 않는다.

### market_index_daily (V37, 기록 전용)

KOSPI(`0001`)·KOSDAQ(`1001`) 지수 일봉(KIS `FHKUP03500100`). 키는 (`index_code`, `trade_date`). `volume`·`trading_value`는 KIS 단위 그대로(`acml_vol`, `acml_tr_pbmn`), `fetched_at`은 호스트 수집 시각이다. 거래일 16:05에 최근 20일을 다시 받아 갱신하고 과거는 `POST /market-data/index-daily/backfill`로 채운다. 시장 국면 가설 검증과 화면의 전일 종가 표시에 쓰며 추천 점수·선정에는 쓰지 않는다.

### Trajectory · Microstructure (V28·V29, 연구용)

- `closing_minute_feature`, `closing_context_observation`, `closing_trajectory_snapshot`: 입력 JSON text는 불변이고 오전 outcome만 갱신한다. [키·인덱스·보관 정책](CLOSING_TRAJECTORY.md#6-db-변경).
- 투자자 수급은 `closing_context_observation`의 JSON을 재사용한다(kind `FOREIGN_NET_BUY`/`INSTITUTION_NET_BUY`/`PROGRAM_NET_BUY`, 추가 migration 없음). [수급 데이터 의미](INVESTOR_FLOW.md).
- `closing_microstructure_minute`: 호가와 대량체결 1분 JSON. `(kind, symbol, start_time)` 기본키로 확정된 관측을 덮어쓰지 않으며 `(start_time, symbol)` 인덱스가 있다. [집계·시각·보관 정책](MICROSTRUCTURE.md).

## 사용하지 않는 테이블

- `platform_schema_version`(V1): Flyway 연결 확인용으로 만든 테이블이다. 코드가 읽거나 쓰지 않는다.
- `intraday_input`, `intraday_recommendation`(V27): 2026-10-13 제거한 장중 추천 모듈의 테이블이다([실패 분석](../audit/2026-10-13-intraday-failure-analysis/README.md)). V27 migration과 Flyway 이력은 그대로다. `intraday_input`은 2026-10-13 백업 후 비웠고([보관 기록](../audit/2026-10-13-intraday-archive/README.md)), `intraday_recommendation`은 데이터가 남아 있다. 어떤 Closing/Scanner 성과 FK나 집계에도 연결되지 않는다.
- 이 테이블들의 삭제(drop)는 사용자 확인 후 새 migration으로 진행한다.

## 마이그레이션 원칙

- 적용된 migration을 수정하거나 이름을 바꾸지 않는다.
- Schema 변경은 다음 순번 migration(현재 다음은 `V37`)으로 추가한다.
- FK가 있는 부모 행을 재생성할 때 자식 성과를 임의 삭제하지 않는다.
- 과거 결과 정정은 재현 가능한 원자료가 있는 범위만 수행한다.

## 로컬과 Supabase

기본 JDBC는 `localhost:5432/stock_platform`, 사용자는 `stock`이다. Supabase는 Session Pooler 정보와 `sslmode=require`를 `.env`에만 설정한다. endpoint와 비밀번호는 문서나 Git에 넣지 않는다. 운영 DB가 로컬인지 Supabase인지는 TODO: 확인 필요.

백업 파일은 Git에서 제외한다. 기존 schema에 data-only restore를 반복하면 PK 중복이 생길 수 있다. 빈 대상 DB 또는 명시적으로 정리한 schema에 FK 순서를 지켜 복원하며 system trigger 비활성화를 전제로 하지 않는다.
