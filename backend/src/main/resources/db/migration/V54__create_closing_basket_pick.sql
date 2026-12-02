-- 마감 후보 바구니 기록(docs/CLOSING_BASKETS.md)이에요. 15:15 공식 평가의 최종·관찰 후보에서 미리 정한 방식(A·B·C·R·ALL)으로 고른 종목과
-- 다음 거래일 성과(그날 종가 매수 → 다음 거래일 종가·시가 매도, 비용 뺀 %)를 남겨요. 추천·점수 로직은 이 표를 읽지 않아요.
CREATE TABLE closing_basket_pick (
    recommendation_date date NOT NULL,
    basket varchar(10) NOT NULL,
    stock_id bigint NOT NULL,
    stock_code varchar(12) NOT NULL,
    rank integer NOT NULL,
    metric numeric(20, 6),
    counted boolean NOT NULL,
    picked_at timestamp with time zone NOT NULL,
    next_date date,
    status varchar(12) NOT NULL,
    entry_close numeric(20, 4),
    next_open numeric(20, 4),
    next_close numeric(20, 4),
    net_close_pct numeric(12, 6),
    net_open_pct numeric(12, 6),
    cost_assumption varchar(400),
    evaluated_at timestamp with time zone,
    PRIMARY KEY (recommendation_date, basket, stock_id)
);

CREATE INDEX idx_closing_basket_pick_status ON closing_basket_pick(status, recommendation_date);
