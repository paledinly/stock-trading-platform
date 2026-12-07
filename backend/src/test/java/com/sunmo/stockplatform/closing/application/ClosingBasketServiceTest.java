/*
 * 마감 후보 바구니가 평가 시각 이전 자료로만 고르고, 한 번 고른 날은 다시 고르지 않으며, 다음 거래일 일봉으로 채점되는지 확인해요.
 */
package com.sunmo.stockplatform.closing.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sunmo.stockplatform.closing.config.TradingCostProperties;
import com.sunmo.stockplatform.market.config.MarketWideScheduleProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ClosingBasketServiceTest {
    private static final String DAY = "2026-10-13";
    private static final String NEXT = "2026-10-14";
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() throws Exception {
        var db = new DriverManagerDataSource("jdbc:h2:mem:baskets" + System.nanoTime() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(db);
        jdbc.execute("create table stock(id bigint primary key, stock_code varchar(12), stock_name varchar(120))");
        jdbc.execute("create table closing_recommendation_run(id bigint primary key, recommendation_date date, execution_mode varchar(20), "
                + "evaluated_as_of timestamp with time zone, completed_at timestamp with time zone, response_snapshot text)");
        jdbc.execute("create table market_broad_snapshot(session_date date, captured_at timestamp with time zone, stock_id bigint, "
                + "current_price numeric, day_high numeric, day_low numeric, accumulated_trading_value numeric, change_rate numeric)");
        jdbc.execute("create table daily_adjusted_candle(stock_id bigint, trade_date date, open_price numeric(20,4), "
                + "close_price numeric(20,4), trading_value numeric)");
        try (var connection = db.getConnection()) {
            ScriptUtils.executeSqlScript(connection,
                    new FileSystemResource("src/main/resources/db/migration/V54__create_closing_basket_pick.sql"));
        }
        for (int i = 1; i <= 7; i++)
            jdbc.update("insert into stock values (?, ?, ?)", i, "00000" + i, "종목" + i);
        // 후보: 1~6은 관찰(6은 최종), 7은 제외라 바구니에 들어가지 않아요. 2는 정밀·Broad로 두 번 나와요(최종 쪽 점수를 써요).
        String snapshot = """
                {"evaluations":[
                 {"stockCode":"000001","disposition":"WATCH","finalScore":50,"candidateSource":"BROAD"},
                 {"stockCode":"000002","disposition":"WATCH","finalScore":20,"candidateSource":"BROAD"},
                 {"stockCode":"000002","disposition":"SELECTED","finalScore":70,"candidateSource":"PRECISION"},
                 {"stockCode":"000003","disposition":"WATCH","finalScore":40,"candidateSource":"BROAD"},
                 {"stockCode":"000004","disposition":"WATCH","finalScore":30,"candidateSource":"BROAD"},
                 {"stockCode":"000005","disposition":"WATCH","finalScore":10,"candidateSource":"BROAD"},
                 {"stockCode":"000006","disposition":"WATCH","finalScore":60,"candidateSource":"BROAD"},
                 {"stockCode":"000007","disposition":"EXCLUDED","finalScore":99,"candidateSource":"BROAD"}]}""";
        jdbc.update("insert into closing_recommendation_run values (1, ?, 'FORWARD', ?, ?, ?)", LocalDate.parse(DAY),
                ts("06:15:00"), ts("06:16:00"), snapshot);
        // 15:14 스냅샷(가격, 고가, 저가, 거래대금, 등락률). 강도: 1=0.9, 2=0.1, 3=0.5, 4=1.0, 5=0.7, 6=범위 없음
        snap(1, "06:14:00", "109", "110", "100", "1000", "2");
        snap(2, "06:14:00", "101", "110", "100", "9000", "1");
        snap(3, "06:14:00", "105", "110", "100", "4000", "-1");
        snap(4, "06:14:00", "110", "110", "100", "500", "3");
        snap(5, "06:14:00", "107", "110", "100", "3000", "5");
        snap(6, "06:14:00", "100", "100", "100", "100", "0");
        // 평가 시각 뒤 스냅샷은 쓰지 않아요(2가 마감 강도 1위가 되면 미래 자료를 쓴 거예요).
        snap(2, "06:16:00", "110", "110", "100", "9500", "1");
        // 이전 20거래일 거래대금: 1·2·3·5는 하루 1000, 4는 9일뿐(평균 없음), 6은 100
        for (int day = 1; day <= 12; day++) {
            LocalDate date = LocalDate.parse(DAY).minusDays(day);
            for (int stock : new int[] { 1, 2, 3, 5 })
                candle(stock, date, "100", "100", "1000");
            if (day <= 9)
                candle(4, date, "100", "100", "1000");
            candle(6, date, "100", "100", "100");
        }
    }

    @AfterEach
    void tearDown() {
        jdbc.execute("shutdown");
    }

    @Test
    void picksFromCandidatesWithDataBeforeTheEvaluationOnly() {
        var service = service("2026-10-13T07:00:00Z");
        var result = service.refresh(LocalDate.parse(DAY).minusDays(3));

        assertThat(result.pickedDays()).isEqualTo(1);
        assertThat(codes("A")).containsExactly("000002", "000006", "000001", "000003", "000004");
        // 마감 강도: 4(1.0) > 1(0.9) > 5(0.7) > 3(0.5) > 2(0.1). 6은 고저 범위가 없어 빠져요.
        assertThat(codes("B")).containsExactly("000004", "000001", "000005", "000003", "000002");
        // 거래대금 급증: 상승 종목 중 2(9배) > 5(3배) > 1(1배). 3은 하락, 4는 평균 없음, 6은 상승 아님.
        assertThat(codes("C")).containsExactly("000002", "000005", "000001");
        assertThat(codes("R")).hasSize(5).doesNotContain("000007");
        assertThat(codes("ALL")).containsExactly("000001", "000002", "000003", "000004", "000005", "000006");
        assertThat(jdbc.queryForObject("select count(*) from closing_basket_pick where counted", Integer.class)).isZero();

        // 다시 돌려도 고른 종목은 그대로예요.
        jdbc.update("update market_broad_snapshot set current_price = 100 where stock_id = 4");
        assertThat(service.refresh(LocalDate.parse(DAY).minusDays(3)).pickedDays()).isZero();
        assertThat(codes("B").get(0)).isEqualTo("000004");
    }

    @Test
    void scoresNextTradingDayAfterTheDailyCandlesArrive() {
        service("2026-10-13T07:00:00Z").refresh(LocalDate.parse(DAY));
        assertThat(service("2026-10-14T01:00:00Z").refresh(LocalDate.parse(DAY)).scored()).isZero();

        for (int stock = 1; stock <= 6; stock++)
            candle(stock, LocalDate.parse(DAY), "100", "100", "1000");
        candle(1, LocalDate.parse(NEXT), "102", "105", "1000");
        candle(2, LocalDate.parse(NEXT), "140", "150", "1000");
        candle(3, LocalDate.parse(NEXT), "99", "97", "1000");
        candle(4, LocalDate.parse(NEXT), "100", "110", "1000");
        candle(6, LocalDate.parse(NEXT), "100", "100", "1000");
        for (int other = 100; other < 200; other++)
            candle(other, LocalDate.parse(NEXT), "1", "1", "1");
        var later = service("2026-10-14T10:00:00Z");
        assertThat(later.refresh(LocalDate.parse(DAY)).scored()).isPositive();

        Map<String, Object> one = jdbc.queryForMap(
                "select status, net_close_pct, net_open_pct from closing_basket_pick where basket = 'A' and stock_code = '000001'");
        assertThat(one.get("STATUS")).isEqualTo("COMPLETE");
        assertThat((BigDecimal) one.get("NET_CLOSE_PCT")).isEqualByComparingTo("5");
        assertThat((BigDecimal) one.get("NET_OPEN_PCT")).isEqualByComparingTo("2");
        assertThat(status("000002")).isEqualTo("SUSPECT");
        // 다음 거래일 당일에는 일봉이 아직 들어오는 중일 수 있어 기다리고, 그다음 날에도 없으면 NO_DATA예요.
        assertThat(status("000005")).isEqualTo("PENDING");
        service("2026-10-15T01:00:00Z").refresh(LocalDate.parse(DAY));
        assertThat(status("000005")).isEqualTo("NO_DATA");

        var summary = later.summary();
        assertThat(summary.latestDate()).isEqualTo(LocalDate.parse(DAY));
        assertThat(summary.latest()).extracting(ClosingBasketService.Pick::basket).doesNotContain("ALL");
        assertThat(summary.pickDates()).containsExactly(LocalDate.parse(DAY));
        // 고른 날이면 그날 종목을, 고른 적 없는 날이면 가장 최근 날 종목을 보여줘요.
        assertThat(later.summary(LocalDate.parse(DAY)).pickDate()).isEqualTo(LocalDate.parse(DAY));
        assertThat(later.summary(LocalDate.parse(DAY).minusDays(30)).pickDate()).isEqualTo(LocalDate.parse(DAY));
        var day = summary.days().get(0);
        assertThat(day.counted()).isFalse();
        // A의 채점된 종목(시가 청산): 6(0), 1(+2), 3(−1), 4(0) → 평균 +0.25, 종가 청산 참고는 0·5·−3·10 → +3. 1위(2)는 SUSPECT라 1위 수익 없음
        assertThat(day.baskets().get("A").top5()).isEqualByComparingTo("0.25");
        assertThat(day.baskets().get("A").top5Close()).isEqualByComparingTo("3");
        assertThat(day.baskets().get("A").top1()).isNull();
        assertThat(summary.gates()).extracting(ClosingBasketService.Gate::verdict).containsOnly("PENDING");
        assertThat(summary.gates().get(0).referenceDays()).isEqualTo(1);
        assertThat(summary.gates().get(0).days()).isZero();

        // 수집이 끊겨 일봉이 늦게 들어오면 7일 안에는 다시 채점해요.
        candle(5, LocalDate.parse(NEXT), "100", "103", "1000");
        service("2026-10-19T10:00:00Z").refresh(LocalDate.parse(DAY));
        assertThat(status("000005")).isEqualTo("COMPLETE");
    }

    @Test
    void gatePassesOnlyAfterFortyCountedDaysBeatingRandomAndAll() {
        List<ClosingBasketService.Day> days = new ArrayList<>();
        for (int i = 0; i < 40; i++)
            days.add(day(LocalDate.of(2026, 12, 3).plusDays(i), true, "1", i < 22 ? "0" : "2", "0.5"));
        assertThat(ClosingBasketService.gate("A", days.subList(0, 39)).verdict()).isEqualTo("PENDING");
        var gate = ClosingBasketService.gate("A", days);
        assertThat(gate.verdict()).isEqualTo("PASS");
        assertThat(gate.winsVsRandom()).isEqualTo(22);

        days.set(0, day(LocalDate.of(2026, 12, 3), true, "1", "2", "0.5"));
        assertThat(ClosingBasketService.gate("A", days).verdict()).isEqualTo("FAIL");
        // 판정 전 날짜(참고)는 세지 않아요.
        days.add(0, day(LocalDate.of(2026, 11, 20), false, "-9", "0", "0"));
        assertThat(ClosingBasketService.gate("A", days).referenceDays()).isEqualTo(1);
        assertThat(ClosingBasketService.gate("A", days).days()).isEqualTo(40);
    }

    private static ClosingBasketService.Day day(LocalDate date, boolean counted, String a, String r, String all) {
        return new ClosingBasketService.Day(date, counted, Map.of(
                "A", new ClosingBasketService.BasketDay(new BigDecimal(a), new BigDecimal(a), null, 5),
                "R", new ClosingBasketService.BasketDay(new BigDecimal(r), null, null, 5),
                "ALL", new ClosingBasketService.BasketDay(new BigDecimal(all), null, null, 6)));
    }

    private List<String> codes(String basket) {
        return jdbc.queryForList("select stock_code from closing_basket_pick where basket = ? order by rank", String.class, basket);
    }

    private String status(String code) {
        return jdbc.queryForObject("select distinct status from closing_basket_pick where stock_code = ?", String.class, code);
    }

    private void snap(int stock, String time, String price, String high, String low, String value, String change) {
        jdbc.update("insert into market_broad_snapshot values (?, ?, ?, ?, ?, ?, ?, ?)", LocalDate.parse(DAY), ts(time), stock,
                new BigDecimal(price), new BigDecimal(high), new BigDecimal(low), new BigDecimal(value), new BigDecimal(change));
    }

    private void candle(int stock, LocalDate date, String open, String close, String value) {
        jdbc.update("insert into daily_adjusted_candle values (?, ?, ?, ?, ?)", stock, date, new BigDecimal(open),
                new BigDecimal(close), new BigDecimal(value));
    }

    private static java.sql.Timestamp ts(String utcTime) {
        return java.sql.Timestamp.from(Instant.parse(DAY + "T" + utcTime + "Z"));
    }

    private ClosingBasketService service(String now) {
        var calendar = new ClosingTradingCalendar(new MarketWideScheduleProperties(false, 120, 30, false, null, null,
                null, null, null, List.of()), Clock.fixed(Instant.parse(now), ZoneOffset.UTC));
        var zero = new TradingCostProperties(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        return new ClosingBasketService(jdbc, calendar, zero, new ObjectMapper(), true);
    }
}
