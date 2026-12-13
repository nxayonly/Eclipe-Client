import { describe, expect, it, vi } from 'vitest'
import type { Snapshot } from '../../src/types'

vi.stubGlobal('window', {})
const { activeAccount, selectedInstance } = await import('../../src/stores/launcher')
const { bytes, currentJob, duration } = await import('../../src/services/launcher')

describe('launcher state', () => {
  it('updates the active account immediately from a new snapshot', () => {
    const snapshot = { accounts: [{ id:'a', skin:'a.png' }, { id:'b', skin:'b.png' }], settings:{ activeAccount:'a' } } as Snapshot
    expect(activeAccount(snapshot)?.skin).toBe('a.png')
    expect(activeAccount({ ...snapshot,settings:{ ...snapshot.settings,activeAccount:'b' } })?.skin).toBe('b.png')
  })
  it('uses the selected instance even if a different instance was played more recently', () => {
    const snapshot = { instances: [{ id:'a',lastPlayed:100 }, { id:'b',lastPlayed:5 }], settings:{ selectedInstance:'b' } } as Snapshot
    expect(selectedInstance(snapshot)?.id).toBe('b')
  })
  it('preserves recoverable task states and reports sizes', () => {
    expect(currentJob('paused')).toBe(true)
    expect(currentJob('cancelled')).toBe(false)
    expect(bytes(2048)).toBe('2 KB')
    expect(duration(3600)).toBe('1.0 h')
  })
})
