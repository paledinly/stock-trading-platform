/**
 * 마감 후보 바구니 테스트예요. fetch를 가짜로 바꿔 고른 종목, 판정 표, 날짜별 결과가 보이는지 확인해요.
 */
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ClosingBasketPanel, nextTradingDay, type BasketSummary } from './ClosingBasketPanel'

const gate = (basket: string, label: string) => ({ basket, label, verdict: 'PENDING', days: 3, winsVsRandom: 2, meanNet: 0.42, meanVsRandom: 0.1,
  meanVsAll: -0.05, meanTop1: 1.5, meanClose: 0.2, referenceDays: 9, referenceMeanNet: -0.31 })
const summary: BasketSummary = {
  countFrom: '2026-12-03', gateDays: 40, gateWinDays: 22, confirmDays: 20,
  gates: [gate('A', '점수 상위'), gate('B', '마감 강도 상위'), gate('C', '거래대금 급증 상위')],
  latestDate: '2026-12-04',
  latest: [
    { basket: 'A', rank: 1, stockCode: '005930', stockName: '삼성전자', metric: 53, status: 'COMPLETE', netClosePct: 1, netOpenPct: 2.34 },
    { basket: 'B', rank: 1, stockCode: '000660', stockName: 'SK하이닉스', metric: 0.9, status: 'PENDING', netClosePct: null, netOpenPct: null },
  ],
  days: [{ date: '2026-12-03', counted: true, baskets: { A: { top5: 0.42, top1: 1.5, top5Close: 0.2, scored: 5 }, ALL: { top5: -0.12, top1: null, top5Close: 0, scored: 200 } } }],
}

beforeEach(() => {
  globalThis.fetch = vi.fn().mockResolvedValue({ ok: true, status: 200, json: async () => summary }) as unknown as typeof fetch
})

it('shows the picks, the gate and the recent days as unverified', async () => {
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ClosingBasketPanel /></QueryClientProvider>)

  expect(await screen.findByText('2026-12-04 고른 종목')).toBeInTheDocument()
  expect(screen.getByText('검증 중 · 추천 아님')).toBeInTheDocument()
  expect(screen.getByText('삼성전자')).toBeInTheDocument()
  expect(screen.getByText('+2.34%')).toBeInTheDocument()
  expect(screen.getByText('채점 대기')).toBeInTheDocument()
  expect(screen.getAllByText('기록 중')).toHaveLength(3)
  expect(screen.getAllByText('9일 -0.31%')).toHaveLength(3)
  expect(screen.getByText('-0.12%')).toBeInTheDocument()
})

it('loads the picks of an earlier date when it is chosen', async () => {
  const fetchMock = vi.fn().mockImplementation(async (url: string) => ({ ok: true, status: 200, json: async () => url.includes('date=2026-12-03')
    ? { ...summary, pickDate: '2026-12-03', pickDates: ['2026-12-04', '2026-12-03'],
      latest: [{ basket: 'C', rank: 1, stockCode: '035720', stockName: '카카오', metric: 3, status: 'COMPLETE', netClosePct: -1.2, netOpenPct: 0.8 }] }
    : { ...summary, pickDate: '2026-12-04', pickDates: ['2026-12-04', '2026-12-03'] } }))
  globalThis.fetch = fetchMock as unknown as typeof fetch
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ClosingBasketPanel /></QueryClientProvider>)

  fireEvent.change(await screen.findByRole('combobox'), { target: { value: '2026-12-03' } })
  expect(await screen.findByText('2026-12-03 고른 종목')).toBeInTheDocument()
  expect(screen.getByText('카카오')).toBeInTheDocument()
  expect(screen.getByText('+0.80%')).toBeInTheDocument()
  expect(screen.getByText('(-1.20%)')).toBeInTheDocument()
  await waitFor(() => expect(fetchMock).toHaveBeenCalledWith('/api/v1/closing-recommendations/baskets?date=2026-12-03'))
})

it('opens the next trading day flow by default and switches to the pick day', async () => {
  const flow = (date: string) => ({ stockCode: '005930', date, status: 'OK', message: null, live: false, fetchedAt: '2026-12-07T07:00:00Z',
    open: 100, high: 110, low: 95, last: 105, changeFromOpenPct: 5, volume: 3000,
    bars: [{ time: '09:00', open: 100, high: 101, low: 99, close: 100, volume: 1000 }, { time: '09:01', open: 100, high: 110, low: 95, close: 105, volume: 2000 }] })
  const fetchMock = vi.fn().mockImplementation(async (url: string) => {
    const date = url.match(/date=([\d-]+)/)?.[1] ?? ''
    const weekday = new Date(`${date}T00:00:00Z`).getUTCDay()
    return { ok: true, status: 200, json: async () => url.includes('session-hours') ? { date, tradingDay: weekday !== 0 && weekday !== 6 }
      : url.includes('intraday-flow') ? flow(date) : summary }
  })
  globalThis.fetch = fetchMock as unknown as typeof fetch
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ClosingBasketPanel /></QueryClientProvider>)

  fireEvent.click(await screen.findByRole('button', { name: '삼성전자' }))
  expect(await screen.findByLabelText('1분봉 가격 흐름')).toBeInTheDocument()
  // 12-04(금)에 고른 종목은 주말을 건너 12-07(월) 시가에 팔아요.
  expect(fetchMock).toHaveBeenCalledWith('/api/v1/stocks/005930/intraday-flow?date=2026-12-07')
  expect(screen.getByRole('button', { name: '다음 거래일 2026-12-07' })).toHaveAttribute('aria-pressed', 'true')
  const chart = screen.getByLabelText('삼성전자 가격 흐름')
  const gate = screen.getByText(/^판정 \(처음/)
  expect(chart.compareDocumentPosition(gate) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()

  fireEvent.click(screen.getByRole('button', { name: '고른 날 2026-12-04' }))
  await waitFor(() => expect(fetchMock).toHaveBeenCalledWith('/api/v1/stocks/005930/intraday-flow?date=2026-12-04'))

  fireEvent.click(screen.getByRole('button', { name: '닫기' }))
  expect(screen.queryByLabelText('삼성전자 가격 흐름')).not.toBeInTheDocument()
})

it('has no next trading day before it comes', async () => {
  globalThis.fetch = vi.fn().mockResolvedValue({ ok: true, status: 200, json: async () => ({ tradingDay: true }) }) as unknown as typeof fetch
  expect(await nextTradingDay('2026-12-09', '2026-12-09')).toBeNull()
  expect(await nextTradingDay('2026-12-09', '2026-12-10')).toBe('2026-12-10')
})
