import { useState } from 'react'
import { api, desktop } from '../services/launcher'
import { perform, useLauncher } from '../stores/launcher'
import type { Account } from '../types'

function MicrosoftLogo() {
  return <span aria-hidden="true" className="microsoft-logo"><i/><i/><i/><i/></span>
}

export function MicrosoftSignIn({ disabled, onBusyChange }: {
  disabled?: boolean
  onBusyChange?: (busy: boolean) => void
}) {
  const [busy, setBusy] = useState(false)
  const configured = useLauncher(s => s.data?.microsoftConfigured)
  const go = useLauncher(s => s.go)
  const notify = useLauncher(s => s.notify)

  async function connect() {
    setBusy(true)
    onBusyChange?.(true)
    const account = await perform(() => api<Account | null>('microsoft'))
    setBusy(false)
    onBusyChange?.(false)
    if (account) {
      notify('Signed in with Microsoft', 'success')
      go('home')
    }
  }

  return <button className="btn primary" disabled={!desktop || !configured || disabled || busy} onClick={() => void connect()}>
    <MicrosoftLogo/>{busy ? 'Complete sign-in in the window…' : 'Sign in with Microsoft'}
  </button>
}
