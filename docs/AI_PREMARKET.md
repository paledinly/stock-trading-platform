# AI 장전 계획 (1단계: 기록과 채점)

ChatGPT가 장 시작 전에 고른 종목을 기록하고, 장 마감 뒤 실제 시장과 비교한다. 2단계(실시간 감시·가상 매수)는 [AI_PREMARKET_PHASE2](AI_PREMARKET_PHASE2.md)(2026-11-11부터 기록). 결정과 통과 기준은 [ADR-012](decisions/ADR-012-AI-PREMARKET-FORWARD-RECORD.md)에 있다. 매매 신호가 아니고, 운영 마감 추천에 영향을 주지 않는다.

## 매일 하는 일

1. Web `AI 장전` 화면에서 "ChatGPT 프롬프트 보기" → "프롬프트 복사". 분석 대상 거래일과 JSON 예시가 채워져 있다. v6.0(v5.0도 같다) 프롬프트는 NXT 프리마켓(08:00~08:50)을 보므로 **08:35~08:45 실행**을 권한다.
2. ChatGPT에 붙여넣고, 나온 JSON을 화면 입력 칸에 넣는다.
3. "검사만 하기"로 오류를 확인하고 "검사 후 저장". **장 시작(09:00, 특별 개장일은 그 시각) 전에 저장해야 집계된다.** v6.0 프롬프트는 거래일 **10:00 전**(장 시작 뒤 포함)이면 당일, 그 뒤나 휴장일이면 다음 거래일을 대상으로 한다(화면의 대상 거래일도 같은 기준). 09:00~10:00에 넣은 당일 판은 저장되고 실시간 감시도 하지만(`ai-watch-p2-late`) 채점 집계·판정에서는 빠진다.
4. 다시 넣으면 새 판으로 저장된다. 장 시작 전 마지막 판만 집계한다. 장 시작 뒤 판은 저장만 한다. 실시간 감시(2단계)는 08:50에 그날 계획을 불러오고, 장 시작 전에 새 판이 오면 30초 안에 바꾼다. 그래서 08:50~09:00에 저장한 판도 감시에 쓰인다.
5. 매일 21:30에 자동 채점한다(`AI_PLAN_EVALUATION_ENABLED`, `AI_PLAN_EVALUATION_CRON`). 화면의 "채점 지금 실행"으로 바로 돌릴 수 있다. 그날 수정주가 일봉(18:30 갱신)이 들어오기 전에는 채점을 미룬다.

## JSON 규격 `ai-premarket-v5` (2026-11-20 배포 뒤부터)

프롬프트는 2026-12-11부터 사용자가 정한 원문 v6.0 [`ai-premarket-v6.prompt.md`](../backend/src/main/resources/ai-premarket/ai-premarket-v6.prompt.md)(`promptVersion` `premarket-v6.0`)이다. v6.0 원문(1~6절)은 조사·선정 지시를 짧게 다시 쓰고, 규칙 A와 JSON은 "기존 v5.0 그대로"라고만 적는다. 새 ChatGPT 대화는 v5.0을 모르므로, v5.0의 규칙 A·손절/익절·데이터/NXT 필드·JSON 구조·호환성 검증(9~12, 14~17절)을 원문 뒤 **부록**으로 그대로 붙였다(프롬프트 버전만 `premarket-v6.0`). 출력 예시 [`ai-premarket-v6.example.json`](../backend/src/main/resources/ai-premarket/ai-premarket-v6.example.json)(v5 예시와 `promptVersion`만 다름)은 부록 16절 자리(`{{example}}`)에 들어간다. JSON 규격(`schemaVersion` `ai-premarket-v5`)·검사·저장·채점은 바뀌지 않았다. v5.0 원문 [`ai-premarket-v5.prompt.md`](../backend/src/main/resources/ai-premarket/ai-premarket-v5.prompt.md)는 남겨 두며, v4·v4.2·v5.0 답도 계속 받는다.

v5가 v4와 다른 점은 **당일 NXT 프리마켓 관찰**뿐이다. 진입 조건(규칙 A), 종목·판단 칸, 채점은 v4와 같다.

| 칸 | 검사 | 저장 |
| --- | --- | --- |
| `market.nxtPremarket` | 없으면 경고(UNAVAILABLE로 저장). `status`는 VERIFIED / PARTIAL / UNAVAILABLE(시장 전체에 NOT_ELIGIBLE은 경고) | `ai_premarket_plan.nxt_status`, `nxt_as_of`, `nxt_verified` |
| `picks[].nxtPremarket` | 없으면 경고. `status`에 NOT_ELIGIBLE 추가. `recentTurnoverTrend`·`priceRetention`이 정해진 값이 아니면 경고하고 null. NOT_ELIGIBLE인데 `eligible`이 false가 아니거나 시세 수치가 있으면 경고 | `ai_premarket_pick.nxt_*`(상태, 거래 가능, 현재가, 등락률, 누적 거래대금, 대금 추세, 가격 유지력, 기준 시각, 검증) |
| `marketDataAsOf` | 지금보다 5분 넘게 미래면 **거부**(아직 없던 정보). 대상 거래일이 아닌 날짜면 경고 | |
| `verified` | AI가 true라고 적어도 `status` VERIFIED·기준 시각·출처가 모두 있어야 true로 저장. 아니면 경고하고 false | |
| `priceRetention` | 현재가·고가·저가가 있으면 (현재가 − 저가) / (고가 − 저가)로 다시 계산해(0.8 이상 NEAR_HIGH, 0.2 이하 NEAR_LOW) 다르면 경고 | AI가 적은 값 그대로 |

- NXT 값은 **AI가 웹에서 보고 적은 값**이다. 프로그램이 NXT 시세를 받지 않으며, 실시간 감시·규칙 A·채점에 쓰지 않는다. 나중에 "NXT 확인 종목 vs NXT 자료 없는 종목", "고가권 유지 종목" 같이 나눠 보는 데만 쓴다.
- 판정(ADR-012 1단계 20채점일, 2단계)은 바꾸지 않았다. v4.2·v5.0·v6.0 판은 같은 기준으로 함께 센다. 프롬프트별로 나눠 보려면 `prompt_version`을 쓴다.
- 분석 시각이 08:35~08:45로 늦어지면서 장 시작 전 저장 여유가 15~25분으로 줄었다. 09:00을 넘기면 집계에서 빠진다.

## JSON 규격 `ai-premarket-v4` (11-12 ~ 11-20)

프롬프트는 사용자가 정한 원문 [`ai-premarket-v4.prompt.md`](../backend/src/main/resources/ai-premarket/ai-premarket-v4.prompt.md)이다. 11-12 계획은 v4, 11-13 계획은 v4.1, 11-16 계획부터는 v4.2(`promptVersion` `premarket-v4.2`, 규격은 그대로 `ai-premarket-v4`)이다. v4.1부터 날짜를 적지 않고 AI가 대상 거래일을 정하므로 화면의 프롬프트 복사는 원문을 그대로 준다. 출력 구조 예시는 [`ai-premarket-v4.example.json`](../backend/src/main/resources/ai-premarket/ai-premarket-v4.example.json)이고 프롬프트 14절 자리(`{{example}}`)에 그대로 들어간다. v4.2는 규칙 A가 계산할 수 있는 조건(8~9절)만 쓰게 하고, 종목당 `CONFIRMED_ENTRY` 하나, `model` 필수를 요구한다. 이전 규격 `ai-premarket-v3`(배포 전 하루 쓴 초안, 화면에서 준 적 없음), `ai-premarket-v2`(11-10~11-11, [프롬프트](../backend/src/main/resources/ai-premarket/ai-premarket-v2.prompt.md))와 `ai-premarket-v1`(11-10)도 계속 받는다. 규격을 바꾸면 `schemaVersion`을 올린다.

v4가 v2와 다른 점: 종목마다 전략 배열(`strategies[]`: `EARLY_MOMENTUM`, `CONFIRMED_ENTRY`+`subtype`)이 있고, 각 전략의 진입 조건은 `entryRules.conditions[]`에 적는다. 수치 기준(`value`)은 비워 두고(`PROGRAM_CONFIG`) 프로그램이 정한다. 진입가·손절·익절도 프로그램이 정한다. 매수 금지·무효화는 `noBuyReasons`, `invalidationReasons`(v2는 `noBuyConditions`, `invalidationConditions`). v3는 진입 조건 없이 `strategy.strategyType`만 적는 규격이다.

| 칸 | 필수 | 검사 |
| --- | --- | --- |
| `schemaVersion` | ✓ | `ai-premarket-v4` (또는 `ai-premarket-v3`, `ai-premarket-v2`, `ai-premarket-v1`) |
| `targetDate` | ✓ | YYYY-MM-DD, 거래일, 오늘 이후. 지난 날짜는 거부 |
| `analysisMode` | ✓ | PREMARKET / INTRADAY. INTRADAY는 저장만 하고 집계에서 뺀다 |
| `analyzedAt` | | 시간대 포함 시각 또는 null. null이면 경고하고 저장 시각으로만 장 시작 전 여부를 판단한다. 지금보다 5분 넘게 미래면 거부 |
| `analysisValidUntil` | | 없으면 targetDate 장 마감. analyzedAt보다 뒤 |
| `model.name`, `model.promptVersion` | ✓ | 비면 거부(v4는 경고하고 `UNKNOWN`, `premarket-v4`로 저장). `model.version`이 없으면 경고 |
| `market.outlook` | ✓ | BULLISH / NEUTRAL / BEARISH |
| `market.regime`, `market.riskLevel` | | 정해진 값이 아니면 경고. 저장해 두고 나중에 나눠 본다 |
| `market.news[].publishedAt`, `picks[].sources[].publishedAt` | | 지금보다 미래면 거부(미래 정보) |
| `tradeDecision` | ✓ | TRADE / WATCH_ONLY / NO_TRADE / DATA_INSUFFICIENT. TRADE면 picks 1개 이상 |
| `topPriorityStockCodes` | | 최대 3개, picks에 있는 코드만 |
| `picks[]` | | `stockCode`(종목 마스터에 있는 6자리), `priority`(정수), `reason` 필수. 출처·매수 금지/무효화 조건이 없거나, priority가 겹치거나, status가 WATCH가 아니면 경고 |
| `avoid[]` | | 매수 금지 종목. picks와 겹치면 거부 |

- ChatGPT가 JSON을 코드 블록(```json … ```)으로 감싸 보내도 벗겨서 읽는다.
- 같은 종목이 두 번 나오면 거부한다. 종목명이 마스터와 다르면 경고하고 코드 기준으로 저장한다.
- `marketData`, `keyLevels`, `strategies`, `exitStrategy`(v2는 `entryStrategy`, `exitPlan`) 같은 AI가 적은 가격·조건은 **원본 JSON에만** 남는다. 확정 매매 가격으로 쓰지 않는다. 2단계 규칙 A는 v2의 `entryStrategy.conditions`, v4의 `CONFIRMED_ENTRY` 조건 중 계산할 수 있는 것만 다시 판단한다. v3 계획에는 진입 조건이 없어 규칙 A가 `UNSUPPORTED`다.

## 채점

- 대상: 날짜별로 장 시작 전에 저장된 마지막 판(analysisMode PREMARKET).
- 종목마다 `daily_adjusted_candle`의 그날 시가·고가·저가·종가와 전 거래일 종가로 계산한다(퍼센트).
  - 갭(전일 종가→시가), 시가→종가, 고가·저가(시가 대비), 전일 종가→종가
  - 비용 뺀 시가→종가: 마감 추천과 같은 `CLOSING_*_FEE/TAX/SLIPPAGE_PERCENT`
  - 시장 평균: 직전 20거래일 평균 거래대금 10억 원 이상(ETF·ETN 제외) 종목의 같은 날 시가→종가 평균(동일 가중)
  - 초과 = 시가→종가 − 시장 평균
- 상태: `COMPLETE`, `NO_DATA`(그날 일봉 없음, 7일 동안 다시 채점), `SUSPECT`(갭 ±30% 초과, 기업행사 가능성. 집계에서 뺌)
- 채점일: TRADE 또는 WATCH_ONLY로 판단하고 COMPLETE 종목이 있는 날. NO_TRADE·DATA_INSUFFICIENT 날은 '매매 안 함' 날로 따로 센다.
- 1단계 판정: 처음 20개 채점일의 평균 초과 > 0이고 12일 이상 시장보다 나으면 `PASS`. 20일 전에는 `PENDING`.
- 함께 보는 값: 최우선 감시 종목(`topPriorityStockCodes`)의 초과, 매수 금지 종목의 초과, '매매 안 함' 날과 종목을 고른 날의 시장 평균 차이(매매하지 말아야 할 날을 맞히는지).

## 한계

- 시가→종가는 실제 진입 시점과 다르다(2단계에서 실시간 가상 매수로 확인).
- 일봉은 수정주가라 그날 분할·병합이 있으면 갭이 틀릴 수 있다(SUSPECT로 표시).
- 시장 평균은 연구 기준 Universe이고, AI가 고를 수 있는 종목 전체와 같지 않다.
