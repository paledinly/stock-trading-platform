# Operations Guide

## 15:15 자동 마감 평가 (v9.1)

전략 버전은 `closing-recommend-v9_1-1515`다. `CLOSING_AUTOMATION_ENABLED=true`, `CLOSING_FEATURE_FREEZE_AT=15:15`, `CLOSING_CANDLE_FINALIZATION_GRACE=0s`, `CLOSING_ENTRY_DEADLINE=15:20`을 사용한다. .env의 명시값이 기본값보다 우선하며 백엔드 재시작 후 반영된다. 기본 30초 poll에서 15:15 이상·15:20 미만에 실행한다. 15:20 이후 재시작하면 당일 자동평가를 소급 실행하지 않는다.

수동/자동 FORWARD 요청은 거래일·전략 버전의 동일 키와 DB 잠금을 공유한다. 설정이 다른 중복 요청은 충돌 응답을 반환하며 저장된 결과는 덮어쓰지 않는다. 롤백된 평가는 마감 전 다음 poll에서 재시도한다. 정상 실행은 재시작해도 반복하지 않는다.

가상 진입은 5초 poll에서 평가 완료 후의 체결을 확인한다. 종목별 원천→진입 지연 10초 초과, 거래정지, 누락 표식, 미래 시각은 진입하지 않는다. 평가가 늦으면 EVALUATION_DEADLINE_MISSED, 유효 체결 없이 마감하면 NO_FRESH_TICK_BEFORE_DEADLINE을 closing_paper_entry에 기록한다. 중단 중 가격을 분봉으로 소급 채우지 않는다. 중단으로 남은 PENDING은 다음 활성 구간에서 만료되며 진입으로 간주하지 않는다. 실주문은 없다.

평가 poll, 가상 진입 poll, 후보 맥락·상한가 관찰, 일별 완결성 기록은 마감 추천 전용 스케줄러 스레드(`closing-scheduled-`)에서 차례로 돈다. 일봉 보완, 시장 스캔, 공백 보완, 공시·지수 수집은 기본 스케줄러(`market-scheduled-`)를 쓰므로 그쪽이 길어져도 평가·진입 시각에 영향을 주지 않는다.

## 실시간 수집 운영시간

KIS WebSocket은 `ClosingTradingCalendar`의 거래일에만 기본 08:59부터 연결하고 15:32부터 종료한다. 기존 30초 health check에서 시간 경계를 확인하므로 연결/종료는 최대 한 주기 늦을 수 있다. 장외에는 승인키 발급·장애 재접속을 중지하고, 다음 거래일에 보존된 구독 목록으로 다시 연결한다. Broad 스캔의 15:20 종료시각과 분리하여 15:30 종가 단일가 체결을 받을 수 있게 한다. 전일 공식 run의 추천·관측 종목 OVERNIGHT 구독은 15:31:00까지 유지하고 그 뒤 첫 5분 구독 동기화(15:35)에서 해제한다.

수집할 체결의 원천시각은 당일 09:00~15:31:00이다. 15:30:00 이후는 랜덤엔드 종가 단일가 체결(15:30:00~15:30:30)만 해당하며 15:25 봉에 반영한다([종가 단일가와 마지막 5분봉](MARKET_DATA.md#종가-단일가와-마지막-5분봉)). 연결 준비/종료 유예 중 들어온 장외 체결을 정규장 데이터로 저장하지 않는다. 기본 여유시간은 `MARKET_REALTIME_CONNECT_BEFORE_OPEN=1m`, `MARKET_REALTIME_DISCONNECT_AFTER_CLOSE=2m`으로 조절한다. 종료 유예를 1분 이하로 줄이면 늦게 도착한 종가 체결을 놓칠 수 있다. 달력은 `CLOSING_CALENDAR_KIS_REFRESH_ENABLED=true`이면 KIS 국내휴장일조회(`chk-holiday`, `opnd_yn`)를 KST 기준 하루 한 번(기동 시 또는 `CLOSING_CALENDAR_KIS_REFRESH_CRON`, 기본 07:40) 받아 `trading_calendar_day`에 저장하고, 받은 날짜는 그 값을 우선한다. 받지 못한 날짜와 조회 실패 시에는 정적 확인 휴장일과 `MARKET_WIDE_HOLIDAYS`를 사용한다. 정적 목록과 다른 날짜는 로그에 남긴다. 상태는 `GET /api/v1/closing-recommendations/trading-calendar`로 확인한다. KIS 응답은 증권사 제공 값이며 거래소 공지와의 차이, 특별 개장시간(지연 개장 등)은 반영하지 않는다. 이미 저장된 추천·관측의 기대 거래일은 소급 수정하지 않는다.

### 특별 개장시간 (수능일 등)

거래소가 정규장 시간을 바꾼 날은 `MARKET_SPECIAL_SESSIONS`(형식 `날짜@개장-마감`, 쉼표로 여러 날)에 적는다. 기본값은 `2025-11-13@10:00-16:30,2026-01-02@10:00-15:30,2026-11-19@10:00-16:30`이다(앞의 둘은 과거 분봉을 재현할 때 그날 장 시간을 맞추려고 넣은 과거 특별 개장일). 수능일은 해마다 개장·마감을 1시간씩 늦췄지만 2026년 공지는 아직 확인하지 않았다. KRX 공지를 확인하고, 다르면 값을 고치고 백엔드를 재시작한다. 마감 이동은 0분 또는 60분만 지원하며, 다른 값은 시작할 때 거부한다. 개장만 늦추는 날(예: 새해 첫 거래일 `2027-01-04@10:00-15:30`)도 적을 수 있다.

그날은 장에 묶인 시각이 모두 마감 이동만큼 옮겨진다.

- 실시간 연결·체결 수락: 개장 1분 전 ~ 마감 + 종가 단일가 창. 수능일은 09:59 ~ 16:31:00이다.
- 5분봉: 개장부터 칸을 나누고, 마감 시각 종가 체결은 마지막 칸(수능일 16:25 봉)에 넣는다.
- 평가·진입: 15:15 평가와 15:20 진입 마감, 14:30 평가 시작, 14:50 정밀 고정, 14:25·14:35·14:52 일봉 보완, 15:16·15:18 상한가 감시, 15:16:45·15:19 후보 맥락, 15:31 성과 확정, 16:05 지수 일봉은 수능일에 각각 1시간 뒤에 실행된다.
- 관측과 완결성: 다음날 관측 창(개장~마감), 장 마감+10분 관측, +15분 1차 완결성, 18:00 재보완, 18:15 최종 기록도 그날 마감 기준으로 옮겨진다.
- 시장 스캔(09:00~15:20)과 연구 수집기(Trajectory·수급·호가)의 시간 창도 같은 방식으로 옮겨진다.

고정 시각 작업(cron)은 평소 시각과 1시간 뒤에 두 번 깨어나고, 그날 장 시간에 맞는 쪽만 실행한다. 바뀌지 않는 작업은 08:10 후보 일봉 준비, 07:40 달력 갱신, 18:10 DART, 18:30 수정주가 일봉이다. 그날 장 시간은 `GET /api/v1/closing-recommendations/session-hours?date=`로 확인한다. '오늘' 화면 시간표와 왼쪽 상태 칸도 이 값에 맞춰 시각을 옮겨 보여 준다.

브라우저 SSE는 페이지가 열린 동안 대기 연결을 유지하지만 새 이벤트가 있을 때만 전송한다. 장외에 주기적으로 시세를 만들어 보내지 않는다. REST 조회·일봉 준비·성과 계산은 이 WebSocket 시간 제한과 별개다.

장마감 추세 수집은 기본 비활성이다. `CLOSING_TRAJECTORY_ENABLED`, `CLOSING_TRAJECTORY_INDEX_ENABLED`, 기존 실시간/Broad/일봉 준비 및 [Trajectory 운영 절차](CLOSING_TRAJECTORY.md)를 확인한다. 새 점수는 공식 추천 가중치에 적용하지 않는다.

## 백엔드 상시 실행 (Windows)

거래일 누락은 표본 손실이므로 백엔드는 로그온 시 자동 시작하고 종료되면 재시작한다.

- `scripts/run-backend.ps1`: `bootJar`를 한 번 빌드해 `.run/backend.jar`로 복사하고 `backend/`를 작업 디렉터리로 `java -jar` 실행한다. `spring.config.import`가 작업 디렉터리 기준 `.env`, `../.env`를 읽으므로 bootRun과 같은 `.env`가 적용된다. 종료 시 30초 후 재시작하며 시간당 6회를 넘으면 대기한다. 이미 8080 포트를 쓰는 프로세스(수동 bootRun 등)가 있으면 시작하지 않고 기다린다. 로그는 `.run/logs/`(git 제외)의 `runner.log`, `backend-<시각>.out.log/.err.log`이며 14일 후 삭제한다. 환경변수·인증정보는 출력하지 않는다. 대체 실행: `-UseBootRun`.
- `scripts/backend.ps1`: 감시자 관리 명령. `start`(감시자를 별도 최소화 창에서 실행, jar 재빌드, health UP까지 대기) · `stop`(감시자 → 백엔드 순서로 종료) · `restart`(코드 변경 반영) · `status`(PID·시작 시각·health·실시간 연결) · `logs`(현재 백엔드 로그, `-Lines`). 평일 08:55~15:45 KST에 `stop`/`restart`를 하면 확인을 받는다(`-Force`로 생략). 감시자를 터미널에서 직접 실행했다면 그 창에서 Ctrl+C로 멈출 수 있고, 이때 감시자가 띄운 백엔드도 함께 끝난다(`-KeepBackendOnExit`로 유지).
- `scripts/register-backend-task.ps1`: 현재 사용자 로그온 시 실행되는 작업 `StockPlatformBackend`를 등록한다(실패 시 1분 간격 재시작, 실행 시간 제한 없음, 배터리에서도 시작·유지, 중복 실행 무시). 다시 실행하면 정의를 갱신한다. 로그온한 동안에만 실행되므로 재부팅 후 로그온이 필요하다.

```powershell
# 관리 명령(저장소 폴더에서)
.\scriptsackend.ps1 status
.\scriptsackend.ps1 restart   # 장 마감 뒤 코드 반영
.\scriptsackend.ps1 logs -Lines 100
# 등록(수동 bootRun은 먼저 종료) / 즉시 시작
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\register-backend-task.ps1 -StartNow
# 상태 확인
Get-ScheduledTask -TaskName StockPlatformBackend | Get-ScheduledTaskInfo
Get-Content .run\logs\runner.log -Tail 20
Invoke-RestMethod http://localhost:8080/actuator/health
# 코드 반영: 작업과 백엔드를 멈춘 뒤 다시 시작(시작 시 jar 재빌드)
Stop-ScheduledTask -TaskName StockPlatformBackend; Stop-Process -Id (Get-Content .run\backend.pid) -Force
Start-ScheduledTask -TaskName StockPlatformBackend
# 해제(실행 중인 백엔드도 종료)
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\register-backend-task.ps1 -Unregister
```

작업만 중지하면 java 프로세스는 남는다. 다음 실행기는 `.run/backend.pid`의 백엔드를 이어받아 기다리고 두 번째 수집 프로세스를 띄우지 않는다.

Windows Home 호스트 설정:

- 절전 해제(AC): `powercfg /change standby-timeout-ac 0` (필요하면 `powercfg /change hibernate-timeout-ac 0`)
- Windows Update 사용 시간: 설정 > Windows 업데이트 > 고급 옵션 > 사용 시간을 수동 08:00~18:00으로 지정해 장중 재부팅을 막는다. Home은 업데이트 연기 정책이 제한적이므로 장 마감 후 수동으로 업데이트·재시작한다.
- 시간 동기화: `w32time`은 자동 시작·실행 상태여야 한다(`Get-Service w32time`). 설정은 [호스트 시계 동기화](#호스트-시계-동기화)를 따른다.

## 외부에서 혼자 보기 (Tailscale)

백엔드에는 로그인·인증이 없다. 공개 주소(ngrok, Vercel 등)로 열면 누구나 기록을 바꾸는 API를 부를 수 있으므로, 내 기기끼리만 연결되는 Tailscale로 연다.

1. 이 PC와 휴대폰에 Tailscale을 설치하고 같은 계정으로 로그인한다.
2. 이 PC에서 화면 개발 서버를 켠다(`web`에서 `npm run dev`, 5173).
3. 이 PC에서 `tailscale serve --bg 5173`을 실행한다. `tailscale serve status`에 나오는 `https://<PC 이름>.<tailnet>.ts.net` 주소를 휴대폰에서 연다. API(`/api`)와 실시간 스트림은 vite가 8080으로 넘겨준다.
4. 끄려면 `tailscale serve reset`이다. `tailscale funnel`(인터넷 공개)은 쓰지 않는다.

PC나 백엔드가 꺼지면 화면은 열리지 않거나 데이터를 불러오지 못한다.

## 시작 순서

1. `.env`의 DB, Redis, KIS 자격정보를 확인한다.
2. PostgreSQL과 Redis를 시작한다(`docker compose up -d` 또는 외부 DB).
3. Backend health가 UP인지 확인한다(`/actuator/health`).
4. Web을 시작한다.
5. 실시간 수집·시장 스캔·정밀 구독이 필요하면 `MARKET_REALTIME_ENABLED`, `MARKET_WIDE_SCHEDULE_ENABLED`, `MARKET_PRECISION_ENABLED`를 `true`로 두고 Backend를 재시작한다. 세 값 모두 코드 기본값은 `false`다.

## 일일 점검

- KIS WebSocket 연결·재연결 상태와 종목별 마지막 틱 시각
- 파싱 실패와 처리 실패 카운터의 원인 구분
- 5분봉의 연속성, 확정 여부, 장 경계
- Broad 후보의 QUOTE_FAILED 및 상세시세 예산 소진 여부
- 15시 평가의 기준시각, 입력 마감, 완료시각
- 추천 제외 사유와 데이터 품질
- 다음 거래일 관측 상태와 비용 설정
- 마감 파이프라인 일별 완결성(아래)

## 마감 파이프라인 일별 완결성

`closing.automation.enabled=true`이면 거래일 장 종료 15분 후(15:45, 장 종료 10분 후 후보 관측 계산 이후) 당일 행을 `closing_daily_health`(V32·V39)에 1차(`PRELIMINARY`)로 기록하고, 18:00 분봉 재보완·관측 재평가 뒤 18:15에 최종(`FINAL`)으로 다시 기록한다. 18:15 뒤에 처음 기록하게 되면(재시작 등) 최종만 남긴다. 당일 행만 갱신하고 지난 날짜는 다시 쓰지 않는다. 판정:

- MISSING: 당일 공식 FORWARD 실행(현재 전략 버전 `closing-recommend-v9_1-1515`)이 없거나 미완료. 기록 자체가 없는 거래일(백엔드 중단)도 조회 시 MISSING(`NO_HEALTH_RECORD`)으로 채운다.
- DEGRADED: 실행은 완료됐으나 진입 마감 후 완료, 추천 종목 가상 진입 누락, 15:14~15:20 실시간 미관측·연결 끊김·처리 누락(`processingDropped` 증가), 당일 관측 대상 **정밀(PRECISION) 후보**의 미완료·결측(2026-10-22부터. Broad 후보는 실시간 구독·분봉 보완이 없어 원래 결측이 많으므로 판정에 쓰지 않고 참고로만 기록한다. 이전 기록은 Broad까지 포함해 거의 매일 DEGRADED였다), 평가 구간(14:30~15:15) Scanner 탐지 0건(`SCANNER_DETECTIONS_MISSING`) 중 하나 이상.
- COMPLETE: 위 사유가 없음. 추천 0건인 NO TRADE도 실행이 완료됐으면 COMPLETE다.

판정과 별도로 참고 지표(`indicators`, V41)를 함께 남긴다. 판정은 바꾸지 않는다. 판정은 정상인데 후보군이나 데이터 준비가 잘못된 경우(2026-10-16~22 정밀 교체 멈춤, 전날 일봉 누락)를 빨리 알아채기 위한 것이다.

- `precisionReplacements`: 그날 정밀 구독 교체로 빠진 종목 수. 공식 run이 있는데 0이면 `REPLACEMENTS_NONE`
- `dailyDataFlagged`: 그날 공식 평가에서 일봉 결함(`DAILY_DATA_STALE`·`DAILY_DATA_MISSING`)이 붙은 정밀 후보 수. 1 이상이면 `DAILY_DATA_FLAGGED`
- `coverageGaps`, `coverageStillMissing`: 그날 장중 재시작·재연결 빈 구간 수와 채우지 못한 5분봉 수. 남은 봉이 있으면 `COVERAGE_GAP_UNFILLED`
- 주의할 점은 `notes`에 모인다. '오늘' 화면과 마감 추천 화면의 완결성 표 '참고 지표' 열에 ⚠로 보인다.

실시간 상태는 프로세스 메모리 표본(15:14~15:15 직전, 15:20 이후 첫 poll)이므로 그 사이 재시작하면 미관측이다. 15:45 이후 재시작해 다시 기록할 때는 먼저 기록된 실시간 표본을 유지한다. 조회: `GET /api/v1/closing-recommendations/daily-health?from=&to=`, 마감 추천 화면의 ‘일별 수집 완결성’ 표(최근 10거래일). 이 판정은 수집 완결성이며 전략 성과나 표본 품질 승인이 아니다.

## 수정주가 일봉 수집 (연구용)

`MARKET_ADJUSTED_DAILY_ENABLED=true`이면 평일 18:30(`MARKET_ADJUSTED_DAILY_CRON`)에 ETF·ETN 제외 전 종목(약 2,900개)의 수정주가 일봉을 갱신한다. 보관 기간은 기본 3,250일(2018-01 무렵부터)이다. 2026-10-28 3년에서 늘렸다. 늘린 뒤 첫 수집은 종목당 최대 24회 호출(약 5~6만 회, 일봉 rate limiter 초당 5건 기준 약 3~3.5시간)이고 약 300만 행(DB 약 450 MB)이 더 늘어난다. 이후 매일은 종목당 1회(약 10~17분)이고, 기업행사로 과거가 재계산된 종목만 전체 기간을 다시 받는다. 전날 행이 공식 종가로 바뀌는 것은 재계산으로 보지 않는다(2026-12-07 전에는 이를 재계산으로 오인해 매일 약 2,250종목을 전체 다시 받느라 2시간 넘게 걸렸다). 장 마감 15분 후부터 다음 거래일 08:30 전까지만 실행되고, 그 시간에 걸리면 `SESSION_GUARD`로 멈춘 뒤 다음 실행에서 이어 간다. 수동 시작: `POST /api/v1/market-data/adjusted-daily/sweep`, 진행 확인: `GET /api/v1/market-data/adjusted-daily/status`.

## 상한가 직전 매수 연구 수집

`CLOSING_LIMIT_UP_WATCH_ENABLED=true`이면 거래일 15:16:15와 15:18:30에 `limit_up_watch`를 기록한다. 순위 2회와 호가 최대 40회 호출이며, 15:20이 되면 남은 종목은 건너뛴다. 분석 시점과 판정 기준은 [사전 등록](../audit/2026-10-14-limit-up-entry/README.md)을 따른다. 그 전에는 건수·결측만 보고 수익률을 계산하지 않는다.

## 외부 요인 기록 (기록 전용)

`CLOSING_CANDIDATE_CONTEXT_ENABLED=true`이면 거래일 15:16:45와 15:19:00에 공식 run 후보의 시장경고·VI·단기과열 상태를 `closing_candidate_context`에 기록한다(현재가 조회 후보 수만큼, 약 40~65회). `DART_API_KEY`(opendart.fss.or.kr에서 발급)를 넣으면 DART 공시 목록을 `dart_filing`에 모은다. 키는 요청 URL에 들어가므로 로그에 예외 메시지를 남기지 않는다. 정밀 깔때기 검증용으로 거래일 15:20:30에 그날 Broad 후보와 정밀 구독 종목 전부(하루 약 150종목, 현재가 호출 약 150회)의 현재가를 `funnel_shadow_quote`에 남긴다(`CLOSING_FUNNEL_SHADOW_ENABLED`, 기본 켜짐). KIS 과거 분봉 지원 기간은 `GET /api/v1/market-data/minute-history/probe?code=&date=&time=151500`(호출 1회)으로 확인한다. KIS 과거 분봉은 약 1년 전(2025-10-29 확인)까지 받을 수 있다. 연구용 장중 5분봉은 `MARKET_INTRADAY_RESEARCH_ENABLED`(기본 켜짐)이면 매일 19:00(`MARKET_INTRADAY_RESEARCH_CRON`)에 시작해 최근 364일 중 아직 받지 않은 (날짜, 종목)을 오래된 날짜부터 받는다(종목·하루당 4회, 하루치 약 1,340종목·약 5,400회). 거래일에는 07:30에 멈추고(`SESSION_GUARD`) 다음 실행에서 이어 받으며, 휴장일은 하루 종일 받는다. 호출이 실패하면 30초씩 늘려 최대 5분까지 기다린 뒤 같은 종목을 다시 받고, 연속 20회 실패(약 1시간 반)하면 멈춘다. 이 PC는 매일 밤 23:46 무렵 약 1분 동안 KIS와 DB 연결이 함께 끊긴다(10-22~10-29 매일 확인). 1년치 첫 수집은 약 130만 회, 밤 5~6일이다. 수동 시작은 `POST /api/v1/market-data/intraday-research/backfill`, 진행은 `GET .../status`다. 과거 공시는 `POST /api/v1/market-data/dart-filings/backfill?from=2023-10-01`(선택 `to`, 기본 오늘)로 수동으로 받는다. 최신 날짜부터 거꾸로, 상장 시장(유가 Y·코스닥 K)별로 조회하고 호출 사이 100ms를 쉰다. 3년이면 약 5천 회 안팎(OpenDART 일 2만 회 한도 안)이다. 진행은 `GET .../backfill/status`(`lastDate`, `calls`, `saved`, `stoppedReason`)로 본다. DART가 오류 상태(예: 020 한도 초과)를 주면 멈추므로, `lastDate` 전날을 `to`로 다시 시작하면 이어진다(이미 있는 공시는 건너뛴다). 공시 목록에는 접수 날짜만 있고 시각은 없다.

## KIS 한도

WebSocket 구독 기본 한도는 41개다. 관심종목 실시간 고정(최대 10개), 수동 구독, 다음날 관측(`OVERNIGHT`)을 먼저 배정하고 남은 자리를 모두 정밀 구독으로 채운다(`MARKET_PRECISION_MAX=41`, `MARKET_SUBSCRIPTION_RESERVE=0`, 2026-10-14부터). 예비 슬롯이 없으므로 한도가 찬 상태에서 새 보호 구독은 실패할 수 있다. 정밀 교체는 한도에 여유가 있으면 새 종목 확인 응답 뒤 옛 종목을 빼고, 한도가 꽉 찼으면 정밀 출처만 가진 가장 약한 종목을 먼저 빼고 새 종목을 넣는다(2026-10-22 수정. 그 전에는 꽉 찬 상태에서 교체가 조용히 실패해 10-16 무렵부터 교체가 멈춰 있었다). 교체·등록 실패는 `Precision subscription ... rejected` 경고 로그로 남는다. 정밀 구독은 다음 시장 전체 스캔에서 보호 구독 수만큼 줄어든다(15분 유지 조건 적용). 관심종목 등록 수가 곧 실시간 구독 수는 아니다. 화면에서 종목 시세를 열어도 실시간 구독을 추가하지 않는다(REST 시세, 이미 구독 중이면 최신 체결 반영). 대시보드의 '실시간 구독' 표에서 종목별 출처·상태·정밀 점수를 확인한다. REST 호출은 endpoint별 rate limiter가 적용된다.

## 마감 추천 점검

평가 기준·입력 마감은 15:15(유예 0초), 가상 진입 마감은 15:20이다. 후보가 없으면 점수 기준을 낮추기 전에 데이터 품질, 일봉 준비, 종목별 최신성, 거래가능 상태와 제외 사유를 확인한다. 비용이 모두 0이면 Net 결과는 현실 검증값이 아니다.

전일 후보 관측은 장 종료 10분 후(15:40) 분봉 보완 직후 계산하고, KIS가 15:30 종가 단일가 분봉 체결량을 늦게 채우는 종목이 있어 18:00에 보완과 관측 재평가를 한 번 더 한다(ADR-010 보완 기록). 로그 `Observation backfill: Result[...]`로 확인한다.

시장 전체 스캔은 평일 09:00~15:20(`MARKET_WIDE_OPEN`·`MARKET_WIDE_CLOSE`)에 돌고, 휴장일은 `ClosingTradingCalendar`(KIS 공식 거래일 정보 우선, 확인된 임시 휴장일, `MARKET_WIDE_HOLIDAYS`)로 판단한다(2026-10-23부터. 그 전에는 `MARKET_WIDE_HOLIDAYS` 목록만 봤다). Precision 후보 교체는 기본 14:50(`MARKET_PRECISION_FREEZE_AT`)에 동결된다. 일봉 준비는 08:10 전체 준비(`CLOSING_DAILY_BACKFILL_CRON`)와 14:25/14:35 보완(`CLOSING_DAILY_PRECISION_CRON`, 지금 실시간 구독 중인 모든 종목 기준)과 정밀 고정 직후 14:52 보완(고정 시각, 아직 일봉이 없는 종목만)으로 나뉜다. 정밀 배정은 날짜가 바뀌어도 비우지 않으므로, 재시작 없이 넘어가면 전날 정밀 종목이 다음 날에도 이어진다. 이때 그날 첫 배정 조정에서 전날 세션을 `DAY_ROLLOVER`로 닫고 오늘 날짜 세션을 새로 남긴다. 백엔드가 시작하면 이전 프로세스가 열어 둔 정밀 세션을 `PROCESS_RESTART`로 닫는다. 완료된 Forward 평가의 전체 후보 관측은 최종 추천과 미선정 후보를 같은 가상 실행 규칙으로 관측하지만 추천 결과 자체를 바꾸지 않는다.

## 장애 확인

실시간 처리 큐 분리 코드는 backend 재시작 후 적용된다. 재시작 전 메모리 큐를 영구 복구하지 않으므로 관측 공백을 숨기지 않는다. `/api/v1/market/realtime/status`의 `realtime.processingQueued`, `processingDropped`, `timings`를 확인한다. `sourceToCallback`은 수신 이전 지연, `processingQueueWait`는 서버 작업 대기, `tickTransaction`과 세부 구간은 처리 비용이다. 큐가 지속 증가하면 분리만으로 처리량 문제가 해결되지 않은 것이다. `sseSlowClientDisconnects`가 늘면 화면 탭/프록시가 이벤트를 따라가지 못하는 것이며 틱 처리에는 영향이 없어야 한다. 누락 카운터가 증가하면 해당 구간은 정상 연속 관측으로 취급하지 않는다. 상세 단위는 [API Guide](API.md)를 따른다.

1. /actuator/health
2. DB/Redis 연결
3. KIS 인증과 rate limit (KIS는 초당 호출 한도 초과를 HTTP 429 외에 HTTP 500 + `msg_cd=EGW00201`로도 돌려준다. 공통 요청 장치는 둘 다 같은 방식으로 기다렸다 재시도하고, 재시도 후에도 실패하면 `KIS request failed status=500 msg_cd=EGW00201` 경고를 남긴다)
4. WebSocket과 종목별 최신성
5. 수집 원문 규격과 파싱 실패 표본
6. 봉 저장과 확정 상태
7. 평가 API 제외 사유

민감한 원문, 앱 키, 토큰, 계좌번호는 로그와 이슈에 남기지 않는다.

## 호스트 시계 동기화

KIS 원천 체결시각은 초 단위로 절사되므로 정상이라면 수신시각보다 늦을 수 없다. 수집 호스트 시계가 늦으면 `occurredAt > receivedAt` 틱이 생기고, 마감 가상 진입·분 집계는 시각 정책에 따라 이 틱을 버린다. 2026-10 운영 PC에서는 Windows Time 서비스가 꺼져 있어 하루 중 최대 약 1초까지 어긋났다([진단](../audit/2026-10-12-clock-skew/README.md)).

- 확인: `/api/v1/market/realtime/status`의 `timings.sourceToCallback.negativeCount`가 0보다 크거나 `minMs`가 음수이면 호스트 시계가 원천보다 늦다.
- Windows 조치(관리자 PowerShell):

```powershell
Set-Service w32time -StartupType Automatic
Start-Service w32time
w32tm /config /manualpeerlist:"time.windows.com,0x9" /syncfromflags:manual /update
w32tm /resync
w32tm /stripchart /computer:time.windows.com /samples:3 /dataonly
```

기본 동기화 주기가 길면 하루 중에도 수백 ms 단위로 흐를 수 있다. 장 시작 전 `w32tm /resync`와 stripchart 오프셋 확인을 운영 점검에 포함한다.

## 과거 기록: 장중 추천 설정

장중 추천 모듈은 2026-10-13 제거했다([실패 분석](../audit/2026-10-13-intraday-failure-analysis/README.md)). `INTRADAY_*` 환경변수와 `intraday.*` 설정은 더 이상 읽지 않으므로 기존 `.env`에 남아 있어도 무시된다. 남은 `intraday_input`·`intraday_recommendation` 테이블의 처리는 [DATABASE](DATABASE.md#사용하지-않는-테이블)를 따른다.
