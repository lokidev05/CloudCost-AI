import { describe, expect, it } from 'vitest'
import { ApiRequestError, type CloudProviderInfo } from './api'
import { canDisplayCloudCosts, isDemoProvider, providerStatusLabel, safeCloudErrorMessage, shouldShowAwsSetup } from './cloudProviderUi'

function provider(activeProvider: 'demo' | 'aws', status: string, simulated: boolean): CloudProviderInfo {
  return { activeProvider, configuredProvider: activeProvider, displayName: activeProvider, simulated, status,
    message: 'status message', reportedCurrency: null }
}

describe('cloud provider dashboard state', () => {
  it('shows clearly simulated costs for the demo provider', () => {
    const demo = provider('demo', 'DEMO_ACTIVE', true)
    expect(isDemoProvider(demo)).toBe(true)
    expect(canDisplayCloudCosts(demo)).toBe(true)
    expect(shouldShowAwsSetup(demo)).toBe(false)
  })

  it('hides all cost charts and offers setup when AWS credentials are missing', () => {
    const aws = provider('aws', 'AWS_AUTHENTICATION_REQUIRED', false)
    expect(isDemoProvider(aws)).toBe(false)
    expect(canDisplayCloudCosts(aws)).toBe(false)
    expect(shouldShowAwsSetup(aws)).toBe(true)
    expect(providerStatusLabel(aws)).toBe('AWS_AUTHENTICATION_REQUIRED')
  })

  it('does not show demo costs after access denied or AWS service failures', () => {
    for (const status of ['AWS_ACCESS_DENIED', 'AWS_UNAVAILABLE']) {
      const aws = provider('aws', status, false)
      expect(canDisplayCloudCosts(aws)).toBe(false)
      expect(shouldShowAwsSetup(aws)).toBe(true)
    }
  })

  it('shows AWS costs only after a successful Cost Explorer request', () => {
    const aws = provider('aws', 'AWS_CONNECTED', false)
    expect(canDisplayCloudCosts(aws)).toBe(true)
    expect(shouldShowAwsSetup(aws)).toBe(false)
  })

  it('keeps safe API errors and reported currency available to the interface', () => {
    const error = new ApiRequestError('AWS reported EUR; requested USD is unsupported.', 'UNSUPPORTED_CURRENCY', 'EUR')
    expect(error.actualCurrency).toBe('EUR')
    expect(safeCloudErrorMessage(error)).toContain('requested USD is unsupported')
    expect(safeCloudErrorMessage({})).toBe('Could not load cloud billing data.')
  })
})
