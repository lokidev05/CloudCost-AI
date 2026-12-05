import { useEffect, useState } from 'react'
import { Activity, AlertTriangle, ArrowDownToLine, Cloud, DollarSign, Gauge, Lightbulb, RefreshCw, ShieldCheck, Upload, Wallet } from 'lucide-react'
import { Area, AreaChart, CartesianGrid, Pie, PieChart, Cell, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { api } from './api'

type Overview = { currentMonthSpend:number; previousMonthSpend:number; percentageChange:number; recordCount:number; currency:string }
const money = (n:number,currency='USD') => {
  try { return new Intl.NumberFormat('en-US',{style:'currency',currency,maximumFractionDigits:2}).format(n || 0) }
  catch { return `${(n || 0).toFixed(2)} ${currency}` }
}
export default function App() {
  const [overview,setOverview]=useState<Overview|null>(null)
  const [currencies,setCurrencies]=useState<string[]>([])
  const [currency,setCurrency]=useState('USD')
  const [monthly,setMonthly]=useState<any[]>([])
  const [services,setServices]=useState<any[]>([])
  const [anomalies,setAnomalies]=useState<any[]>([])
  const [forecast,setForecast]=useState<any|null>(null)
  const [insights,setInsights]=useState<any[]>([])
  const [budgets,setBudgets]=useState<any[]>([])
  const [records,setRecords]=useState<any[]>([])
  const [error,setError]=useState('')
  const [busy,setBusy]=useState(false)
  const [uploadMessage,setUploadMessage]=useState('')
  const [budgetName,setBudgetName]=useState('Monthly cloud budget')
  const [budgetLimit,setBudgetLimit]=useState('500')

  async function load(requestedCurrency?:string) {
    setBusy(true); setError('')
    try {
      const available=await api.currencies()
      setCurrencies(available)
      const chosen=requestedCurrency&&available.includes(requestedCurrency)?requestedCurrency:available.includes(currency)?currency:available.includes('USD')?'USD':available[0]||'USD'
      setCurrency(chosen)
      const [o,m,s,a,f,i,b,r]=await Promise.all([api.overview(chosen),api.monthly(chosen),api.services(chosen),api.anomalies(chosen),api.forecast(chosen),api.insights(chosen),api.budgets(),api.records()])
      setOverview(o);setMonthly(m);setServices(s);setAnomalies(a);setForecast(f);setInsights(i);setBudgets(b);setRecords(r)
    } catch(e:any) { setError(e.message || 'Could not connect to backend. Start the API and refresh.') }
    finally { setBusy(false) }
  }
  useEffect(()=>{load()},[])
  async function upload(file?:File) {
    if(!file)return
    try { const result=await api.upload(file);setUploadMessage(`${result.imported} rows imported.`);await load() }
    catch(e:any){setUploadMessage(e.message)}
  }
  async function addBudget(e:React.FormEvent) {
    e.preventDefault()
    try { await api.createBudget(budgetName,Number(budgetLimit),currency); await load(currency) }
    catch(e:any){setError(e.message)}
  }
  return <div className="shell">
    <aside className="sidebar">
      <div className="brand"><div className="brandIcon"><Cloud size={22}/></div><div><b>CloudCost</b><small>AI COST INTELLIGENCE</small></div></div>
      <div className="navLabel">WORKSPACE</div><div className="nav active"><Gauge size={17}/> Overview</div><div className="nav"><Activity size={17}/> Cost analytics</div><div className="nav"><Wallet size={17}/> Budgets</div><div className="nav"><Lightbulb size={17}/> AI insights</div>
      <div className="sideBottom"><ShieldCheck size={17}/><span>Demo environment<br/><small>Synthetic billing data</small></span></div>
    </aside>
    <main className="main">
      <header><div><div className="eyebrow">CLOUD FINANCIAL OPERATIONS</div><h1>Overview</h1><p className="muted">Understand your cloud spend and find opportunities to optimise.</p></div><div className="headerActions"><label className="currencyPicker">Currency<select value={currency} onChange={e=>load(e.target.value)}>{(currencies.length?currencies:['USD']).map(c=><option key={c} value={c}>{c}</option>)}</select></label><button className="refresh" onClick={()=>load(currency)}><RefreshCw size={16}/> {busy?'Refreshing':'Refresh'}</button></div></header>
      {error && <div className="error"><AlertTriangle size={18}/>{error}</div>}
      <div className="demoNotice"><span className="dot"/> DEMO DATA <span>Figures are synthetic examples, not live provider charges.</span></div>
      <section className="stats">
        <Stat icon={<DollarSign/>} label="Current month spend" value={overview?money(overview.currentMonthSpend,currency):'—'} note="Calendar month in selected currency"/>
        <Stat icon={<Wallet/>} label="Previous month" value={overview?money(overview.previousMonthSpend,currency):'—'} note="For comparison"/>
        <Stat icon={<Activity/>} label="Month-over-month" value={overview?`${overview.percentageChange}%`:'—'} note="Change vs previous month"/>
        <Stat icon={<Cloud/>} label="Billing records" value={overview?.recordCount?.toString()||'—'} note="Rows in selected currency"/>
      </section>
      <section className="grid2">
        <div className="panel"><div className="panelHead"><div><h2>Spending trend</h2><p>Monthly cost over imported billing history</p></div><span className="pill">MONTHLY</span></div>
          <div className="chart"><ResponsiveContainer width="100%" height="100%"><AreaChart data={monthly}><defs><linearGradient id="fill" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stopColor="#8b7cff" stopOpacity={0.35}/><stop offset="95%" stopColor="#8b7cff" stopOpacity={0}/></linearGradient></defs><CartesianGrid strokeDasharray="3 3" stroke="#252c40"/><XAxis dataKey="month" stroke="#7f8aa3"/><YAxis stroke="#7f8aa3"/><Tooltip contentStyle={{background:'#151c2d',border:'1px solid #303951',borderRadius:10}}/><Area type="monotone" dataKey="cost" stroke="#9b8cff" strokeWidth={3} fill="url(#fill)"/></AreaChart></ResponsiveContainer></div>
        </div>
        <div className="panel"><div className="panelHead"><div><h2>Cost by service</h2><p>Lifetime spend grouped by service</p></div></div>
          <div className="chart"><ResponsiveContainer width="100%" height="100%"><PieChart><Pie data={services} dataKey="cost" nameKey="service" innerRadius={62} outerRadius={95} paddingAngle={4}>{services.map((_,i)=><Cell key={i} fill={['#8b7cff','#42c7b7','#f4b45f','#ef718b','#5da7f5'][i%5]}/>)}</Pie><Tooltip formatter={(v:any)=>money(Number(v),currency)} contentStyle={{background:'#151c2d',border:'1px solid #303951',borderRadius:10}}/></PieChart></ResponsiveContainer></div>
          <div className="legend">{services.slice(0,4).map((s,i)=><div key={s.service}><i style={{background:['#8b7cff','#42c7b7','#f4b45f','#ef718b'][i]}}/>{s.service}<b>{money(s.cost,currency)}</b></div>)}</div>
        </div>
      </section>
      <section className="grid2 lower">
        <div className="panel"><div className="panelHead"><div><h2>Cost signals</h2><p>Potential issues detected in recent billing periods</p></div><span className="count">{anomalies.length}</span></div>
          {anomalies.length===0?<div className="empty">No anomalies detected in the available data.</div>:anomalies.map((a,i)=><div className="signal" key={i}><AlertTriangle size={18}/><div><b>{a.service}</b><p>Spend increased {a.increasePercent}% compared with the previous month.</p></div><strong>{a.severity}</strong></div>)}
          <div className="forecast"><div><small>NEXT MONTH ESTIMATE</small><b>{forecast?money(forecast.predictedSpend,currency):'—'}</b><span>{forecast?.nextMonth||''} · {forecast?.method||''}</span></div><Activity size={24}/></div>
        </div>
        <div className="panel"><div className="panelHead"><div><h2>AI cost insights</h2><p>Automated explanations and suggestions</p></div><Lightbulb size={19}/></div>
          {insights.map((x,i)=><div className="insight" key={i}><span className={x.type==='WARNING'?'warning':'info'}>{x.type==='WARNING'?'!':'i'}</span><div><b>{x.title}</b><p>{x.message}</p></div></div>)}
        </div>
      </section>
      <section className="grid2 lower">
        <div className="panel"><div className="panelHead"><div><h2>Import billing data</h2><p>Upload a CSV using the documented column format</p></div><Upload size={19}/></div>
          <label className="upload"><ArrowDownToLine size={22}/><b>Choose billing CSV</b><span>date, provider, service, region, usage, cost, currency</span><input type="file" accept=".csv,text/csv" onChange={e=>upload(e.target.files?.[0])}/></label>{uploadMessage&&<p className="uploadMsg">{uploadMessage}</p>}
        </div>
        <div className="panel"><div className="panelHead"><div><h2>Budgets</h2><p>Monthly spending limits</p></div><Wallet size={19}/></div>
          {budgets.map(b=><div className="budgetRow" key={b.id}><span>{b.name} · {b.currency}</span><b>{money(b.monthlyLimit,b.currency)}</b></div>)}
          <form className="budgetForm" onSubmit={addBudget}><input value={budgetName} onChange={e=>setBudgetName(e.target.value)} aria-label="Budget name"/><input type="number" min="1" step="0.01" value={budgetLimit} onChange={e=>setBudgetLimit(e.target.value)} aria-label="Monthly budget"/><button type="submit">Add budget</button></form>
        </div>
      </section>
      <section className="panel records"><div className="panelHead"><div><h2>Recent billing records</h2><p>Latest 100 imported rows</p></div></div><div className="tableWrap"><table><thead><tr><th>Date</th><th>Provider</th><th>Service</th><th>Region</th><th>Usage</th><th>Cost</th></tr></thead><tbody>{records.slice(0,10).map(r=><tr key={r.id}><td>{r.date}</td><td>{r.provider}</td><td>{r.service}</td><td>{r.region}</td><td>{r.usageAmount}</td><td>{money(r.cost,r.currency)}</td></tr>)}</tbody></table></div></section>
      <footer>CloudCost AI · Portfolio MVP · Synthetic demo data</footer>
    </main>
  </div>
}
function Stat({icon,label,value,note}:{icon:React.ReactNode,label:string,value:string,note:string}) {
 return <div className="stat"><div className="statTop"><span>{label}</span><i>{icon}</i></div><strong>{value}</strong><small>{note}</small></div>
}
