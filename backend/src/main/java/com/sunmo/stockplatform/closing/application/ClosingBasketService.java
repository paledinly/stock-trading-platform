/*
 * 마감 후보 바구니 기록(docs/CLOSING_BASKETS.md)이에요.
 * 15:15 공식 평가(FORWARD)의 최종·관찰 후보에서 미리 정한 고르기 방식으로 매일 5종목씩 고르고,
 * 그날 종가 매수 → 다음 거래일 시가 매도(보조: 종가 매도)의 비용 뺀 수익을 일봉으로 채점해요.
 *   A 점수 상위 · B 마감 강도(15:15 직전 당일 고저 범위 안 위치) 상위 · C 거래대금 급증(상승 종목 중 20일 평균 대비) 상위
 *   R 무작위(씨앗 = 날짜) · ALL 후보 전체
 * 고르기에 쓰는 값은 모두 평가 시각(evaluated_as_of) 이전 자료예요. 추천·점수 로직은 이 기록을 읽지 않아요.
 * 판정 기준은 문서 4절이에요. 결과를 보고 바꾸지 않아요.
 */
package com.sunmo.stockplatform.closing.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sunmo.stockplatform.closing.config.TradingCostProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.Function;

/** 매일 후보 바구니를 고르고 다음 거래일 성과를 채점해요. */
@Service
public class ClosingBasketService {
    private static final Logger log = LoggerFactory.getLogger(ClosingBasketService.class);
    /** 이 날짜부터 판정에 세요. 그 전 날짜(되채운 기록)는 참고로만 보여 줘요. */
    public static final LocalDate COUNT_FROM = LocalDate.of(2026, 12, 3);
    /** 판정: 처음 40일. A·B·C 각각 평균 비용 뺀 수익 > 0, 무작위·전체보다 높고, 무작위를 이긴 날 22일 이상. */
    public static final int GATE_DAYS = 40;
    public static final int GATE_WIN_DAYS = 22;
    /** 통과한 방식도 이어지는 20일에 같은 조건(평균 > 0, 무작위보다 높음)을 다시 넘어야 추천에 써요. */
    public static final int CONFIRM_DAYS = 20;
    public static final int TOP = 5;
    public static final List<String> TESTED = List.of("A", "B", "C");
    public static final Map<String, String> LABELS = Map.of("A", "점수 상위", "B", "마감 강도 상위", "C", "거래대금 급증 상위",
            "R", "무작위", "ALL", "후보 전체");
    static final int AVG_DAYS = 20;
    static final int AVG_MIN_DAYS = 10;
    static final int MIN_DAILY_ROWS = 100;
    static final int LOOKBACK_DAYS = 10;
    static final BigDecimal SUSPECT_GAP = new BigDecimal("30");
    /** NO_DATA(일봉 없음)는 다음 거래일부터 이 기간(일) 동안 다시 채점해요. 수집이 끊겨 늦게 들어오는 일봉 대비예요(AI 계획 채점과 같은 방식). */
    static final int RETRY_DAYS = 7;
    /** 평가 시각 직전 30분 안의 Broad 스냅샷만 고르기 값으로 써요. */
    static final Duration SNAPSHOT_WINDOW = Duration.ofMinutes(30);

    /** 고르기 대상 한 종목과 평가 시각 직전 값이에요. 값이 없으면 null이에요. */
    record Candidate(long stockId, String code, BigDecimal score, BigDecimal price, BigDecimal high, BigDecimal low,
            BigDecimal value, BigDecimal change, BigDecimal average) {
        BigDecimal strength() {
            if (price == null || high == null || low == null || high.compareTo(low) <= 0)
                return null;
            return price.subtract(low).divide(high.subtract(low), 6, RoundingMode.HALF_UP);
        }

        BigDecimal surge() {
            if (value == null || average == null || average.signum() <= 0 || change == null || change.signum() <= 0)
                return null;
            return value.divide(average, 6, RoundingMode.HALF_UP);
        }
    }

    public record Refresh(int pickedDays, int scored) { }

    /** 바구니 하나의 하루 결과예요. top5는 채점된 종목 평균, top1은 1위 종목 수익이에요(다음 날 시가 청산, %). top5Close는 종가 청산 참고값이에요. */
    public record BasketDay(BigDecimal top5, BigDecimal top1, BigDecimal top5Close, int scored) { }

    public record Day(LocalDate date, boolean counted, Map<String, BasketDay> baskets) { }

    /** 판정 하나예요. 평균은 모두 다음 날 시가 청산 비용 뺀 %예요(meanClose만 종가 청산 참고). */
    public record Gate(String basket, String label, String verdict, int days, int winsVsRandom, BigDecimal meanNet,
            BigDecimal meanVsRandom, BigDecimal meanVsAll, BigDecimal meanTop1, BigDecimal meanClose, int referenceDays,
            BigDecimal referenceMeanNet) { }

    public record Pick(String basket, int rank, String stockCode, String stockName, BigDecimal metric, String status,
            BigDecimal netClosePct, BigDecimal netOpenPct) { }

    public record Summary(LocalDate countFrom, int gateDays, int gateWinDays, int confirmDays, List<Gate> gates,
            LocalDate latestDate, List<Pick> latest, List<Day> days, LocalDate pickDate, List<LocalDate> pickDates) { }

    private final JdbcTemplate jdbc;
    private final ClosingTradingCalendar calendar;
    private final TradingCostProperties costs;
    private final ObjectMapper json;
    private final boolean enabled;

    public ClosingBasketService(JdbcTemplate jdbc, ClosingTradingCalendar calendar, TradingCostProperties costs,
            ObjectMapper json, @Value("${closing.baskets.enabled:true}") boolean enabled) {
        this.jdbc = jdbc;
        this.calendar = calendar;
        this.costs = costs;
        this.json = json;
        this.enabled = enabled;
    }

    /** 하는 일: 평일 15:00~21:55 5분마다 오늘·최근 날짜의 바구니를 고르고 채점해요(이미 고른 날은 다시 고르지 않아요). */
    @Scheduled(cron = "${closing.baskets.cron:0 */5 15-21 * * MON-FRI}", zone = "Asia/Seoul")
    public void scheduled() {
        if (!enabled)
            return;
        try {
            Refresh result = refresh(calendar.today().minusDays(LOOKBACK_DAYS));
            if (result.pickedDays() > 0 || result.scored() > 0)
                log.info("Closing baskets: {}", result);
        } catch (RuntimeException error) {
            log.warn("Closing baskets failed: {}", error.getMessage());
        }
    }

    /** 하는 일: from부터 오늘까지 완료된 공식 평가가 있는데 아직 고르지 않은 날을 고르고, 채점할 수 있는 기록을 채점해요. */
    @Transactional
    public Refresh refresh(LocalDate from) {
        LocalDate today = calendar.today();
        Map<LocalDate, Map<String, Object>> runs = new LinkedHashMap<>();
        for (Map<String, Object> run : jdbc.queryForList("""
                select recommendation_date, evaluated_as_of, response_snapshot from closing_recommendation_run
                where execution_mode = 'FORWARD' and completed_at is not null and recommendation_date between ? and ?
                order by recommendation_date, completed_at desc""", Date.valueOf(from), Date.valueOf(today)))
            runs.putIfAbsent(((Date) run.get("recommendation_date")).toLocalDate(), run);
        int picked = 0;
        for (var entry : runs.entrySet()) {
            Integer existing = jdbc.queryForObject("select count(*) from closing_basket_pick where recommendation_date = ?",
                    Integer.class, Date.valueOf(entry.getKey()));
            if (existing != null && existing > 0)
                continue;
            Object asOf = entry.getValue().get("evaluated_as_of");
            if (asOf == null)
                continue;
            if (pick(entry.getKey(), instant(asOf), (String) entry.getValue().get("response_snapshot")) > 0)
                picked++;
        }
        return new Refresh(picked, evaluate());
    }

    /** 하는 일: 하루의 바구니를 골라 저장해요. 돌려주는 것: 저장한 행 수. */
    int pick(LocalDate date, Instant asOf, String snapshot) {
        List<Candidate> candidates = candidates(date, asOf, snapshot);
        if (candidates.isEmpty())
            return 0;
        Map<String, List<Candidate>> baskets = baskets(date, candidates);
        Map<String, Function<Candidate, BigDecimal>> metric = Map.of("A", Candidate::score, "B", Candidate::strength,
                "C", Candidate::surge, "R", Candidate::score, "ALL", Candidate::score);
        Timestamp now = Timestamp.from(calendar.now());
        boolean counted = !date.isBefore(COUNT_FROM);
        int saved = 0;
        for (var basket : baskets.entrySet()) {
            int rank = 0;
            for (Candidate c : basket.getValue())
                saved += jdbc.update("""
                        insert into closing_basket_pick(recommendation_date, basket, stock_id, stock_code, rank, metric, counted,
                          picked_at, status) values (?, ?, ?, ?, ?, ?, ?, ?, 'PENDING')""", Date.valueOf(date),
                        basket.getKey(), c.stockId(), c.code(), ++rank, metric.get(basket.getKey()).apply(c), counted, now);
        }
        return saved;
    }

    /** 하는 일: 공식 평가 기록에서 최종·관찰 후보를 읽고 평가 시각 직전 Broad 스냅샷과 이전 20거래일 평균 거래대금을 붙여요. */
    List<Candidate> candidates(LocalDate date, Instant asOf, String snapshot) {
        Map<String, BigDecimal> scores = new LinkedHashMap<>();
        Map<String, Boolean> selected = new HashMap<>();
        try {
            for (JsonNode row : json.readTree(snapshot).path("evaluations")) {
                String disposition = row.path("disposition").asText("");
                String code = row.path("stockCode").asText("");
                if (code.isEmpty() || !disposition.equals("SELECTED") && !disposition.equals("WATCH"))
                    continue;
                BigDecimal score = row.path("finalScore").isNumber() ? row.path("finalScore").decimalValue() : null;
                // 같은 종목이 정밀·Broad로 두 번 나오면 최종 추천 쪽, 그다음 높은 점수를 써요.
                boolean isSelected = disposition.equals("SELECTED");
                BigDecimal before = scores.get(code);
                if (!scores.containsKey(code) || isSelected && !selected.get(code)
                        || isSelected == selected.get(code) && before == null
                        || isSelected == selected.get(code) && score != null && score.compareTo(before) > 0) {
                    scores.put(code, score);
                    selected.put(code, isSelected);
                }
            }
        } catch (Exception error) {
            throw new IllegalStateException("Failed to read recommendation snapshot for " + date, error);
        }
        if (scores.isEmpty())
            return List.of();
        String marks = String.join(",", Collections.nCopies(scores.size(), "?"));
        Map<String, Long> ids = new HashMap<>();
        jdbc.query("select id, stock_code from stock where stock_code in (" + marks + ")",
                rs -> { ids.put(rs.getString(2), rs.getLong(1)); }, scores.keySet().toArray());
        if (ids.isEmpty())
            return List.of();
        String idMarks = String.join(",", Collections.nCopies(ids.size(), "?"));
        List<Object> args = new ArrayList<>(List.of(Date.valueOf(date), Timestamp.from(asOf.minus(SNAPSHOT_WINDOW)),
                Timestamp.from(asOf)));
        args.addAll(ids.values());
        Map<Long, Map<String, Object>> snaps = new HashMap<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                select stock_id, current_price, day_high, day_low, accumulated_trading_value, change_rate from market_broad_snapshot
                where session_date = ? and captured_at > ? and captured_at <= ? and stock_id in (""" + idMarks
                + ") order by stock_id, captured_at desc", args.toArray()))
            snaps.putIfAbsent(((Number) row.get("stock_id")).longValue(), row);
        List<Object> avgArgs = new ArrayList<>(List.of(Date.valueOf(date.minusDays(45)), Date.valueOf(date)));
        avgArgs.addAll(ids.values());
        Map<Long, List<BigDecimal>> values = new HashMap<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                select stock_id, trading_value from daily_adjusted_candle where trade_date >= ? and trade_date < ?
                  and stock_id in (""" + idMarks + ") order by stock_id, trade_date desc", avgArgs.toArray())) {
            List<BigDecimal> list = values.computeIfAbsent(((Number) row.get("stock_id")).longValue(), k -> new ArrayList<>());
            BigDecimal value = decimal(row.get("trading_value"));
            if (list.size() < AVG_DAYS && value != null)
                list.add(value);
        }
        List<Candidate> result = new ArrayList<>();
        for (var entry : scores.entrySet()) {
            Long id = ids.get(entry.getKey());
            if (id == null)
                continue;
            Map<String, Object> snap = snaps.getOrDefault(id, Map.of());
            List<BigDecimal> history = values.getOrDefault(id, List.of());
            BigDecimal average = history.size() < AVG_MIN_DAYS ? null : mean(history);
            result.add(new Candidate(id, entry.getKey(), entry.getValue(), decimal(snap.get("current_price")),
                    decimal(snap.get("day_high")), decimal(snap.get("day_low")), decimal(snap.get("accumulated_trading_value")),
                    decimal(snap.get("change_rate")), average));
        }
        return result;
    }

    /** 바구니 다섯 개를 골라요. 같은 값이면 15:15 거래대금이 큰 쪽, 그다음 종목 코드 순이에요. */
    static Map<String, List<Candidate>> baskets(LocalDate date, List<Candidate> candidates) {
        Comparator<Candidate> tie = Comparator.comparing(Candidate::value, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(Candidate::code);
        Map<String, List<Candidate>> baskets = new LinkedHashMap<>();
        baskets.put("A", top(candidates, Candidate::score, tie));
        baskets.put("B", top(candidates, Candidate::strength, tie));
        baskets.put("C", top(candidates, Candidate::surge, tie));
        List<Candidate> shuffled = new ArrayList<>(candidates.stream().sorted(Comparator.comparing(Candidate::code)).toList());
        Collections.shuffle(shuffled, new Random(Long.parseLong(date.format(DateTimeFormatter.BASIC_ISO_DATE))));
        baskets.put("R", List.copyOf(shuffled.subList(0, Math.min(TOP, shuffled.size()))));
        baskets.put("ALL", candidates.stream().sorted(Comparator.comparing(Candidate::code)).toList());
        return baskets;
    }

    private static List<Candidate> top(List<Candidate> candidates, Function<Candidate, BigDecimal> metric,
            Comparator<Candidate> tie) {
        return candidates.stream().filter(c -> metric.apply(c) != null)
                .sorted(Comparator.comparing(metric, Comparator.reverseOrder()).thenComparing(tie)).limit(TOP).toList();
    }

    /** 하는 일: 다음 거래일 일봉이 들어온 PENDING 기록을 채점해요. 일봉이 없는 종목은 다음 거래일 다음 날에야 NO_DATA로 정하고, 그 뒤 RETRY_DAYS일 동안 다시 채점해요. 돌려주는 것: 채점한 행 수. */
    int evaluate() {
        LocalDate today = calendar.today();
        int done = 0;
        for (LocalDate date : jdbc.queryForList("""
                select distinct recommendation_date from closing_basket_pick
                where status = 'PENDING' or (status = 'NO_DATA' and next_date >= ?) order by 1""", Date.class,
                Date.valueOf(today.minusDays(RETRY_DAYS)))
                .stream().map(Date::toLocalDate).toList()) {
            LocalDate next = calendar.nextTradingDay(date);
            if (next.isAfter(today))
                continue;
            Integer rows = jdbc.queryForObject("select count(*) from daily_adjusted_candle where trade_date = ?", Integer.class,
                    Date.valueOf(next));
            if (rows == null || rows < MIN_DAILY_ROWS)
                continue;
            for (Map<String, Object> row : jdbc.queryForList("""
                    select distinct p.stock_id, p.status, d.close_price entry_close, n.open_price next_open, n.close_price next_close
                    from closing_basket_pick p
                      left join daily_adjusted_candle d on d.stock_id = p.stock_id and d.trade_date = ?
                      left join daily_adjusted_candle n on n.stock_id = p.stock_id and n.trade_date = ?
                    where p.recommendation_date = ? and p.status in ('PENDING', 'NO_DATA')""", Date.valueOf(date), Date.valueOf(next),
                    Date.valueOf(date))) {
                BigDecimal entry = decimal(row.get("entry_close"));
                BigDecimal open = decimal(row.get("next_open"));
                BigDecimal close = decimal(row.get("next_close"));
                BigDecimal gap = pct(open, entry);
                // 다음 거래일 당일에는 일봉 수집(18:30)이 아직 진행 중일 수 있어요. 없는 종목은 다음 날까지 기다린 뒤에만 NO_DATA로 정해요.
                boolean missing = entry == null || open == null || close == null;
                if (missing && (!today.isAfter(next) || "NO_DATA".equals(row.get("status"))))
                    continue;
                String status = entry == null || open == null || close == null || entry.signum() <= 0 ? "NO_DATA"
                        : gap == null || gap.abs().compareTo(SUSPECT_GAP) > 0 ? "SUSPECT" : "COMPLETE";
                done += jdbc.update("""
                        update closing_basket_pick set next_date = ?, status = ?, entry_close = ?, next_open = ?, next_close = ?,
                          net_close_pct = ?, net_open_pct = ?, cost_assumption = ?, evaluated_at = ?
                        where recommendation_date = ? and stock_id = ?""", Date.valueOf(next), status, entry, open, close,
                        status.equals("COMPLETE") ? net(entry, close) : null, status.equals("COMPLETE") ? net(entry, open) : null,
                        costText(), Timestamp.from(calendar.now()), Date.valueOf(date), row.get("stock_id"));
            }
        }
        return done;
    }

    /** 하는 일: 판정과 날짜별 바구니 결과, 가장 최근 날의 고른 종목을 돌려줘요. */
    public Summary summary() {
        return summary(null);
    }

    /** 하는 일: summary()와 같고, 고른 종목은 requested 날짜 것을 돌려줘요(없거나 고른 적 없는 날이면 가장 최근 날). */
    public Summary summary(LocalDate requested) {
        Map<LocalDate, Boolean> counted = new TreeMap<>();
        Map<LocalDate, Map<String, List<Object[]>>> rows = new TreeMap<>();
        jdbc.query("""
                select recommendation_date, basket, rank, counted, net_open_pct, net_close_pct from closing_basket_pick
                where status = 'COMPLETE' order by recommendation_date, basket, rank""", rs -> {
            LocalDate date = rs.getDate(1).toLocalDate();
            counted.put(date, rs.getBoolean(4));
            rows.computeIfAbsent(date, d -> new HashMap<>()).computeIfAbsent(rs.getString(2), b -> new ArrayList<>())
                    .add(new Object[] { rs.getInt(3), rs.getBigDecimal(5), rs.getBigDecimal(6) });
        });
        List<Day> days = new ArrayList<>();
        for (var entry : rows.entrySet()) {
            Map<String, BasketDay> baskets = new LinkedHashMap<>();
            for (String basket : List.of("A", "B", "C", "R", "ALL")) {
                List<Object[]> list = entry.getValue().getOrDefault(basket, List.of());
                if (list.isEmpty())
                    continue;
                BigDecimal top1 = list.stream().filter(r -> (int) r[0] == 1).map(r -> (BigDecimal) r[1]).findFirst().orElse(null);
                baskets.put(basket, new BasketDay(mean(list.stream().map(r -> (BigDecimal) r[1]).toList()), top1,
                        mean(list.stream().map(r -> (BigDecimal) r[2]).toList()), list.size()));
            }
            days.add(new Day(entry.getKey(), counted.get(entry.getKey()), baskets));
        }
        List<Gate> gates = new ArrayList<>();
        for (String basket : TESTED)
            gates.add(gate(basket, days));
        List<LocalDate> pickDates = jdbc.query(
                "select distinct recommendation_date from closing_basket_pick order by recommendation_date desc",
                (rs, i) -> rs.getDate(1).toLocalDate());
        LocalDate latest = pickDates.isEmpty() ? null : pickDates.get(0);
        LocalDate shown = requested != null && pickDates.contains(requested) ? requested : latest;
        List<Pick> picks = shown == null ? List.of() : jdbc.query("""
                select p.basket, p.rank, p.stock_code, s.stock_name, p.metric, p.status, p.net_close_pct, p.net_open_pct
                from closing_basket_pick p left join stock s on s.id = p.stock_id
                where p.recommendation_date = ? and p.basket <> 'ALL' order by p.basket, p.rank""",
                (rs, i) -> new Pick(rs.getString(1), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getBigDecimal(5),
                        rs.getString(6), rs.getBigDecimal(7), rs.getBigDecimal(8)), Date.valueOf(shown));
        return new Summary(COUNT_FROM, GATE_DAYS, GATE_WIN_DAYS, CONFIRM_DAYS, gates, latest, picks, days, shown, pickDates);
    }

    /** 판정 하나를 계산해요. 그 바구니·무작위·전체가 모두 채점된 판정 대상 날만 처음 40일까지 세요. */
    static Gate gate(String basket, List<Day> days) {
        List<Day> usable = days.stream().filter(d -> d.baskets().get(basket) != null && d.baskets().get("R") != null
                && d.baskets().get("ALL") != null && d.baskets().get(basket).top5() != null
                && d.baskets().get("R").top5() != null && d.baskets().get("ALL").top5() != null).toList();
        List<Day> gated = usable.stream().filter(Day::counted).limit(GATE_DAYS).toList();
        List<Day> reference = usable.stream().filter(d -> !d.counted()).toList();
        BigDecimal meanNet = mean(gated.stream().map(d -> d.baskets().get(basket).top5()).toList());
        BigDecimal vsRandom = mean(gated.stream().map(d -> d.baskets().get(basket).top5().subtract(d.baskets().get("R").top5()))
                .toList());
        BigDecimal vsAll = mean(gated.stream().map(d -> d.baskets().get(basket).top5().subtract(d.baskets().get("ALL").top5()))
                .toList());
        int wins = (int) gated.stream()
                .filter(d -> d.baskets().get(basket).top5().compareTo(d.baskets().get("R").top5()) > 0).count();
        String verdict = gated.size() < GATE_DAYS ? "PENDING"
                : meanNet.signum() > 0 && vsRandom.signum() > 0 && vsAll.signum() > 0 && wins >= GATE_WIN_DAYS ? "PASS" : "FAIL";
        return new Gate(basket, LABELS.get(basket), verdict, gated.size(), wins, meanNet, vsRandom, vsAll,
                mean(gated.stream().map(d -> d.baskets().get(basket).top1()).toList()),
                mean(gated.stream().map(d -> d.baskets().get(basket).top5Close()).toList()), reference.size(),
                mean(reference.stream().map(d -> d.baskets().get(basket).top5()).toList()));
    }

    /** 종가 매수 → 청산가 매도의 비용 뺀 수익률(%)이에요. AI 후보 채점과 같은 식이에요. */
    BigDecimal net(BigDecimal buyPrice, BigDecimal sellPrice) {
        if (buyPrice == null || sellPrice == null || buyPrice.signum() <= 0)
            return null;
        BigDecimal hundred = BigDecimal.valueOf(100);
        BigDecimal buy = buyPrice.multiply(BigDecimal.ONE.add(costs.buyFeePercent().add(costs.buySlippagePercent())
                .divide(hundred, 10, RoundingMode.HALF_UP)));
        BigDecimal sell = sellPrice.multiply(BigDecimal.ONE.subtract(costs.sellFeePercent().add(costs.sellTaxPercent())
                .add(costs.sellSlippagePercent()).divide(hundred, 10, RoundingMode.HALF_UP)));
        return sell.subtract(buy).multiply(hundred).divide(buy, 6, RoundingMode.HALF_UP);
    }

    private String costText() {
        return "{\"buyFeePercent\":\"" + costs.buyFeePercent().toPlainString() + "\",\"sellFeePercent\":\""
                + costs.sellFeePercent().toPlainString() + "\",\"sellTaxPercent\":\"" + costs.sellTaxPercent().toPlainString()
                + "\",\"buySlippagePercent\":\"" + costs.buySlippagePercent().toPlainString()
                + "\",\"sellSlippagePercent\":\"" + costs.sellSlippagePercent().toPlainString() + "\"}";
    }

    private static BigDecimal pct(BigDecimal value, BigDecimal base) {
        if (value == null || base == null || base.signum() <= 0)
            return null;
        return value.subtract(base).multiply(BigDecimal.valueOf(100)).divide(base, 6, RoundingMode.HALF_UP);
    }

    static BigDecimal mean(List<BigDecimal> values) {
        List<BigDecimal> present = values.stream().filter(v -> v != null).toList();
        if (present.isEmpty())
            return null;
        return present.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(present.size()), 6, RoundingMode.HALF_UP);
    }

    /** DB 드라이버에 따라 Timestamp나 OffsetDateTime으로 와요. */
    private static Instant instant(Object value) {
        if (value instanceof Timestamp timestamp)
            return timestamp.toInstant();
        if (value instanceof java.time.OffsetDateTime offset)
            return offset.toInstant();
        throw new IllegalStateException("Unexpected time value: " + value.getClass());
    }

    private static BigDecimal decimal(Object value) {
        return value == null ? null : value instanceof BigDecimal big ? big : new BigDecimal(value.toString());
    }
}
