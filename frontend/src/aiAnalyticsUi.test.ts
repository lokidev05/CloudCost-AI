import { describe, expect, it } from 'vitest'
import { availableAiCurrencies, observedCostTotal } from './aiAnalyticsUi'

const costs = [
  { providerId: 'anthropic', modelId: 'model-a', currency: 'USD', kind: 'ESTIMATED' as const, amount: 1.25, observationCount: 1 },
  { providerId: 'google', modelId: null, currency: 'USD', kind: 'PROVIDER_BILLED' as const, amount: 0.75, observationCount: 1 },
  { providerId: 'anthropic', modelId: null, currency: 'EUR', kind: 'PROVIDER_BILLED' as const, amount: 2, observationCount: 1 },
]

describe('AI analytics currency and cost presentation', () => {
  it('keeps estimated and provider-billed totals separate by currency', () => {
    expect(observedCostTotal(costs, 'ESTIMATED', 'USD')).toBe(1.25)
    expect(observedCostTotal(costs, 'PROVIDER_BILLED', 'USD')).toBe(0.75)
    expect(observedCostTotal(costs, 'ESTIMATED', 'EUR')).toBeNull()
  })

  it('offers currencies actually present in cost or subscription observations', () => {
    expect(availableAiCurrencies(costs, [{ currency: 'GBP' }, { currency: 'USD' }])).toEqual(['EUR', 'GBP', 'USD'])
  })
})
