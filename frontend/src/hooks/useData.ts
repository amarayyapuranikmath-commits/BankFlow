import { useCallback, useEffect, useState } from 'react'
import { api, accountOptions, message, query } from '../services/api'
import type { Account } from '../types'

function loadJson<T>(path: string, signal: AbortSignal) {
  return api<T>(path, { signal })
}

export function useData<T>(path: string | null, loader = loadJson<T>) {
  const [revision, setRevision] = useState(0)
  const [result, setResult] = useState<{ path: string; data?: T; error?: string; revision: number }>()
  const refresh = useCallback(() => setRevision(value => value + 1), [])
  useEffect(() => {
    if (!path) return
    const controller = new AbortController()
    loader(path, controller.signal).then(
      data => { if (!controller.signal.aborted) setResult({ path, data, revision }) },
      error => { if (!controller.signal.aborted) setResult({ path, error: message(error), revision }) },
    )
    return () => controller.abort()
  }, [path, loader, revision])
  const current = result?.path === path && result.revision === revision ? result : undefined
  return { data: current?.data, error: current?.error, loading: Boolean(path && !current), refresh }
}

export function useAccounts(activeOnly = false) {
  return useData<Account[]>(query('/accounts', { size: 100, sort: 'name', status: activeOnly ? 'ACTIVE' : undefined }), accountOptions)
}
