import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { Activity, AlertTriangle, RefreshCw, ShieldCheck } from 'lucide-react'
import {
  Area, AreaChart, Bar, BarChart, CartesianGrid, Legend, ResponsiveContainer,
  Tooltip, XAxis, YAxis,
} from 'recharts'
import { api, ApiRequestError, type AiAnalyticsReport, type AiUsageEventPage, type CloudProviderInfo } from './api'
import { availableAiCurrencies, observedCostTotal } from './aiAnalyticsUi'

const colors = { input: '#8b7cff', output: '#42c7b7', cached: '#f4b45f', reasoning: '#5da7f5', billed: '#42c7b7', estimated: '#f4b45f' }
const number = (value: number | null | undefined) => new Intl.NumberFormat().format(value ?? 0)
const amount = (value: number | null, currency: string) => {
  if (value === null) return 'Unavailable'
  try { return new Intl.NumberFormat(undefined, { style: 'currency', currency, maximumFractionDigits: 4 }).format(value) }
  catch { return `${value.toFixed(4)} ${currency}` }
}
function defaultDate(daysAgo: number): string {
  const date = new Date()
  date.setUTCDate(date.getUTCDate() - daysAgo)
  return `${date.getUTCFullYear()}-${String(date.getUTCMonth() + 1).padStart(2, '0')}-${String(date.getUTCDate()).padStart(2, '0')}`
}
const dateTime = (value: string | null, timeZone: string) => value
  ? new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short', timeZone }).format(new Date(value))
  : 'Not reported'

export function AiAnalyticsDashboard({ token, onTokenChange }: { token: string; onTokenChange: (value: string) => void }) {
  const [draftToken, setDraftToken] = useState('')
  const [report, setReport] = useState<AiAnalyticsReport | null>(null)
  const [eventPage, setEventPage] = useState<AiUsageEventPage | null>(null)
  const [cloudProvider, setCloudProvider] = useState<CloudProviderInfo | null>(null)
  const [from, setFrom] = useState(defaultDate(364))
  const [to, setTo] = useState(defaultDate(0))
  const [timeZone, setTimeZone] = useState('UTC')
  const [currency, setCurrency] = useState('USD')
  const [providerFilter, setProviderFilter] = useState('')
  const [modelFilter, setModelFilter] = useState('')
  const [sourceFilter, setSourceFilter] = useState('')
  const [page, setPage] = useState(0)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [refreshKey, setRefreshKey] = useState(0)

  useEffect(() => {
    if (!token) {
      setReport(null)
      setEventPage(null)
      setCloudProvider(null)
      setError('')
      return
    }
    let current = true
    setLoading(true)
    setError('')
    Promise.all([
      api.aiAnalytics(token, from, to, timeZone),
      api.cloudProviders().catch(() => null),
    ]).then(([nextReport, provider]) => {
      if (!current) return
      setReport(nextReport)
      setCloudProvider(provider)
    }).catch(cause => {
      if (!current) return
      setReport(null)
      if (cause instanceof ApiRequestError && cause.code === 'AI_ANALYTICS_NOT_CONFIGURED') {
        setError('Read-only analytics access is not configured on the backend yet. Set AI_ANALYTICS_TOKEN_SHA256 there, then enter its matching token here.')
      } else if (cause instanceof ApiRequestError && cause.code === 'AI_ANALYTICS_UNAUTHORIZED') {
        setError('The read-only analytics token was rejected. Check the configured token and try again.')
      } else {
        setError(cause instanceof Error ? cause.message : 'Could not load AI analytics.')
      }
    }).finally(() => { if (current) setLoading(false) })
    return () => { current = false }
  }, [token, from, to, timeZone, refreshKey])

  useEffect(() => {
    if (!token || !report) {
      setEventPage(null)
      return
    }
    let current = true
    api.aiEvents(token, { from, to, timeZone, providerId: providerFilter || undefined,
      modelId: modelFilter || undefined, sourceId: sourceFilter || undefined, page, size: 25 })
      .then(result => { if (current) setEventPage(result) })
      .catch(cause => { if (current) setError(cause instanceof Error ? cause.message : 'Could not load usage events.') })
    return () => { current = false }
  }, [token, report, from, to, timeZone, providerFilter, modelFilter, sourceFilter, page])

  const currencies = useMemo(() => report ? availableAiCurrencies(report.costs, report.subscriptionFees) : [], [report])
  useEffect(() => {
    if (currencies.length && !currencies.includes(currency)) setCurrency(currencies[0])
  }, [currencies, currency])

  const selectedEstimated = report ? observedCostTotal(report.costs, 'ESTIMATED', currency) : null
  const selectedBilled = report ? observedCostTotal(report.costs, 'PROVIDER_BILLED', currency) : null
  const costChart = useMemo(() => {
    if (!report) return []
    const grouped = new Map<string, { provider: string; estimated: number; billed: number }>()
    for (const cost of report.costs.filter(row => row.currency === currency)) {
      const row = grouped.get(cost.providerId) ?? { provider: cost.providerId, estimated: 0, billed: 0 }
      if (cost.kind === 'ESTIMATED') row.estimated += cost.amount
      else row.billed += cost.amount
      grouped.set(cost.providerId, row)
    }
    return [...grouped.values()]
  }, [report, currency])

  const subscriptionTotal = report?.subscriptionFees.find(row => row.currency === currency)?.observedAmount ?? null
  const subscriptionRows = report?.recentSubscriptionFees.filter(row => row.currency === currency) ?? []
  const modelOptions = report?.models.map(model => model.key).filter(Boolean) ?? []

  function connect(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const value = draftToken.trim()
    if (value.length < 32) {
      setError('The read-only analytics token must be at least 32 characters.')
      return
    }
    setError('')
    setPage(0)
    onTokenChange(value)
  }

  function disconnect() {
    onTokenChange('')
    setDraftToken('')
  }

  return <>
    <header className="aiHeader"><div><div className="eyebrow">MODEL USAGE GOVERNANCE</div><h1>AI analytics</h1><p className="muted">Provider-reported usage, recorded costs, and source health for the selected workspace.</p></div>
      {token && <div className="headerActions"><span className="pill"><ShieldCheck size={13}/> Read-only connection</span><button className="refresh" type="button" onClick={disconnect}>Disconnect</button><button className="refresh" type="button" onClick={() => { setPage(0); setRefreshKey(value => value + 1) }} disabled={loading}><RefreshCw size={16}/>{loading ? 'Refreshing' : 'Refresh'}</button></div>}
    </header>

    {!token && <section className="panel aiConnect"><div className="panelHead"><div><h2>Connect to AI analytics</h2><p>This read-only token is separate from collector ingestion credentials.</p></div><ShieldCheck size={19}/></div>
      <form className="aiTokenForm" onSubmit={connect}>
        <label>Read-only analytics token<input type="password" autoComplete="off" value={draftToken} onChange={event => setDraftToken(event.target.value)} minLength={32} required aria-describedby="ai-token-note"/></label>
        <button className="refresh" type="submit">Connect</button>
      </form>
      <p id="ai-token-note" className="aiNote">The token stays in memory for this browser session and is not saved in local storage. Configure its SHA-256 digest as AI_ANALYTICS_TOKEN_SHA256 on the backend.</p>
    </section>}

    {error && <div className="error" role="alert"><AlertTriangle size={18}/>{error}</div>}
    {token && <>
      <section className="panel aiFilters">
        <div className="aiDateFilters">
          <label>From<input type="date" value={from} max={to} onChange={event => { setFrom(event.target.value); setPage(0) }}/></label>
          <label>To<input type="date" value={to} min={from} onChange={event => { setTo(event.target.value); setPage(0) }}/></label>
          <label>Time zone<select value={timeZone} onChange={event => { setTimeZone(event.target.value); setPage(0) }}><option value="UTC">UTC</option><option value="America/Los_Angeles">America/Los_Angeles</option><option value="America/New_York">America/New_York</option><option value="Europe/London">Europe/London</option><option value="Asia/Kolkata">Asia/Kolkata</option><option value="Asia/Tokyo">Asia/Tokyo</option></select></label>
          <label>Cost currency<select value={currency} onChange={event => setCurrency(event.target.value)} disabled={!currencies.length}><option value="USD">USD</option>{currencies.filter(code => code !== 'USD').map(code => <option key={code} value={code}>{code}</option>)}</select></label>
        </div>
        {report && <small>Usage is grouped by event time; costs and subscription observations are grouped by observation time. Date bounds include both selected days in {report.timeZone}.</small>}
      </section>

      {loading && !report && <div className="infoState" role="status">Loading AI analytics…</div>}
      {report && <>
        <section className="stats aiStats">
          <AiStat label="Input + output tokens" value={number(report.summary.totalTokens)} note="Cached and reasoning counts are detail categories and may overlap."/>
          <AiStat label="Estimated cost" value={amount(selectedEstimated, currency)} note={selectedEstimated === null ? `No ${currency} estimate observations in this period.` : 'Kept separate from provider-billed amounts.'}/>
          <AiStat label="Provider-billed cost" value={amount(selectedBilled, currency)} note={selectedBilled === null ? `No ${currency} billed observations in this period.` : 'Source-reported billed observations only.'}/>
          <AiStat label="Providers / models" value={`${number(report.summary.activeProviders)} / ${number(report.summary.activeModels)}`} note={`${number(report.summary.requestCount)} usage events received in this period.`}/>
        </section>

        <section className="grid2">
          <div className="panel"><div className="panelHead"><div><h2>Daily token usage</h2><p>Input and output are the additive total; other categories may overlap.</p></div><span className="pill">{report.timeZone}</span></div>
            {report.daily.length ? <div className="chart"><ResponsiveContainer width="100%" height="100%"><AreaChart data={report.daily}><CartesianGrid strokeDasharray="3 3" stroke="#252c40"/><XAxis dataKey="period" stroke="#7f8aa3" minTickGap={28}/><YAxis stroke="#7f8aa3"/><Tooltip formatter={(value: unknown) => number(Number(value))}/><Legend/><Area type="monotone" dataKey="inputTokens" name="Input" stroke={colors.input} fill={`${colors.input}33`}/><Area type="monotone" dataKey="outputTokens" name="Output" stroke={colors.output} fill={`${colors.output}33`}/></AreaChart></ResponsiveContainer></div> : <div className="empty">No usage events in this date range.</div>}
            <div className="tokenBreakdown"><span>Input <b>{number(report.summary.inputTokens)}</b></span><span>Output <b>{number(report.summary.outputTokens)}</b></span><span>Cached input <b>{number(report.summary.cachedInputTokens)}</b></span><span>Cache creation <b>{number(report.summary.cacheCreationTokens)}</b></span><span>Reasoning <b>{number(report.summary.reasoningTokens)}</b></span></div>
          </div>
          <div className="panel"><div className="panelHead"><div><h2>Monthly usage</h2><p>Aggregated in the selected time zone.</p></div></div>
            {report.monthly.length ? <div className="chart"><ResponsiveContainer width="100%" height="100%"><AreaChart data={report.monthly}><CartesianGrid strokeDasharray="3 3" stroke="#252c40"/><XAxis dataKey="period" stroke="#7f8aa3" minTickGap={28}/><YAxis stroke="#7f8aa3"/><Tooltip formatter={(value: unknown) => number(Number(value))}/><Area type="monotone" dataKey="totalTokens" name="Input + output" stroke={colors.reasoning} fill={`${colors.reasoning}33`}/></AreaChart></ResponsiveContainer></div> : <div className="empty">No monthly usage observations yet.</div>}
          </div>
        </section>

        <section className="grid2">
          <DimensionChart title="Usage by provider" rows={report.providers.map(row => ({ key: row.key, totalTokens: row.totalTokens }))}/>
          <DimensionChart title="Usage by model" rows={report.models.map(row => ({ key: row.key, totalTokens: row.totalTokens }))}/>
        </section>

        <section className="grid2">
          <div className="panel"><div className="panelHead"><div><h2>Observed AI costs</h2><p>{currency} only; no cross-currency totals or inferred prices.</p></div></div>
            {costChart.length ? <div className="chart"><ResponsiveContainer width="100%" height="100%"><BarChart data={costChart} layout="vertical" margin={{ left: 20 }}><CartesianGrid strokeDasharray="3 3" stroke="#252c40"/><XAxis type="number" stroke="#7f8aa3"/><YAxis type="category" dataKey="provider" stroke="#7f8aa3" width={90}/><Tooltip formatter={(value: unknown) => amount(Number(value), currency)}/><Legend/><Bar dataKey="estimated" name="Estimated" fill={colors.estimated} radius={[0, 4, 4, 0]}/><Bar dataKey="billed" name="Provider billed" fill={colors.billed} radius={[0, 4, 4, 0]}/></BarChart></ResponsiveContainer></div> : <div className="empty">Cost unavailable: no cost observations exist for {currency} in this period.</div>}
          </div>
          <div className="panel"><div className="panelHead"><div><h2>Subscription observations</h2><p>Reported separately from request costs.</p></div><b>{amount(subscriptionTotal, currency)}</b></div>
            {subscriptionRows.length ? subscriptionRows.map((fee, index) => <div className="aiObservation" key={`${fee.providerId}-${fee.planId}-${fee.observedAt}-${index}`}><div><b>{fee.providerId} · {fee.planName}</b><small>{fee.billingPeriod} · {fee.provenance.replace('_', ' ').toLowerCase()}</small></div><strong>{amount(fee.amount, fee.currency)}</strong></div>) : <div className="empty">No {currency} subscription fee observations for this period.</div>}
            <p className="aiNote">API-equivalent subscription comparisons are unavailable unless fee periods and comparable source-backed pricing overlap. No savings estimate is inferred.</p>
          </div>
        </section>

        <section className="grid2">
          <div className="panel"><div className="panelHead"><div><h2>Allowance observations</h2><p>Source assertions; no provider quota is inferred.</p></div></div>
            {report.recentAllowances.length ? report.recentAllowances.map((item, index) => <div className="aiObservation" key={`${item.providerId}-${item.windowKind}-${item.observedAt}-${index}`}><div><b>{item.providerId} · {item.windowKind}</b><small>{item.usedValue === null ? 'Used amount unavailable' : `${number(item.usedValue)} ${item.unit} used`}{item.limitValue === null ? '' : ` / ${number(item.limitValue)} ${item.unit}`} · {item.provenance.replace('_', ' ').toLowerCase()}</small></div><span>{item.resetsAt ? `Resets ${dateTime(item.resetsAt, report.timeZone)}` : 'Reset not reported'}</span></div>) : <div className="empty">No allowance observations in this period.</div>}
          </div>
          <div className="panel"><div className="panelHead"><div><h2>Provider and collector receipts</h2><p>Backend receipt status does not prove provider authentication or collector process health.</p></div></div>
            <ReceiptRow name="Claude Code" provider="anthropic" sourceId="claude-code-otel" sources={report.sources} timeZone={report.timeZone}/>
            <ReceiptRow name="Gemini CLI" provider="google" sourceId="gemini-cli-otel" sources={report.sources} timeZone={report.timeZone}/>
            <div className="aiObservation"><div><b>AWS cloud billing</b><small>{cloudProvider?.displayName ?? 'Provider status unavailable'}</small></div><span>{cloudProvider?.status ?? 'Unavailable'}</span></div>
          </div>
        </section>

        <section className="panel aiEvents"><div className="panelHead"><div><h2>Usage event explorer</h2><p>{eventPage ? `${number(eventPage.totalElements)} events · page ${eventPage.number + 1} of ${Math.max(1, eventPage.totalPages)}` : 'Filtered usage events and associated cost observations.'}</p></div><Activity size={19}/></div>
          <div className="aiEventFilters">
            <label>Provider<select value={providerFilter} onChange={event => { setProviderFilter(event.target.value); setPage(0) }}><option value="">All providers</option>{report.providers.map(row => <option key={row.key} value={row.key}>{row.key}</option>)}</select></label>
            <label>Model<select value={modelFilter} onChange={event => { setModelFilter(event.target.value); setPage(0) }}><option value="">All models</option>{modelOptions.map(model => <option key={model} value={model}>{model}</option>)}</select></label>
            <label>Source<select value={sourceFilter} onChange={event => { setSourceFilter(event.target.value); setPage(0) }}><option value="">All sources</option>{[...new Set(report.sources.map(row => row.sourceId))].map(source => <option key={source} value={source}>{source}</option>)}</select></label>
          </div>
          {eventPage?.content.length ? <div className="tableWrap"><table><thead><tr><th>Time ({report.timeZone})</th><th>Provider / model</th><th>Source</th><th>Input</th><th>Output</th><th>Cached</th><th>Reasoning</th><th>Cost observations</th></tr></thead><tbody>{eventPage.content.map(event => <tr key={event.id}><td>{dateTime(event.occurredAt, report.timeZone)}</td><td>{event.providerId}<small className="cellSub">{event.modelId ?? 'Model unavailable'}</small></td><td>{event.sourceId}</td><td>{number(event.inputTokens)}</td><td>{number(event.outputTokens)}</td><td>{event.cachedInputTokens === null ? '—' : number(event.cachedInputTokens)}</td><td>{event.reasoningTokens === null ? '—' : number(event.reasoningTokens)}</td><td>{event.costs.length ? event.costs.map((cost, index) => <small className="costLabel" key={`${cost.kind}-${cost.currency}-${index}`}>{cost.kind === 'ESTIMATED' ? 'Estimated' : 'Provider billed'} · {amount(cost.amount, cost.currency)}</small>) : <span className="unavailable">Unavailable</span>}</td></tr>)}</tbody></table></div> : <div className="empty">No usage events match these filters.</div>}
          <div className="aiPager"><button className="secondaryButton" type="button" onClick={() => setPage(value => Math.max(0, value - 1))} disabled={!eventPage || eventPage.first}>Previous</button><button className="secondaryButton" type="button" onClick={() => setPage(value => value + 1)} disabled={!eventPage?.hasNext}>Next</button></div>
        </section>
      </>}
    </>}
  </>
}

function AiStat({ label, value, note }: { label: string; value: string; note: string }) {
  return <div className="stat"><div className="statTop"><span>{label}</span><i><Activity size={16}/></i></div><strong>{value}</strong><small>{note}</small></div>
}

function DimensionChart({ title, rows }: { title: string; rows: { key: string; totalTokens: number }[] }) {
  return <div className="panel"><div className="panelHead"><div><h2>{title}</h2><p>Input plus output token totals.</p></div></div>
    {rows.length ? <div className="chart"><ResponsiveContainer width="100%" height="100%"><BarChart data={rows} layout="vertical" margin={{ left: 16 }}><CartesianGrid strokeDasharray="3 3" stroke="#252c40"/><XAxis type="number" stroke="#7f8aa3"/><YAxis type="category" dataKey="key" stroke="#7f8aa3" width={120}/><Tooltip formatter={(value: unknown) => number(Number(value))}/><Bar dataKey="totalTokens" name="Input + output" fill={colors.input} radius={[0, 4, 4, 0]}/></BarChart></ResponsiveContainer></div> : <div className="empty">No usage data available.</div>}
  </div>
}

function ReceiptRow({ name, provider, sourceId, sources, timeZone }: { name: string; provider: string; sourceId: string; sources: AiAnalyticsReport['sources']; timeZone: string }) {
  const source = sources.find(row => row.providerId === provider && row.sourceId === sourceId)
  return <div className="aiObservation"><div><b>{name}</b><small>{source ? `Last accepted batch ${dateTime(source.lastSuccessfulBatchAt, timeZone)}` : 'No accepted backend batch yet'}</small></div><span>{source?.connectionStatus ?? 'No receipt'}</span></div>
}
