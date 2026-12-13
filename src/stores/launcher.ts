import { create } from 'zustand'
import { api, desktop, message } from '../services/launcher'
import type { Job, Page, Settings, Snapshot } from '../types'

export type Toast = { id: string; text: string; style: 'success' | 'info' | 'error'; retry?: () => void }
type State = {
  data: Snapshot | null; jobs: Job[]; page: Page; detail: string; browseTarget: string; pending: boolean; error: string;
  toasts: Toast[]; welcomed: boolean;
  load: () => Promise<void>; poll: () => Promise<void>;
  go: (page: Page, id?: string) => void; welcome: () => void;
  notify: (text: string, style?: Toast['style'], retry?: () => void) => void; dismiss: (id: string) => void;
  update: (settings: Settings, announce?: boolean) => Promise<void>
}
export const useLauncher = create<State>((set, get) => ({
  data: null, jobs: [], page: 'home', detail: '', browseTarget: '', pending: true, error: '', toasts: [], welcomed: false,
  async load() {
    if (!desktop) { set({ pending: false }); return }
    try { const data = await api<Snapshot>('bootstrap'); set({ data, pending: false, error: '' }) }
    catch (error) { set({ pending: false, error: message(error) }) }
  },
  async poll() {
    if (desktop) try { set({ jobs: await api<Job[]>('downloads') }) } catch { /* The next poll will retry. */ }
  },
  go(page, id = '') { set((state) => ({ page, detail: page === 'detail' ? id : state.detail, browseTarget: page === 'browse' ? id : state.browseTarget })) },
  welcome() { set({ welcomed: true, page: 'accounts' }) },
  notify(text, style = 'info', retry) {
    if (style === 'success' && get().data?.settings.notifications === false) return
    if (get().toasts.some(toast => toast.text === text && toast.style === style)) return
    const id = crypto.randomUUID()
    set((state) => ({ toasts: [...state.toasts.slice(-3), { id, text, style, retry }] }))
    window.setTimeout(() => get().dismiss(id), style === 'error' ? 9500 : 5000)
  },
  dismiss(id) { set((state) => ({ toasts: state.toasts.filter((toast) => toast.id !== id) })) },
  async update(settings, announce = false) {
    const saved = await api<Settings>('settings', { settings })
    set((state) => ({ data: state.data ? { ...state.data, settings: saved } : null }))
    if (announce) get().notify('Settings saved', 'success')
  },
}))
export async function perform<T>(work: () => Promise<T>, success?: string, refresh = true): Promise<T | undefined> {
  const store = useLauncher.getState()
  try {
    const result = await work()
    if (refresh) await Promise.all([store.load(), store.poll()])
    if (success) store.notify(success, 'success')
    return result
  } catch (error) { store.notify(message(error), 'error'); return undefined }
}
export function activeAccount(snapshot: Snapshot | null) { return snapshot?.accounts.find((a) => a.id === snapshot.settings.activeAccount) }
export function selectedInstance(snapshot: Snapshot | null) {
  if (!snapshot?.instances.length) return undefined
  return snapshot.instances.find((entry) => entry.id === snapshot.settings.selectedInstance)
    ?? [...snapshot.instances].sort((a, b) => b.lastPlayed - a.lastPlayed)[0]
}
