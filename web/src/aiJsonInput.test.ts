/*
 * cleanAiJson(붙여 넣은 AI JSON의 서식 흔적 정리)을 확인해요.
 */
import { describe, expect, it } from 'vitest'
import { cleanAiJson } from './aiJsonInput'

describe('cleanAiJson', () => {
  it('정상 JSON은 그대로 둬요', () => {
    const raw = '{"a": "x\\\\.y", "b": "https://x.com"}'
    expect(cleanAiJson(raw)).toBe(raw)
  })

  it('데스크톱 ChatGPT에서 복사한 마크다운 흔적을 걷어내요', () => {
    const raw = [
      '{\\',
      '&#x20; "analysisId": "20261209-PREMARKET",\\',
      '&#x20; "source": "https\\://www\\.yna.co.kr/view/A",\\',
      '&#x20; "summary": "최근 5\\~10분 거래대금",\\',
      '&#x20; "quote": "그는 \\"확인\\"했다",\\',
      '&#x20; "picks": []\\',
      '}',
    ].join('\n')
    const parsed = JSON.parse(cleanAiJson(raw))
    expect(parsed.source).toBe('https://www.yna.co.kr/view/A')
    expect(parsed.summary).toBe('최근 5~10분 거래대금')
    expect(parsed.quote).toBe('그는 "확인"했다')
    expect(parsed.picks).toEqual([])
  })

  it('```json 울타리를 벗겨요', () => {
    expect(JSON.parse(cleanAiJson('```json\n{"a": 1}\n```'))).toEqual({ a: 1 })
  })

  it('고쳐도 JSON이 아니면 원문을 돌려줘요', () => {
    expect(cleanAiJson('{"a": ')).toBe('{"a": ')
  })
})
