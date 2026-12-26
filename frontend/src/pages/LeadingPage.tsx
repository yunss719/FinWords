import { useEffect, useState } from 'react'
import { fetchLeading } from '@/api/macroApi'
import { ConsoleRibbon } from '@/components/dashboard/ConsoleRibbon'
import { DirectionalChange } from '@/components/dashboard/IndicatorMeta'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { ErrorNotice } from '@/components/ui/error-notice'
import { Skeleton } from '@/components/ui/separator'
import { formatKst } from '@/lib/asOf'
import {
  collectionNotice,
  comparisonSentence,
  episodeText,
  gradeText,
  intervalText,
  percent,
  pollDelay,
  resultSentence,
  signed,
  STATE_VIEW,
  verdictView,
  yearMonth,
} from '@/lib/leading'
import type {
  LeadingAssessment,
  LeadingCompany,
  LeadingHorizon,
  LeadingResponse,
  LeadingScore,
  LeadingSector,
  LeadingValidation,
} from '@/types/leading'

const PANEL = 'bg-card min-h-72 rounded-xl border shadow-xs'

export function LeadingPage() {
  const [data, setData] = useState<LeadingResponse | null>(null)
  const [error, setError] = useState<string | null>(null)
  /** 값을 올리면 다시 요청합니다. */
  const [version, setVersion] = useState(0)

  // 서버가 뒤에서 계산하는 동안에만 다시 확인하고, 화면을 떠나면 멈춥니다.
  useEffect(() => {
    const controller = new AbortController()
    let timer: ReturnType<typeof setTimeout> | undefined
    const load = async () => {
      try {
        const next = await fetchLeading(controller.signal)
        if (controller.signal.aborted) return
        setData(next)
        setError(null)
        const delay = pollDelay(next)
        if (delay !== null) timer = setTimeout(load, delay)
      } catch (e) {
        if (controller.signal.aborted) return
        setError(e instanceof Error ? e.message : '백엔드 API에 연결할 수 없습니다.')
      }
    }
    void load()
    return () => {
      controller.abort()
      clearTimeout(timer)
    }
  }, [version])

  const retry = () => {
    setError(null)
    setData(null)
    setVersion((v) => v + 1)
  }

  if (error && !data?.assessment) {
    return (
      <ErrorNotice
        title="선행 신호를 불러오지 못했습니다"
        message={`${error} — 백엔드가 실행 중인지 확인한 뒤 다시 시도해 주세요.`}
        onRetry={retry}
        className={PANEL}
      />
    )
  }
  if (data?.status === 'FAILED') {
    return (
      <ErrorNotice
        title="주가 자료를 받지 못했습니다"
        message="외부 서버가 응답하지 않아 보여 줄 결과가 없습니다. 1분쯤 뒤에 다시 시도해 주세요."
        onRetry={retry}
        className={PANEL}
      />
    )
  }
  if (!data?.assessment) {
    return (
      <div className="flex flex-col gap-4">
        <p role="status" className="text-muted-foreground text-sm">
          {data
            ? '15년치 주가를 받아 과거 성적을 계산하고 있습니다. 보통 10초쯤 걸립니다.'
            : '불러오는 중입니다.'}
        </p>
        <Skeleton className="h-36 w-full rounded-xl" />
        <Skeleton className="h-40 w-full rounded-xl" />
        <Skeleton className="h-96 w-full rounded-xl" />
      </div>
    )
  }

  const { assessment, validation } = data
  const verdict = verdictView(assessment.verdict, validation?.grade)
  const notice = collectionNotice(data)
  const primary = validation?.horizons.find((h) => h.primary)

  return (
    <>
      <section className="overflow-hidden rounded-xl border shadow-sm">
        <ConsoleRibbon
          eyebrow="선행 신호 · 대표 기업 주가 기준"
          headline={verdict.headline}
          badge={
            <>
              <Badge variant={verdict.variant}>{verdict.text}</Badge>
              <Badge
                variant="secondary"
                title="과거 자료에서 '악화' 신호 뒤에 시장 불안이 실제로 더 자주 커졌는지로 정합니다"
              >
                {gradeText(validation)}
              </Badge>
            </>
          }
          summary={primary && `'악화' 신호의 과거 성적: ${resultSentence(primary)}`}
          meta={`기준일 ${assessment.asOfDate} 종가 · ${formatKst(data.computedAt)} 계산${
            data.refreshing ? ' · 새로 계산하는 중' : ''
          }`}
        />
      </section>

      {(notice || error) && (
        <Alert variant="warning">
          <AlertTitle>{error ? '새 결과를 확인하지 못했습니다' : '일부 자료가 최신이 아닙니다'}</AlertTitle>
          <AlertDescription>{error ? '이전에 받은 결과를 보여 줍니다.' : notice}</AlertDescription>
        </Alert>
      )}

      <SignalCards assessment={assessment} />
      <CompanyTable sectors={data.sectors} asOfDate={assessment.asOfDate} />
      <ValidationCard validation={validation} />
    </>
  )
}

function Change({ value }: { value: number | null }) {
  if (value === null) return <span className="text-muted-foreground">-</span>
  return <DirectionalChange change={signed(value, '%')} />
}

function SignalCards({ assessment }: { assessment: LeadingAssessment }) {
  return (
    <section aria-label="판정 근거" className="flex flex-col gap-2">
      <ul className="grid grid-cols-1 gap-4 md:grid-cols-3">
        {assessment.signals.map((s) => {
          const state = STATE_VIEW[s.state]
          return (
            <li key={s.id} className="bg-card flex flex-col gap-2 rounded-xl border p-4 shadow-xs">
              <div className="flex items-center justify-between gap-2">
                <h3 className="text-sm font-bold">{s.name}</h3>
                <Badge variant={state.variant}>{state.text}</Badge>
              </div>
              <p className="text-xl font-extrabold tabular-nums">
                {s.id === 'BREADTH' ? (
                  percent(s.value)
                ) : (
                  <Change value={s.value} />
                )}
              </p>
              <p className="text-muted-foreground text-xs">{s.question}</p>
              <p className="text-muted-foreground mt-auto text-xs tabular-nums">
                {s.rule} · 자료 {s.valid}/{s.total}개
              </p>
            </li>
          )
        })}
      </ul>
      <p className="text-muted-foreground text-xs">
        {assessment.rule}. 하나라도 계산할 수 없으면 판정을 보류합니다.
      </p>
    </section>
  )
}

function CompanyTable({ sectors, asOfDate }: { sectors: LeadingSector[]; asOfDate: string }) {
  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-base">분야별 대표 기업</CardTitle>
        <CardDescription>
          배당과 분할을 반영한 주가의 등락과, 최근 200거래일 평균보다 위인지 아래인지
        </CardDescription>
      </CardHeader>
      <CardContent className="px-3 sm:px-5">
        <div className="overflow-x-auto">
          <table className="w-full border-collapse text-sm">
          <thead>
            <tr className="text-muted-foreground border-b text-xs">
              <th scope="col" className="px-1 py-2 text-left font-medium sm:px-2">
                기업
              </th>
              <th scope="col" className="px-1 py-2 text-right font-medium sm:px-2">
                1개월
              </th>
              <th scope="col" className="px-1 py-2 text-right font-medium sm:px-2">
                3개월
              </th>
              <th scope="col" className="px-1 py-2 text-right font-medium sm:px-2">
                200일 평균
              </th>
            </tr>
          </thead>
          {sectors.map((sector) => (
            <tbody key={sector.name}>
              <tr className="bg-muted/60 border-b">
                <th scope="rowgroup" colSpan={4} className="px-1 py-1.5 text-left text-xs sm:px-2">
                  {sector.name}
                  <span className="text-muted-foreground font-normal tabular-nums">
                    {' '}
                    · 평균 위 {percent(sector.aboveAveragePct)}
                  </span>
                </th>
              </tr>
              {sector.companies.map((company) => (
                <CompanyRow key={company.symbol} company={company} asOfDate={asOfDate} />
              ))}
            </tbody>
          ))}
          </table>
        </div>
      </CardContent>
    </Card>
  )
}

function CompanyRow({ company, asOfDate }: { company: LeadingCompany; asOfDate: string }) {
  const { aboveAverage } = company
  const cell = 'px-1 py-2 text-right text-[13px] whitespace-nowrap tabular-nums sm:px-2'
  return (
    <tr className="border-b last:border-none">
      <th scope="row" className="px-1 py-2 text-left font-normal sm:px-2">
        <span className="text-[13px] font-semibold">{company.name}</span>
        <span className="text-muted-foreground block text-[11px]">
          {company.country}
          {company.asOfDate === null
            ? ' · 미수집'
            : company.asOfDate !== asOfDate && ` · ${company.asOfDate} 종가`}
        </span>
      </th>
      <td className={cell}>
        <Change value={company.change1MPct} />
      </td>
      <td className={cell}>
        <Change value={company.change3MPct} />
      </td>
      <td className={cell}>
        {aboveAverage === null ? (
          <span className="text-muted-foreground">-</span>
        ) : (
          <>
            {aboveAverage ? '위' : '아래'}
            <span className="text-muted-foreground block text-[11px]">
              {signed(company.averageGapPct, '%')}
            </span>
          </>
        )}
      </td>
    </tr>
  )
}

function ValidationCard({ validation }: { validation: LeadingValidation | null }) {
  if (!validation) {
    return (
      <Alert>
        <AlertTitle>과거 검증 결과가 없습니다</AlertTitle>
        <AlertDescription>
          VIX 자료를 받지 못했거나 기간이 짧아 계산하지 못했습니다. 위 판정은 참고로만 봐 주세요.
        </AlertDescription>
      </Alert>
    )
  }
  const { horizons, alternativeName, gradeReasons } = validation
  const primary = horizons.find((h) => h.primary) ?? horizons[0]
  return (
    <Card>
      <CardHeader>
        <div className="flex flex-wrap items-center gap-2">
          <CardTitle className="text-base">&lsquo;악화&rsquo; 신호의 과거 성적</CardTitle>
          <Badge variant={validation.grade === 'VERIFIED' ? 'positive' : 'secondary'}>
            {validation.grade === 'VERIFIED' ? '검증됨' : '참고용'}
          </Badge>
        </div>
        <CardDescription>
          시장 불안이 커짐 = {validation.stressRule}.
          {!validation.creditIncluded && ' 회사채 금리차 자료가 없어 VIX만으로 확인했습니다.'}
        </CardDescription>
      </CardHeader>
      <CardContent className="flex flex-col gap-5">
        <div className="flex flex-col gap-1 text-sm">
          <p className="font-semibold">{resultSentence(primary)}</p>
          <p>{comparisonSentence(primary, alternativeName)}</p>
          {gradeReasons.length > 0 && (
            <ul aria-label="참고용인 이유" className="text-muted-foreground list-disc pl-5 text-[13px]">
              {gradeReasons.map((reason) => (
                <li key={reason}>{reason}</li>
              ))}
            </ul>
          )}
        </div>
        <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
          {horizons.map((h) => (
            <HorizonTable key={h.days} horizon={h} />
          ))}
        </div>
        <ul className="text-muted-foreground list-disc space-y-0.5 pl-5 text-xs">
          <li>단순 기준은 &lsquo;{alternativeName}&rsquo;입니다. 같은 날짜와 방법으로 계산했습니다.</li>
          <li>
            하루하루의 결과는 기간이 서로 겹쳐 따로 센 표본이 아닙니다. 그래서 한 달 안에 이어진 신호를
            한 번으로 묶어 세고, 95% 구간도 겹침을 고려해 구했습니다.
          </li>
          <li>
            지금 잘 알려진 기업을 골라 과거를 본 결과라 실제보다 좋게 나왔을 수 있습니다(생존 편향).
          </li>
          <li>
            &lsquo;개선&rsquo; 판정은 검증하지 않았습니다. 과거 성적이 앞날을 보장하지 않으며 투자 권유가
            아닙니다.
          </li>
        </ul>
      </CardContent>
    </Card>
  )
}

const SCORE_ROWS: { label: string; value: (score: LeadingScore) => string }[] = [
  { label: '신호 뒤 불안이 커진 비율', value: (s) => percent(s.hitPct) },
  { label: '평소와의 차이', value: (s) => signed(s.lift.value, '%p', 0) },
  { label: '차이의 95% 구간', value: (s) => intervalText(s.lift) },
  { label: '신호가 켜진 횟수 중 맞은 횟수', value: episodeText },
  { label: '신호가 켜져 있던 날', value: (s) => `${s.signalDays.toLocaleString('ko-KR')}일` },
  { label: '불안이 커지기 전 신호가 없던 비율', value: (s) => percent(s.missedPct) },
  { label: '전반부의 차이', value: (s) => signed(s.firstHalf.lift, '%p', 0) },
  { label: '후반부의 차이', value: (s) => signed(s.secondHalf.lift, '%p', 0) },
]

function HorizonTable({ horizon }: { horizon: LeadingHorizon }) {
  const { signal, alternative } = horizon
  const cell = 'py-1.5 pl-2 text-right align-top tabular-nums'
  return (
    <table className="w-full border-collapse text-[13px]">
      <caption className="pb-2 text-left">
        <span className="text-sm font-bold">{horizon.label} 안의 결과</span>
        {horizon.primary && (
          <span className="text-muted-foreground text-xs"> · 신뢰 등급을 정하는 기준</span>
        )}
        <span className="text-muted-foreground block text-xs tabular-nums">
          {yearMonth(horizon.from)}~{yearMonth(horizon.to)} ·{' '}
          {horizon.evaluatedDays.toLocaleString('ko-KR')}거래일 · 평소 비율{' '}
          {percent(horizon.baselinePct)}
        </span>
      </caption>
      <thead>
        <tr className="text-muted-foreground border-b text-xs">
          <td />
          <th scope="col" className={`${cell} font-medium`}>
            대표 기업
          </th>
          <th scope="col" className={`${cell} font-medium`}>
            단순 기준
          </th>
        </tr>
      </thead>
      <tbody>
        {SCORE_ROWS.map((row) => (
          <tr key={row.label} className="border-b last:border-none">
            <th scope="row" className="text-muted-foreground py-1.5 text-left text-xs font-normal">
              {row.label}
            </th>
            <td className={`${cell} font-semibold`}>{row.value(signal)}</td>
            <td className={cell}>{row.value(alternative)}</td>
          </tr>
        ))}
        <tr className="border-t">
          <th scope="row" className="text-muted-foreground py-1.5 text-left text-xs font-normal">
            대표 기업 - 단순 기준
          </th>
          <td colSpan={2} className={cell}>
            {signed(horizon.advantage.value, '%p', 0)} (95% 구간 {intervalText(horizon.advantage)})
          </td>
        </tr>
      </tbody>
    </table>
  )
}
