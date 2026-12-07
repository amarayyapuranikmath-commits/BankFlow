import type { Account, Page } from '../types'

const base = (import.meta.env.VITE_API_BASE_URL || '/api').replace(/\/$/, '')

export class ApiError extends Error {
  constructor(message: string, public status: number, public fields: Record<string, string> = {}, public code?: string) {
    super(message)
  }
}

async function request(path: string, init: RequestInit): Promise<Response> {
  let response: Response
  try {
    response = await fetch(base + path, init)
  } catch (error) {
    if (init.signal?.aborted) throw error
    throw new ApiError('BankFlow could not connect to the local banking service. Check that the backend is running and try again.', 0)
  }
  if (!response.ok) {
    const details = await response.json().catch(() => null)
    throw new ApiError(details?.message ?? 'The banking service could not complete the request.', response.status, details?.fields, details?.code)
  }
  return response
}

export async function api<T>(path: string, init: RequestInit = {}): Promise<T> {
  const response = await request(path, {
    ...init,
    headers: { Accept: 'application/json', ...(init.body ? { 'Content-Type': 'application/json' } : {}), ...init.headers },
  })
  try {
    return await response.json() as T
  } catch {
    throw new ApiError('The service returned an unreadable response.', 0)
  }
}

export function send<T>(path: string, body: unknown, method = 'POST', headers?: Record<string, string>) {
  return api<T>(path, { method, body: JSON.stringify(body), headers })
}

export function query(path: string, params: Record<string, string | number | undefined>) {
  const search = new URLSearchParams()
  Object.entries(params).forEach(([key, value]) => {
    if (value !== '' && value !== undefined) search.set(key, String(value))
  })
  return search.size ? path + '?' + search : path
}

export async function accountOptions(path: string, signal: AbortSignal): Promise<Account[]> {
  const first = await api<Page<Account>>(path, { signal })
  const accounts = [...first.items]
  for (let page = 1; page < first.totalPages; page++) {
    const nextPath = new URL(path, 'http://localhost')
    nextPath.searchParams.set('page', String(page))
    const next = await api<Page<Account>>(nextPath.pathname + nextPath.search, { signal })
    accounts.push(...next.items)
  }
  return accounts
}

export async function download(path: string, filename: string) {
  const response = await request(path, {})
  const url = URL.createObjectURL(await response.blob())
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  document.body.appendChild(link)
  link.click()
  link.remove()
  window.setTimeout(() => URL.revokeObjectURL(url), 1000)
}

export function message(error: unknown) {
  return error instanceof Error ? error.message : 'The request could not be completed.'
}
