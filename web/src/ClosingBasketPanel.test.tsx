/**
 * 마감 후보 바구니 테스트예요. fetch를 가짜로 바꿔 고른 종목, 판정 표, 날짜별 결과가 보이는지 확인해요.
 */
import { render, screen } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ClosingBasketPanel, type BasketSummary } from './ClosingBasketPanel'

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
