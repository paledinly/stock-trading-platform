-- 마감 후보 바구니 채점이 다음 거래일 일봉 수집(18:30) 도중에 돌면, 아직 들어오지 않은 종목을 NO_DATA로 확정했어요(2026-12-01 기록 19건).
-- 채점은 이제 다음 거래일 당일에는 없는 종목을 기다려요. 다음 거래일 당일에 NO_DATA로 정한 기록을 다시 채점 대기로 돌려요.
UPDATE closing_basket_pick
SET status = 'PENDING', next_date = NULL, entry_close = NULL, next_open = NULL, next_close = NULL,
    net_close_pct = NULL, net_open_pct = NULL, cost_assumption = NULL, evaluated_at = NULL
WHERE status = 'NO_DATA' AND next_date IS NOT NULL AND evaluated_at IS NOT NULL
  AND CAST(evaluated_at AT TIME ZONE 'Asia/Seoul' AS date) <= next_date;
