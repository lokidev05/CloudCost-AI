import type { CloudProviderInfo } from './api'

export function isDemoProvider(provider: CloudProviderInfo | null): boolean {
  return provider?.activeProvider === 'demo'
}

export function isAwsProvider(provider: CloudProviderInfo | null): boolean {
  return provider?.activeProvider === 'aws'
}

export function canDisplayCloudCosts(provider: CloudProviderInfo | null): boolean {
  return isDemoProvider(provider) || (isAwsProvider(provider) && provider?.status === 'AWS_CONNECTED')
}

export function shouldShowAwsSetup(provider: CloudProviderInfo | null): boolean {
  return isAwsProvider(provider) && provider?.status !== 'AWS_CONNECTED'
}

export function providerStatusLabel(provider: CloudProviderInfo | null): string {
  if (!provider) return 'PROVIDER_STATUS_LOADING'
  return provider.status
}

export function safeCloudErrorMessage(error: unknown): string {
  return error instanceof Error ? error.message : 'Could not load cloud billing data.'
}
