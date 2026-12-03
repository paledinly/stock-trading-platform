/*
 * 마감 후보 바구니 기록(docs/CLOSING_BASKETS.md)을 조회하고, 지난 날짜를 되채우는 창구예요.
 * 되채운 날짜(2026-12-03 전)는 판정에 세지 않아요.
 */
package com.sunmo.stockplatform.closing.api;

import com.sunmo.stockplatform.closing.application.ClosingBasketService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/closing-recommendations/baskets")
public class ClosingBasketController {
    private final ClosingBasketService baskets;

    public ClosingBasketController(ClosingBasketService baskets) {
        this.baskets = baskets;
    }

    /** 판정, 날짜별 바구니 결과, date(기본 가장 최근 날)에 고른 종목이에요. */
    @GetMapping
    public ClosingBasketService.Summary summary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return baskets.summary(date);
    }

    /** from(기본 10일 전)부터 아직 고르지 않은 날을 고르고 채점할 수 있는 기록을 채점해요. */
    @PostMapping("/refresh")
    public ClosingBasketService.Refresh refresh(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from) {
        return baskets.refresh(from == null ? LocalDate.now(java.time.ZoneId.of("Asia/Seoul")).minusDays(10) : from);
    }
}
