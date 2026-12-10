/**
 * 마감 후보 바구니(docs/CLOSING_BASKETS.md)예요.
 * 15:15 공식 평가의 최종·관찰 후보에서 미리 정한 방식(A 점수, B 마감 강도, C 거래대금 급증)으로 매일 5종목을 고르고,
 * 그날 종가 매수 → 다음 거래일 시가 매도의 비용 뺀 수익을 무작위·후보 전체와 비교해요. 검증 중이라 추천이 아니에요.
 * 종목을 누르면 1분봉 흐름(PriceFlow, AI 장전과 같은 그래프)이 판정 표 위에 펼쳐져요.
 * 기본은 매도하는 다음 거래일이고, 그날이 아직 안 왔으면 고른 날이에요. 버튼으로 바꿔 볼 수 있어요.
 */
import { useState } from 'react'
import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { PriceFlow } from './PriceFlow'

type Gate = { basket: string; label: string; verdict: string; days: number; winsVsRandom: number; meanNet: number | null
  meanVsRandom: number | null; meanVsAll: number | null; meanTop1: number | null; meanClose: number | null
  referenceDays: number; referenceMeanNet: number | null }
type Pick = { basket: string; rank: number; stockCode: string; stockName: string | null; metric: number | null; status: string
  netClosePct: number | null; netOpenPct: number | null }
type BasketDay = { top5: number | null; top1: number | null; top5Close: number | null; scored: number }
type Day = { date: string; counted: boolean; baskets: Record<string, BasketDay> }
export type BasketSummary = { countFrom: string; gateDays: number; gateWinDays: number; confirmDays: number; gates: Gate[]
  latestDate: string | null; latest: Pick[]; days: Day[]; pickDate?: string | null; pickDates?: string[] }

const VERDICT: Record<string, string> = { PENDING: '기록 중', PASS: '통과', FAIL: '미달' }
const LABEL: Record<string, string> = { A: '점수 상위', B: '마감 강도 상위', C: '거래대금 급증 상위', R: '무작위' }
const STATUS: Record<string, string> = { PENDING: '채점 대기', COMPLETE: '채점', NO_DATA: '자료 없음', SUSPECT: '이상 갭' }

const pct = (value: number | null | undefined) => value == null ? '-' : `${value > 0 ? '+' : ''}${value.toFixed(2)}%`
const tone = (value: number | null | undefined) => value == null || value === 0 ? '' : value > 0 ? 'gain' : 'loss'

async function load(date: string | null): Promise<BasketSummary> {
  const response = await fetch(`/api/v1/closing-recommendations/baskets${date ? `?date=${date}` : ''}`)
  if (!response.ok) throw new Error('후보 바구니를 불러오지 못했어요.')
  return response.json()
}

/** 오늘 날짜(서울, YYYY-MM-DD)예요. */
const kstToday = () => new Date().toLocaleDateString('sv-SE', { timeZone: 'Asia/Seoul' })
const addDays = (value: string, days: number) => {
  const day = new Date(`${value}T00:00:00Z`)
  day.setUTCDate(day.getUTCDate() + days)
  return day.toISOString().slice(0, 10)
}

/**
 * 하는 일: date 다음 거래일을 구해요(거래일 여부는 서버 session-hours, ClosingTradingCalendar 기준).
 * 돌려주는 것: 다음 거래일. 그날이 오늘보다 뒤(아직 안 옴)이거나 못 구하면 null.
 */
export async function nextTradingDay(date: string, today = kstToday()): Promise<string | null> {
  for (let i = 1; i <= 10; i++) {
    const day = addDays(date, i)
    if (day > today) return null
    const response = await fetch(`/api/v1/closing-recommendations/session-hours?date=${day}`)
    if (!response.ok) return null
    if ((await response.json()).tradingDay) return day
  }
  return null
}

export function ClosingBasketPanel() {
  const [date, setDate] = useState<string | null>(null)
  const [open, setOpen] = useState<{ code: string; name: string } | null>(null)
  const [flowDay, setFlowDay] = useState<'pick' | 'next' | null>(null)
  const choose = (value: string) => { setDate(value); setOpen(null); setFlowDay(null) }
  const summary = useQuery({ queryKey: ['closing-baskets', date], queryFn: () => load(date), placeholderData: keepPreviousData })
  const data = summary.data
  const shown = data?.pickDate ?? data?.latestDate ?? null
  const next = useQuery({ queryKey: ['next-trading-day', shown], queryFn: () => nextTradingDay(shown!), enabled: open != null && shown != null,
    staleTime: 10 * 60_000 })
  const exitDay = next.data ?? null
  const showNext = exitDay != null && flowDay !== 'pick'
  const flowDate = showNext ? exitDay : shown
  const dates = data?.pickDates ?? (data?.latestDate ? [data.latestDate] : [])
  const recent = [...(data?.days ?? [])].reverse().slice(0, 10)
  return <section className="closingBaskets" aria-label="후보 바구니">
    <h2>매일 후보 바구니 <span className="basketTag">검증 중 · 추천 아님</span></h2>
    <p className="closingNote">15:15 공식 평가의 최종·관찰 후보에서 미리 정한 방식으로 매일 5종목을 골라, 그날 종가 매수 → 다음 거래일 시가 매도의 비용 뺀 수익을 무작위·후보 전체와 비교해요. {data?.countFrom ?? '2026-12-03'}부터 {data?.gateDays ?? 40}일을 판정에 세요.</p>
    {summary.isError && <p className="closingEmpty">후보 바구니를 불러오지 못했어요.</p>}
    {data && <>
      <div className="basketDateBar">
        <h3>{shown ? `${shown} 고른 종목` : '아직 고른 날이 없어요'}</h3>
        {dates.length > 1 && <label>날짜 <select value={shown ?? ''} onChange={event => choose(event.target.value)}>
          {dates.map(value => <option key={value} value={value}>{value}{value === data.latestDate ? ' (최근)' : ''}</option>)}
        </select></label>}
      </div>
      <p className="closingNote">종목을 누르면 매도하는 다음 거래일(아직이면 고른 날)의 1분봉 흐름이 판정 표 위에 보여요. 수익은 그날 종가 매수 → 다음 거래일 시가 매도(판정 기준)이고, 괄호는 다음 거래일 종가 매도(참고)예요. 다음 거래일 일봉(18:30 수집)이 들어온 뒤 채점돼요.</p>
      <div className="basketPicks">
        {['A', 'B', 'C', 'R'].map(basket => {
          const picks = (data.latest ?? []).filter(pick => pick.basket === basket)
          return <div className="basketCard" key={basket}>
            <b>{basket} · {LABEL[basket]}</b>
            {picks.length === 0 && <small>해당 종목 없음</small>}
            <ol>{picks.map(pick => <li key={pick.stockCode} className={open?.code === pick.stockCode ? 'selected' : undefined}>
              <button type="button" className="basketStock" aria-expanded={open?.code === pick.stockCode}
                onClick={() => setOpen(open?.code === pick.stockCode ? null : { code: pick.stockCode, name: pick.stockName ?? pick.stockCode })}>
                {pick.stockName ?? pick.stockCode}</button>
              <em className={tone(pick.netOpenPct)}>{pick.status === 'COMPLETE' ? pct(pick.netOpenPct) : STATUS[pick.status] ?? pick.status}</em>
              {pick.status === 'COMPLETE' && <small className="basketClose">({pct(pick.netClosePct)})</small>}
            </li>)}</ol>
          </div>
        })}
      </div>
      {open && shown && <div className="basketFlow">
        <div className="basketFlowHead"><h3>{open.name} <small>{open.code} · {flowDate} 1분봉 ({showNext ? '매도일: 이날 시가에 팔아요' : '고른 날: 이날 종가에 사요'})</small></h3>
          <span className="basketFlowDays" role="group" aria-label="그래프 날짜">
            <button type="button" aria-pressed={!showNext} onClick={() => setFlowDay('pick')}>고른 날 {shown}</button>
            <button type="button" aria-pressed={showNext} disabled={exitDay == null} title={exitDay == null ? '다음 거래일이 아직 오지 않았어요' : undefined}
              onClick={() => setFlowDay('next')}>다음 거래일 {exitDay ?? '(아직)'}</button>
            <button type="button" onClick={() => setOpen(null)}>닫기</button>
          </span></div>
        {next.isLoading ? <p className="closingNote">다음 거래일을 확인하는 중이에요.</p>
          : flowDate && <PriceFlow code={open.code} date={flowDate} name={open.name} />}
      </div>}
      <h3>판정 (처음 {data.gateDays}일, 무작위를 이긴 날 {data.gateWinDays}일 이상)</h3>
      <div className="basketTable">
        <div className="basketRow head"><span>방식</span><span>판정</span><span>일수</span><span>평균(5종목)</span><span>1위만</span><span>무작위 대비</span><span>전체 대비</span><span>참고(판정 전)</span></div>
        {(data.gates ?? []).map(gate => <div className="basketRow" key={gate.basket}>
          <span>{gate.basket} · {gate.label}</span>
          <span>{VERDICT[gate.verdict] ?? gate.verdict}</span>
          <span>{gate.days}일 · 이긴 날 {gate.winsVsRandom}</span>
          <span className={tone(gate.meanNet)}>{pct(gate.meanNet)}</span>
          <span className={tone(gate.meanTop1)}>{pct(gate.meanTop1)}</span>
          <span className={tone(gate.meanVsRandom)}>{pct(gate.meanVsRandom)}</span>
          <span className={tone(gate.meanVsAll)}>{pct(gate.meanVsAll)}</span>
          <span className={tone(gate.referenceMeanNet)}>{gate.referenceDays}일 {pct(gate.referenceMeanNet)}</span>
        </div>)}
      </div>
      {recent.length > 0 && <>
        <h3>최근 날짜별 (5종목 평균, 다음 날 시가 청산 · 날짜를 누르면 그날 종목)</h3>
        <div className="basketTable">
          <div className="basketRow days head"><span>날짜</span><span>A</span><span>B</span><span>C</span><span>무작위</span><span>전체</span></div>
          {recent.map(day => <div className={`basketRow days${day.date === shown ? ' selected' : ''}`} key={day.date}>
            <span><button type="button" className="basketDay" onClick={() => choose(day.date)}>{day.date}{day.counted ? '' : ' (참고)'}</button></span>
            {['A', 'B', 'C', 'R', 'ALL'].map(basket => <span key={basket} className={tone(day.baskets[basket]?.top5)}>{pct(day.baskets[basket]?.top5)}</span>)}
          </div>)}
        </div>
      </>}
      <p className="closingNote">통과한 방식도 이어지는 {data.confirmDays}일에 다시 확인한 뒤에만 추천 규칙에 써요. 세 방식을 함께 보므로 하나쯤은 우연히 통과할 수 있어요.</p>
    </>}
  </section>
}
