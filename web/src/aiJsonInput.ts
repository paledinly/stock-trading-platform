/*
 * AI가 준 JSON을 붙여 넣을 때 섞여 들어오는 서식 흔적을 걷어내요.
 * 데스크톱 ChatGPT 등에서 복사하면 마크다운 서식이 남아 줄 끝에 "\", 공백 대신 "&#x20;",
 * "https\://www\.x" 같은 기호 앞 "\"가 붙고 ```json 울타리가 생길 수 있어요.
 */

/** 마크다운이 기호 앞에 붙이는 "\" 대상이에요. JSON 이스케이프(\" \\ \/ \b \f \n \r \t \u)와 겹치는 문자는 빼요. */
const MARKDOWN_ESCAPE = /\\([!#$%&'()*+,\-.:;<=>?@[\]^_`{|}~])/g

/**
 * 하는 일: 원문이 그대로 JSON이면 손대지 않고 돌려줘요. 아니면 서식 흔적을 걷어낸 뒤 JSON으로 읽히면 그 글을 돌려줘요.
 * 걷어내도 읽히지 않으면 원문을 그대로 돌려줘서 서버 검사 오류가 보이게 해요.
 * 받는 것: 붙여 넣은 글. 돌려주는 것: 서버로 보낼 글.
 */
export function cleanAiJson(raw: string): string {
  if (parses(raw)) return raw
  const cleaned = raw
    .trim()
    .replace(/^```[a-zA-Z]*\s*\n/, '')
    .replace(/\n?```\s*$/, '')
    .replace(/&#x([0-9a-fA-F]+);/g, (_, hex: string) => String.fromCodePoint(parseInt(hex, 16)))
    .replace(/&#(\d+);/g, (_, dec: string) => String.fromCodePoint(parseInt(dec, 10)))
    .replace(/&nbsp;/g, ' ')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&amp;/g, '&')
    .replaceAll(String.fromCharCode(160), ' ')
    .replace(/\\(\r?\n)/g, '$1')
    .replace(/\\$/, '')
    .replace(MARKDOWN_ESCAPE, '$1')
  return parses(cleaned) ? cleaned : raw
}

/** 하는 일: JSON으로 읽히는지 확인해요. */
function parses(text: string) {
  try {
    JSON.parse(text)
    return true
  } catch {
    return false
  }
}
