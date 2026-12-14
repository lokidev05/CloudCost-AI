import { useEffect, useState, type FormEvent, type ChangeEvent } from 'react'
import { Activity, AlertTriangle, ArrowDownToLine, Cloud, DollarSign, Gauge, Lightbulb, RefreshCw, ShieldCheck, Upload, Wallet } from 'lucide-react'
import { Area, AreaChart, CartesianGrid, Pie, PieChart, Cell, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { api, ApiRequestError, type Anomaly, type BillingRecord, type Budget, type Forecast, type Insight, type MonthlySpend, type Overview, type ServiceSpend, type CloudEnvelope, type CloudOverview, type CloudPoint, type CloudDimension, type CloudInsight, type CloudProviderInfo } from './api'
import { canDisplayCloudCosts, isAwsProvider, isDemoProvider, providerStatusLabel, safeCloudErrorMessage, shouldShowAwsSetup } from './cloudProviderUi'
import { AiAnalyticsDashboard } from './AiAnalyticsDashboard'

const COLORS = ['#8b7cff', '#42c7b7', '#f4b45f', '#ef718b', '#5da7f5']
const money = (amount: number, currency = 'USD') => {
  try { return new Intl.NumberFormat('en-US', { style: 'currency', currency, maximumFractionDigits: 2 }).format(amount || 0) }
  catch { return `${(amount || 0).toFixed(2)} ${currency}` }
}

export default function App() {
  const [page, setPage] = useState<'cloud' | 'ai'>('cloud')
  const [aiAnalyticsToken, setAiAnalyticsToken] = useState('')
  const [overview, setOverview] = useState<Overview | null>(null)
  const [currencies, setCurrencies] = useState<string[]>([])
  const [currency, setCurrency] = useState('USD')
  const [monthly, setMonthly] = useState<MonthlySpend[]>([])
  const [services, setServices] = useState<ServiceSpend[]>([])
  const [anomalies, setAnomalies] = useState<Anomaly[]>([])
  const [forecast, setForecast] = useState<Forecast | null>(null)
  const [insights, setInsights] = useState<Insight[]>([])
  const [budgets, setBudgets] = useState<Budget[]>([])
  const [records, setRecords] = useState<BillingRecord[]>([])
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [uploading, setUploading] = useState(false)
  const [uploadMessage, setUploadMessage] = useState('')
  const [budgetBusy, setBudgetBusy] = useState(false)
  const [budgetName, setBudgetName] = useState('Monthly cloud budget')
  const [budgetLimit, setBudgetLimit] = useState('500')
  const [editingBudget, setEditingBudget] = useState<number | null>(null)
  const [cloudOverview, setCloudOverview] = useState<CloudEnvelope<CloudOverview> | null>(null)
  const [cloudMonthly, setCloudMonthly] = useState<CloudEnvelope<CloudPoint[]> | null>(null)
  const [cloudDaily, setCloudDaily] = useState<CloudEnvelope<CloudPoint[]> | null>(null)
  const [cloudServices, setCloudServices] = useState<CloudEnvelope<CloudDimension[]> | null>(null)
  const [cloudRegions, setCloudRegions] = useState<CloudEnvelope<CloudDimension[]> | null>(null)
  const [cloudInsights, setCloudInsights] = useState<CloudEnvelope<CloudInsight[]> | null>(null)
  const [cloudProvider, setCloudProvider] = useState<CloudProviderInfo | null>(null)
  const [cloudError, setCloudError] = useState('')
  const awsMode = isAwsProvider(cloudProvider)
  const demoMode = isDemoProvider(cloudProvider)
  const cloudDataAvailable = canDisplayCloudCosts(cloudProvider)

  async function load(requestedCurrency?: string, verifyAws = false) {
    setBusy(true)
    setError('')
    try {
      const providerInfo = await api.cloudProviders()
      setCloudProvider(providerInfo)
      const awsMode = providerInfo.activeProvider === 'aws'
      if (awsMode) {
        const actualCurrency = providerInfo.reportedCurrency
        const chosen = requestedCurrency || actualCurrency || currency || 'USD'
        setCurrencies(actualCurrency ? [actualCurrency] : [chosen])
        setCurrency(chosen)
        setOverview(null); setMonthly([]); setServices([]); setAnomalies([]); setForecast(null); setInsights([]); setRecords([])
        const budgetsData = await api.budgets()
        setBudgets(budgetsData)
        setCloudError('')
        if (!verifyAws && providerInfo.status === 'AWS_AUTHENTICATION_REQUIRED') {
          setCloudOverview(null); setCloudMonthly(null); setCloudServices(null); setCloudRegions(null); setCloudDaily(null); setCloudInsights(null)
          setCloudError('AWS credentials have not been validated. Configure an AWS CLI profile or workload role, then test access.')
          return
        }
        try {
          const [overviewData, monthlyData, serviceData, regionData, dailyData, insightData] = await Promise.all([
            api.cloudOverview(chosen), api.cloudMonthly(chosen), api.cloudServices(chosen),
            api.cloudRegions(chosen), api.cloudDaily(chosen), api.cloudInsights(chosen),
          ])
          setCloudOverview(overviewData); setCloudMonthly(monthlyData); setCloudServices(serviceData)
          setCloudRegions(regionData); setCloudDaily(dailyData); setCloudInsights(insightData)
        } catch (cause) {
          setCloudOverview(null); setCloudMonthly(null); setCloudServices(null); setCloudRegions(null); setCloudDaily(null); setCloudInsights(null)
          setCloudError(safeCloudErrorMessage(cause))
          if (cause instanceof ApiRequestError && cause.actualCurrency) {
            setCurrencies([cause.actualCurrency]); setCurrency(cause.actualCurrency)
          }
          const refreshedStatus = await api.cloudProviders().catch(() => providerInfo)
          setCloudProvider(refreshedStatus)
          if (refreshedStatus.reportedCurrency) setCurrencies([refreshedStatus.reportedCurrency])
        }
        return
      }

      setCloudError('')
      const available = await api.currencies()
      setCurrencies(available)
      const chosen = requestedCurrency && available.includes(requestedCurrency)
        ? requestedCurrency
        : available.includes(currency) ? currency : available.includes('USD') ? 'USD' : available[0] || 'USD'
      setCurrency(chosen)
      const [nextOverview, nextMonthly, nextServices, nextAnomalies, nextForecast, nextInsights, nextBudgets, nextRecords,
        cloudOverviewData, cloudMonthlyData, cloudServiceData, cloudRegionData, cloudDailyData, cloudInsightData] = await Promise.all([
        api.overview(chosen), api.monthly(chosen), api.services(chosen), api.anomalies(chosen),
        api.forecast(chosen), api.insights(chosen), api.budgets(), api.records(),
        api.cloudOverview(chosen), api.cloudMonthly(chosen), api.cloudServices(chosen),
        api.cloudRegions(chosen), api.cloudDaily(chosen), api.cloudInsights(chosen),
      ])
      setOverview(nextOverview)
      setMonthly(nextMonthly)
      setServices(nextServices)
      setAnomalies(nextAnomalies)
      setForecast(nextForecast)
      setInsights(nextInsights)
      setBudgets(nextBudgets)
      setRecords(nextRecords)
      setCloudOverview(cloudOverviewData)
      setCloudMonthly(cloudMonthlyData)
      setCloudServices(cloudServiceData)
      setCloudRegions(cloudRegionData)
      setCloudDaily(cloudDailyData)
      setCloudInsights(cloudInsightData)
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Could not load dashboard data.')
    } finally {
      setBusy(false)
    }
  }

  useEffect(() => { void load() }, [])

  async function upload(file: File) {
    setUploading(true)
    setUploadMessage('')
    try {
      const result = await api.upload(file)
      const detail = result.errors.length ? ` ${result.errors.join(' ')}` : ''
      const omitted = result.errorsTruncated ? ' Additional rejected rows are not shown.' : ''
      setUploadMessage(`${result.message} ${result.imported} imported, ${result.rejected} rejected.${detail}${omitted}`)
      if (result.imported > 0) await load(currency)
    } catch (cause) {
      setUploadMessage(cause instanceof Error ? cause.message : 'CSV upload failed.')
    } finally {
      setUploading(false)
    }
  }

  async function saveBudget(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setBudgetBusy(true)
    setError('')
    try {
      if (editingBudget === null) await api.createBudget(budgetName.trim(), Number(budgetLimit), currency)
      else await api.updateBudget(editingBudget, budgetName.trim(), Number(budgetLimit), currency)
      setEditingBudget(null)
      await load(currency)
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Could not save budget.')
    } finally {
      setBudgetBusy(false)
    }
  }

  async function deleteBudget(id: number) {
    setBudgetBusy(true)
    setError('')
    try {
      await api.deleteBudget(id)
      if (editingBudget === id) setEditingBudget(null)
      await load(currency)
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Could not delete budget.')
    } finally {
      setBudgetBusy(false)
    }
  }

  function editBudget(budget: Budget) {
    setEditingBudget(budget.id)
    setBudgetName(budget.name)
    setBudgetLimit(String(budget.monthlyLimit))
  }

  function onFileChange(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0]
    if (file) void upload(file)
    event.target.value = ''
  }

  return <div className="shell">
    <aside className="sidebar">
      <div className="brand"><div className="brandIcon"><Cloud size={22}/></div><div><b>CloudCost</b><small>AI COST INTELLIGENCE</small></div></div>
      <div className="navLabel">WORKSPACE</div>
      <a className={`nav ${page === 'cloud' ? 'active' : ''}`} href="#overview" onClick={() => setPage('cloud')}><Gauge size={17}/> Overview</a>
      <a className="nav" href="#analytics" onClick={() => setPage('cloud')}><Activity size={17}/> Cost analytics</a>
      <a className="nav" href="#budgets" onClick={() => setPage('cloud')}><Wallet size={17}/> Budgets</a>
      <a className="nav" href="#insights" onClick={() => setPage('cloud')}><Lightbulb size={17}/> AI insights</a>
      <button className={`nav navButton ${page === 'ai' ? 'active' : ''}`} type="button" onClick={() => setPage('ai')}><Activity size={17}/> AI analytics</button>
      <div className="sideBottom"><ShieldCheck size={17}/><span>{awsMode ? 'AWS provider selected' : demoMode ? 'Demo environment' : 'Provider status'}<br/><small>{awsMode ? 'AWS Cost Explorer' : demoMode ? 'Synthetic billing data' : 'Loading'}</small></span></div>
    </aside>
    <main className="main" aria-busy={busy}>
      <nav className="mobileNav" aria-label="Dashboard pages">
        <button type="button" className={page === 'cloud' ? 'selected' : ''} onClick={() => setPage('cloud')}><Gauge size={15}/> Cloud overview</button>
        <button type="button" className={page === 'ai' ? 'selected' : ''} onClick={() => setPage('ai')}><Activity size={15}/> AI analytics</button>
      </nav>
      {page === 'ai' ? <AiAnalyticsDashboard token={aiAnalyticsToken} onTokenChange={setAiAnalyticsToken}/> : <>
      <header id="overview"><div><div className="eyebrow">CLOUD FINANCIAL OPERATIONS</div><h1>Overview</h1><p className="muted">Understand your cloud spend and find opportunities to optimise.</p></div>
        <div className="headerActions"><label className="currencyPicker">Currency<select value={currency} onChange={event => void load(event.target.value)} disabled={busy} aria-label="Display currency">
          {(currencies.length ? currencies : ['USD']).map(code => <option key={code} value={code}>{code}</option>)}
        </select></label><button className="refresh" onClick={() => void load(currency)} disabled={busy}><RefreshCw size={16}/>{busy ? 'Refreshing' : 'Refresh'}</button></div>
      </header>
      {error && <div className="error" role="alert"><AlertTriangle size={18}/>{error}</div>}
      {demoMode && <div className="demoNotice"><span className="dot"/> DEMO DATA <span>Figures are synthetic examples, not live provider charges.</span></div>}
      <section className="panel cloudPanel"><div className="panelHead"><div><h2>Cloud cost integration · {cloudProvider?.displayName || 'Loading provider'}</h2><p>{cloudProvider ? `${providerStatusLabel(cloudProvider)} · ${cloudProvider.message}` : providerStatusLabel(cloudProvider)}</p></div><span className="pill">{cloudProvider?.activeProvider?.toUpperCase() || '…'}</span></div>
        {shouldShowAwsSetup(cloudProvider) && <div className="awsSetup"><p>AWS mode never substitutes demo figures. Configure a read only AWS identity for the backend, then validate Cost Explorer access.</p><ol><li>Enable Cost Explorer in AWS Billing and Cost Management.</li><li>Grant <code>ce:GetCostAndUsage</code> to a restricted role or profile.</li><li>Set <code>BILLING_PROVIDER=aws</code> and optionally <code>AWS_PROFILE</code>.</li></ol><button className="refresh" onClick={() => void load(currency,true)} disabled={busy}>{busy ? 'Checking AWS access…' : 'Test AWS access'}</button></div>}
        {awsMode && cloudError && <div className="error" role="alert"><AlertTriangle size={18}/>{cloudError}</div>}
        {cloudProvider?.reportedCurrency && <p className="providerCurrency">AWS reported currency: <b>{cloudProvider.reportedCurrency}</b>. No currency conversion is applied.</p>}
        {cloudDataAvailable && <div className="cloudTotal"><span>Total cloud spend · {cloudOverview?.currency || currency}</span><b>{cloudOverview ? money(cloudOverview.data.totalSpend,cloudOverview.currency || currency) : '—'}</b><small>{cloudOverview?.data.percentageChange ?? 0}% month over month · current {money(cloudOverview?.data.currentMonthSpend ?? 0,cloudOverview?.currency || currency)}</small></div>}
      </section>
      {cloudDataAvailable && <>
      <section className="grid2">
        <div className="panel"><div className="panelHead"><div><h2>Cloud monthly trend</h2><p>Last 12 months from the active provider</p></div></div>{cloudMonthly?.data.length ? <div className="chart"><ResponsiveContainer width="100%" height="100%"><AreaChart data={cloudMonthly.data}><CartesianGrid strokeDasharray="3 3" stroke="#252c40"/><XAxis dataKey="month" stroke="#7f8aa3"/><YAxis stroke="#7f8aa3"/><Tooltip formatter={(value:unknown)=>money(Number(value),cloudMonthly.currency || currency)}/><Area type="monotone" dataKey="cost" stroke="#42c7b7" fill="#42c7b733"/></AreaChart></ResponsiveContainer></div>:<div className="empty">No cloud monthly data.</div>}</div>
        <div className="panel"><div className="panelHead"><div><h2>Cloud services</h2><p>Reconciles to cloud total</p></div></div>{cloudServices?.data.length ? <div className="legend">{cloudServices.data.map((row,index)=><div key={row.service}><i style={{background:COLORS[index%COLORS.length]}}/>{row.service}<b>{money(row.cost,cloudServices.currency || currency)}</b></div>)}</div>:<div className="empty">No cloud service data.</div>}</div>
      </section>
      <section className="grid2">
        <div className="panel"><div className="panelHead"><div><h2>Regional spend</h2><p>By AWS region</p></div></div>{cloudRegions?.data.length ? <div className="legend">{cloudRegions.data.map((row,index)=><div key={row.region}><i style={{background:COLORS[index%COLORS.length]}}/>{row.region}<b>{money(row.cost,cloudRegions.currency || currency)}</b></div>)}</div>:<div className="empty">No region data.</div>}</div>
        <div className="panel"><div className="panelHead"><div><h2>Daily cloud spend</h2><p>Last 30 days by active provider</p></div></div>{cloudDaily?.data.length ? <div className="chart"><ResponsiveContainer width="100%" height="100%"><AreaChart data={cloudDaily.data}><CartesianGrid strokeDasharray="3 3" stroke="#252c40"/><XAxis dataKey="date" stroke="#7f8aa3"/><YAxis stroke="#7f8aa3"/><Tooltip formatter={(value:unknown)=>money(Number(value),cloudDaily.currency || currency)}/><Area type="monotone" dataKey="cost" stroke="#f4b45f" fill="#f4b45f33"/></AreaChart></ResponsiveContainer></div>:<div className="empty">No daily data.</div>}</div>
      </section>
      <section className="panel"><div className="panelHead"><div><h2>Cloud cost insights</h2><p>{awsMode ? 'Service change signals and illustrative trend estimate' : 'Simulated anomaly signals and illustrative trend estimate'}</p></div></div>{cloudInsights?.data.length ? cloudInsights.data.map((item,index)=><div className="insight" key={`${item.type}-${index}`}><span className={item.type==='ANOMALY'?'warning':'info'}>{item.type==='ANOMALY'?'!':'i'}</span><div><b>{item.type==='ANOMALY'?`${item.service} spending anomaly`: `Forecast · ${item.nextMonth}`}</b><p>{item.type==='ANOMALY'?`Increased ${item.increasePercent}% month over month.`:`${money(item.predictedSpend ?? 0,cloudInsights.currency || currency)} · ${item.method}`}</p></div></div>):<div className="empty">No cloud insights yet.</div>}</section>
      </>}
      {demoMode && <>
      {busy && !overview && <div className="infoState" role="status">Loading dashboard data…</div>}
      <section className="stats">
        <Stat icon={<DollarSign/>} label="Current month spend" value={overview ? money(overview.currentMonthSpend, currency) : '—'} note="Calendar month in selected currency"/>
        <Stat icon={<Wallet/>} label="Previous month" value={overview ? money(overview.previousMonthSpend, currency) : '—'} note="For comparison"/>
        <Stat icon={<Activity/>} label="Month-over-month" value={overview ? `${overview.percentageChange}%` : '—'} note="Change vs previous month"/>
        <Stat icon={<Cloud/>} label="Billing records" value={overview?.recordCount.toString() ?? '—'} note="Rows in selected currency"/>
      </section>
      <section className="grid2" id="analytics">
        <div className="panel"><div className="panelHead"><div><h2>Spending trend</h2><p>Monthly cost over imported billing history</p></div><span className="pill">MONTHLY</span></div>
          {monthly.length ? <div className="chart"><ResponsiveContainer width="100%" height="100%"><AreaChart data={monthly}><defs><linearGradient id="fill" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stopColor="#8b7cff" stopOpacity={0.35}/><stop offset="95%" stopColor="#8b7cff" stopOpacity={0}/></linearGradient></defs><CartesianGrid strokeDasharray="3 3" stroke="#252c40"/><XAxis dataKey="month" stroke="#7f8aa3"/><YAxis stroke="#7f8aa3"/><Tooltip contentStyle={{background:'#151c2d',border:'1px solid #303951',borderRadius:10}}/><Area type="monotone" dataKey="cost" stroke="#9b8cff" strokeWidth={3} fill="url(#fill)"/></AreaChart></ResponsiveContainer></div>
            : <div className="empty">No monthly billing data for {currency} yet.</div>}
        </div>
        <div className="panel"><div className="panelHead"><div><h2>Cost by service</h2><p>Lifetime spend grouped by service</p></div></div>
          {services.length ? <><div className="chart"><ResponsiveContainer width="100%" height="100%"><PieChart><Pie data={services} dataKey="cost" nameKey="service" innerRadius={62} outerRadius={95} paddingAngle={4}>{services.map((service, index) => <Cell key={service.service} fill={COLORS[index % COLORS.length]}/>)}</Pie><Tooltip formatter={(value: unknown) => money(Number(value), currency)} contentStyle={{background:'#151c2d',border:'1px solid #303951',borderRadius:10}}/></PieChart></ResponsiveContainer></div>
            <div className="legend">{services.slice(0, 4).map((service, index) => <div key={service.service}><i style={{background:COLORS[index % COLORS.length]}}/>{service.service}<b>{money(service.cost,currency)}</b></div>)}</div></>
            : <div className="empty">No service spend for {currency} yet.</div>}
        </div>
      </section>
      <section className="grid2 lower">
        <div className="panel"><div className="panelHead"><div><h2>Cost signals</h2><p>Potential issues detected in recent billing periods</p></div><span className="count">{anomalies.length}</span></div>
          {anomalies.length === 0 ? <div className="empty">No anomalies detected in the available data.</div> : anomalies.map((anomaly, index) => <div className="signal" key={`${anomaly.service}-${index}`}><AlertTriangle size={18}/><div><b>{anomaly.service}</b><p>Spend increased {anomaly.increasePercent}% compared with the previous month.</p></div><strong>{anomaly.severity}</strong></div>)}
          <div className="forecast"><div><small>NEXT MONTH ESTIMATE</small><b>{forecast ? money(forecast.predictedSpend,currency) : '—'}</b><span>{forecast?.nextMonth || ''}{forecast ? ` · ${forecast.method}` : ''}</span></div><Activity size={24}/></div>
        </div>
        <div className="panel" id="insights"><div className="panelHead"><div><h2>AI cost insights</h2><p>Automated explanations and suggestions</p></div><Lightbulb size={19}/></div>
          {insights.length === 0 ? <div className="empty">No insights available for {currency} yet.</div> : insights.map((insight, index) => <div className="insight" key={`${insight.title}-${index}`}><span className={insight.type === 'WARNING' ? 'warning' : 'info'}>{insight.type === 'WARNING' ? '!' : 'i'}</span><div><b>{insight.title}</b><p>{insight.message}</p></div></div>)}
        </div>
      </section>
      </>}
      <section className="grid2 lower">
        <div className="panel"><div className="panelHead"><div><h2>Import billing data</h2><p>Upload a CSV using the documented column format</p></div><Upload size={19}/></div>
          <label className="upload"><ArrowDownToLine size={22}/><b>{uploading ? 'Importing CSV…' : 'Choose billing CSV'}</b><span>date, provider, service, region, usage, cost, currency</span><input type="file" accept=".csv,text/csv" onChange={onFileChange} disabled={uploading}/></label>
          {uploadMessage && <p className="uploadMsg" role="status">{uploadMessage}</p>}
        </div>
        <div className="panel" id="budgets"><div className="panelHead"><div><h2>Budgets</h2><p>Monthly spending limits</p></div><Wallet size={19}/></div>
          {budgets.length === 0 ? <div className="empty">No budgets yet. Add a monthly spending limit below.</div> : budgets.map(budget => <div className="budgetRow" key={budget.id}>
            <span>{budget.name} · {budget.currency}<b>{money(budget.monthlyLimit,budget.currency)}</b></span>
            <div className="rowActions"><button type="button" onClick={() => editBudget(budget)} disabled={budgetBusy}>Edit</button><button type="button" onClick={() => void deleteBudget(budget.id)} disabled={budgetBusy}>Delete</button></div>
          </div>)}
          <form className="budgetForm" onSubmit={event => void saveBudget(event)}>
            <input value={budgetName} onChange={event => setBudgetName(event.target.value)} aria-label="Budget name" maxLength={120} required/>
            <input type="number" min="0.01" step="0.01" value={budgetLimit} onChange={event => setBudgetLimit(event.target.value)} aria-label="Monthly budget" required/>
            <button type="submit" disabled={budgetBusy}>{budgetBusy ? 'Saving…' : editingBudget === null ? 'Add budget' : 'Save changes'}</button>
            {editingBudget !== null && <button type="button" className="secondaryButton" onClick={() => setEditingBudget(null)}>Cancel</button>}
          </form>
        </div>
      </section>
      {demoMode && <section className="panel records"><div className="panelHead"><div><h2>Recent billing records</h2><p>Latest 100 imported rows</p></div></div>
        {records.length === 0 ? <div className="empty">No billing records are available. Import a CSV to get started.</div> : <div className="tableWrap"><table><thead><tr><th>Date</th><th>Provider</th><th>Service</th><th>Region</th><th>Usage</th><th>Cost</th></tr></thead><tbody>{records.slice(0,10).map(record => <tr key={record.id}><td>{record.date}</td><td>{record.provider}</td><td>{record.service}</td><td>{record.region}</td><td>{record.usageAmount}</td><td>{money(record.cost,record.currency)}</td></tr>)}</tbody></table></div>}
      </section>}
      <footer>CloudCost AI · Portfolio MVP · {awsMode ? 'AWS provider mode' : 'Synthetic demo data'}</footer>
      </>}
    </main>
  </div>
}

function Stat({ icon, label, value, note }: { icon: React.ReactNode; label: string; value: string; note: string }) {
  return <div className="stat"><div className="statTop"><span>{label}</span><i>{icon}</i></div><strong>{value}</strong><small>{note}</small></div>
}
