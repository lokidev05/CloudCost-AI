const API = import.meta.env.VITE_API_BASE || 'http://localhost:8080/api/v1'

export type Overview = {
  currentMonthSpend: number
  previousMonthSpend: number
  percentageChange: number
  recordCount: number
  currency: string
}
export type MonthlySpend = { month: string; cost: number }
export type ServiceSpend = { service: string; cost: number }
export type Anomaly = {
  service: string
  currentSpend: number
  previousSpend: number
  increasePercent: number
  severity: 'HIGH' | 'MEDIUM'
}
export type Forecast = { nextMonth: string; predictedSpend: number; method: string; currency: string }
export type Insight = { title: string; message: string; type: 'INFO' | 'WARNING' | 'CAUTION' }
export type Budget = { id: number; name: string; monthlyLimit: number; currency: string; createdAt: string }
export type BillingRecord = {
  id: number
  date: string
  provider: string
  service: string
  region: string
  usageAmount: number
  cost: number
  currency: string
}
export type ImportResult = {
  imported: number
  rejected: number
  errors: string[]
  errorsTruncated?: boolean
  message: string
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  let response: Response
  try {
    response = await fetch(`${API}${path}`, init)
  } catch {
    throw new Error('Could not reach the backend. Check that the API is running and refresh.')
  }

  const body = await response.json().catch(() => ({})) as {
    error?: string
    details?: string[]
    [key: string]: unknown
  }
  if (!response.ok) {
    const details = [
      ...(body.details ?? []),
      ...(Array.isArray(body.errors) ? body.errors.filter((item): item is string => typeof item === 'string') : []),
    ].filter((item, index, all) => item !== body.error && all.indexOf(item) === index)
    const summary = typeof body.imported === 'number' && typeof body.rejected === 'number'
      ? `${body.imported} imported, ${body.rejected} rejected.` : ''
    throw new Error([summary, body.error, details.join(' ')].filter(Boolean).join(' ') || `Request failed (${response.status}).`)
  }
  return body as T
}

export const api = {
  currencies: () => request<string[]>('/analytics/currencies'),
  overview: (currency: string) => request<Overview>(`/dashboard/overview?currency=${encodeURIComponent(currency)}`),
  monthly: (currency: string) => request<MonthlySpend[]>(`/analytics/monthly?currency=${encodeURIComponent(currency)}`),
  services: (currency: string) => request<ServiceSpend[]>(`/analytics/services?currency=${encodeURIComponent(currency)}`),
  anomalies: (currency: string) => request<Anomaly[]>(`/analytics/anomalies?currency=${encodeURIComponent(currency)}`),
  forecast: (currency: string) => request<Forecast>(`/analytics/forecast?currency=${encodeURIComponent(currency)}`),
  insights: (currency: string) => request<Insight[]>(`/insights?currency=${encodeURIComponent(currency)}`),
  budgets: () => request<Budget[]>('/budgets'),
  records: () => request<BillingRecord[]>('/billing/records'),
  upload: (file: File) => {
    const form = new FormData()
    form.append('file', file)
    return request<ImportResult>('/billing/import', { method: 'POST', body: form })
  },
  createBudget: (name: string, monthlyLimit: number, currency: string) =>
    request<Budget>('/budgets', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ name, monthlyLimit, currency }),
    }),
  updateBudget: (id: number, name: string, monthlyLimit: number, currency: string) =>
    request<Budget>(`/budgets/${id}`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ name, monthlyLimit, currency }),
    }),
  deleteBudget: (id: number) => request<void>(`/budgets/${id}`, { method: 'DELETE' }),
}
