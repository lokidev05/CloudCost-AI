import type { AiCostBreakdown } from './api'

export function observedCostTotal(costs: AiCostBreakdown[], kind: AiCostBreakdown['kind'], currency: string): number | null {
  const matching = costs.filter(row => row.kind === kind && row.currency === currency)
  return matching.length ? matching.reduce((total, row) => total + row.amount, 0) : null
}

export function availableAiCurrencies(costs: AiCostBreakdown[], fees: { currency: string }[]): string[] {
  return [...new Set([...costs.map(row => row.currency), ...fees.map(row => row.currency)])].sort()
}
