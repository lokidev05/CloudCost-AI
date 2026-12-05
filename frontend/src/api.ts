const API = import.meta.env.VITE_API_BASE || 'http://localhost:8080/api/v1'
async function get<T>(path: string): Promise<T> {
  const response = await fetch(`${API}${path}`)
  if (!response.ok) throw new Error(`API request failed: ${response.status}`)
  return response.json()
}
export const api = {
  currencies: () => get<string[]>('/analytics/currencies'),
  overview: (currency: string) => get<any>(`/dashboard/overview?currency=${encodeURIComponent(currency)}`),
  monthly: (currency: string) => get<any[]>(`/analytics/monthly?currency=${encodeURIComponent(currency)}`),
  services: (currency: string) => get<any[]>(`/analytics/services?currency=${encodeURIComponent(currency)}`),
  anomalies: (currency: string) => get<any[]>(`/analytics/anomalies?currency=${encodeURIComponent(currency)}`),
  forecast: (currency: string) => get<any>(`/analytics/forecast?currency=${encodeURIComponent(currency)}`),
  insights: (currency: string) => get<any[]>(`/insights?currency=${encodeURIComponent(currency)}`),
  budgets: () => get<any[]>('/budgets'),
  records: () => get<any[]>('/billing/records'),
  upload: async (file: File) => {
    const form = new FormData(); form.append('file', file)
    const r = await fetch(`${API}/billing/import`, { method: 'POST', body: form })
    const body = await r.json()
    if (!r.ok) throw new Error(body.error || 'Upload failed')
    return body
  },
  createBudget: async (name: string, monthlyLimit: number, currency: string) => {
    const r = await fetch(`${API}/budgets`, { method: 'POST', headers: {'Content-Type':'application/json'}, body: JSON.stringify({name, monthlyLimit, currency}) })
    if (!r.ok) throw new Error('Could not create budget')
    return r.json()
  }
}
