import type {
  Interval,
  LeadingHorizon,
  LeadingResponse,
  LeadingScore,
  LeadingState,
  LeadingValidation,
} from '../types/leading'

export const STATE_VIEW = {
  IMPROVING: { text: '개선', variant: 'positive' },
  STEADY: { text: '유지', variant: 'secondary' },
  WORSENING: { text: '악화', variant: 'warning' },
  WITHHELD: { text: '판정 보류', variant: 'secondary' },
} as const

const REFERENCE_HEADLINE: Record<LeadingState, string> = {
  IMPROVING: '대표 기업 주가가 강해지는 쪽입니다',
  STEADY: '대표 기업 주가에 뚜렷한 방향이 없습니다',
  WORSENING: '대표 기업 주가가 약해지는 쪽입니다',
  WITHHELD: '자료가 부족해 판정을 보류했습니다',
}

/** 검증은 '악화' 신호만 했으므로, 악화이면서 검증됨일 때만 앞날에 대한 제목과 상태 색을 씁니다. */
export function verdictView(verdict: LeadingState, grade?: LeadingValidation['grade']) {
  if (verdict === 'WORSENING' && grade === 'VERIFIED') {
    return { headline: '시장 불안이 커질 조짐이 있습니다', ...STATE_VIEW.WORSENING }
  }
  const text = verdict === 'WITHHELD' ? '판정 보류' : `${STATE_VIEW[verdict].text} · 참고용`
  return { headline: REFERENCE_HEADLINE[verdict], text, variant: 'secondary' as const }
}

export function gradeText(validation: LeadingValidation | null): string {
  if (!validation) return '과거 검증 없음'
  return validation.grade === 'VERIFIED' ? '악화 신호 검증됨' : '악화 신호 참고용'
}

/** 부호를 붙인 값. 반올림해 0이면 부호를 떼고, 없으면 '-'입니다. */
export function signed(value: number | null, unit: string, digits = 1): string {
  if (value === null) return '-'
  const text = value.toFixed(digits)
  return Number(text) === 0 ? `${Math.abs(value).toFixed(digits)}${unit}` : `${value > 0 ? '+' : ''}${text}${unit}`
}

export function percent(value: number | null): string {
  return value === null ? '-' : `${Math.round(value)}%`
}

/** 예: "-8 ~ +26%p". 계산하지 못했으면 '계산 불가' */
export function intervalText({ low, high }: Interval): string {
  if (low === null || high === null) return '계산 불가'
  return `${signed(low, '', 0)} ~ ${signed(high, '%p', 0)}`
}

/** 예: "이 신호가 켜진 뒤 3개월 안에 시장 불안이 커진 비율 34%, 평소 22%" */
export function resultSentence({ label, signal, baselinePct }: LeadingHorizon): string {
  return signal.hitPct === null
    ? `검증 기간에 이 신호가 켜진 적이 없습니다. ${label} 안에 시장 불안이 커진 비율은 평소 ${percent(baselinePct)}입니다.`
    : `이 신호가 켜진 뒤 ${label} 안에 시장 불안이 커진 비율 ${percent(signal.hitPct)}, 평소 ${percent(baselinePct)}`
}

/** 단순한 대안과의 비교. 구간이 0을 걸치면 낫다고 말하지 않습니다. */
export function comparisonSentence({ advantage }: LeadingHorizon, alternative: string): string {
  const { low, high } = advantage
  if (low === null || high === null) return `단순한 기준(${alternative})과 비교할 만큼 신호가 충분하지 않습니다.`
  if (low > 0) return `단순한 기준(${alternative})보다 불안을 더 잘 가려냈습니다.`
  if (high < 0) return `단순한 기준(${alternative})보다 못했습니다.`
  return `단순한 기준(${alternative})보다 낫다고 볼 근거가 없습니다.`
}

/** 예: "14번 중 6번" */
export function episodeText({ episodes, episodeHits }: LeadingScore): string {
  return episodes ? `${episodes}번 중 ${episodeHits}번` : '없음'
}

/** "2012-10-10" → "2012.10" */
export function yearMonth(iso: string | null): string {
  return iso ? iso.slice(0, 7).replace('-', '.') : '-'
}

/** 수집이 온전하지 않을 때의 안내. 문제가 없으면 null */
export function collectionNotice(data: LeadingResponse): string | null {
  const { collection } = data
  const parts = [
    data.lastAttemptFailed && '최근 수집에 실패해 이전 결과를 보여 줍니다',
    collection?.missing.length && `받지 못해 제외: ${collection.missing.join(', ')}`,
    collection?.cached.length && `이전 값 사용: ${collection.cached.join(', ')}`,
  ].filter(Boolean)
  return parts.length ? `${parts.join(' · ')}.` : null
}

/** 다음 확인까지의 시간(ms). 계산이 끝났으면 null */
export function pollDelay(data: LeadingResponse): number | null {
  if (!data.refreshing) return null
  return data.status === 'PREPARING' ? 2000 : 5000
}
