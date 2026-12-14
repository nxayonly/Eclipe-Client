import { lazy, Suspense, useEffect, useState, type CSSProperties } from 'react'
import { MotionConfig, motion } from 'framer-motion'
import { Activity, Box, Camera, CircleHelp, Compass, Download, House, LayoutGrid, LogOut, Maximize, Minus, PanelLeftClose, PanelLeftOpen, ScanFace, Settings, Sparkles, Square, Users, X } from 'lucide-react'
import { getCurrentWindow } from '@tauri-apps/api/window'
import { listen } from '@tauri-apps/api/event'
import { api, currentJob, desktop, requiresMinecraftAccount } from './services/launcher'
import { activeAccount, perform, useLauncher } from './stores/launcher'
import type { Job, Page } from './types'
import { Avatar, Loading, Modal, Toasts } from './components/ui'
import Welcome from './pages/Welcome'
import Home from './pages/Home'

const Instances = lazy(() => import('./pages/Instances'))
const InstanceDetails = lazy(() => import('./pages/InstanceDetails'))
const CreateInstance = lazy(() => import('./pages/CreateInstance'))
const ImportInstance = lazy(() => import('./pages/ImportInstance'))
const BrowseContent = lazy(() => import('./pages/BrowseContent'))
const Screenshots = lazy(() => import('./pages/Screenshots'))
const SkinSelector = lazy(() => import('./pages/SkinSelector'))
const SkinEditor = lazy(() => import('./pages/SkinEditor'))
const Cosmetics = lazy(() => import('./pages/Cosmetics'))
const Accounts = lazy(() => import('./pages/Accounts'))
const Downloads = lazy(() => import('./pages/Downloads'))
const SettingsPage = lazy(() => import('./pages/Settings'))

const navigation = [
  { page: 'home', label: 'Home', icon: House }, { page: 'instances', label: 'Instances', icon: LayoutGrid },
  { page: 'browse', label: 'Browse Content', icon: Compass }, { page: 'screenshots', label: 'Screenshots', icon: Camera },
  { page: 'skins', label: 'Skin Selector', icon: ScanFace }, { page: 'wardrobe', label: 'Cosmetics', icon: Sparkles },
  { page: 'accounts', label: 'Accounts', icon: Users }, { page: 'downloads', label: 'Downloads', icon: Download },
  { page: 'settings', label: 'Settings', icon: Settings },
] as const
const labels: Partial<Record<Page,string>> = { new: 'New instance', import: 'Import instance', detail: 'Instance details', editor: 'Skin editor' }
export const themes = {
  'Arcanum Purple': ['#8b5cf6','#6d28d9','#c084fc'],
  'Lunar Blue': ['#60a5fa','#1d4ed8','#93c5fd'],
  'Crimson Eclipse': ['#ef476f','#a4133c','#ff94ab'],
  'Emerald Magic': ['#2cbd91','#08795a','#6ee7b7'],
  'Solar Gold': ['#f2b84b','#a85b0b','#fdd780'],
  'Midnight Black': ['#9fa2ad','#41434c','#d0d2d9'],
  'Frost White': ['#6650b5','#5638aa','#7756cf'],
  'Custom RGB': [],
} as const

function TitleBar({ page }: { page: Page }) {
  const label = labels[page] ?? navigation.find((item) => item.page === page)?.label
  const control = (action: 'minimize' | 'toggleMaximize' | 'close') => {
    if (desktop) void perform(() => getCurrentWindow()[action](), undefined, false)
  }
  return <header className="titlebar" data-tauri-drag-region onDoubleClick={(event) => { if (event.target === event.currentTarget) control('toggleMaximize') }}>
    <div className="title-path" data-tauri-drag-region><img src="/logo.svg" alt=""/><span>Eclipe Client</span><span className="title-divider">/</span><strong>{label || 'Launcher'}</strong></div>
    {desktop && <div className="window-buttons">
      <button title="Fullscreen" aria-label="Toggle fullscreen" onClick={() => void perform(async () => { const win = getCurrentWindow(); await win.setFullscreen(!await win.isFullscreen()) }, undefined, false)}><Maximize size={12}/></button>
      <button title="Minimize" onClick={() => control('minimize')}><Minus size={15}/></button>
      <button title="Maximize or restore" onClick={() => control('toggleMaximize')}><Square size={11}/></button>
      <button title="Close" className="window-close" onClick={() => control('close')}><X size={16}/></button>
    </div>}
  </header>
}
function Sidebar() {
  const { data, jobs, page, go, update } = useLauncher()
  const account = activeAccount(data)
  const [signOut, setSignOut] = useState(false)
  const [forget, setForget] = useState(false)
  const active = jobs.filter((job) => currentJob(job.status) && job.status !== 'running').length
  const collapsed = data?.settings.collapsed ?? false
  function isSelected(key: Page) { return page === key || (key === 'instances' && ['new','import','detail'].includes(page)) || (key === 'skins' && page === 'editor') }
  return <aside className={`sidebar ${collapsed ? 'collapsed' : ''}`}>
    <div className="brand"><img src="/logo.svg" alt=""/><div><strong>Eclipe Client</strong><span>ECLIPE ARCANUM</span></div></div>
    <div className="nav-area">
      <div className="nav-label"><span>LAUNCHER</span>{data && <button title={collapsed ? 'Expand sidebar' : 'Collapse sidebar'} className="icon-btn" onClick={() => void perform(() => update({ ...data.settings, collapsed: !collapsed }), undefined, false)}>{collapsed ? <PanelLeftOpen size={15}/> : <PanelLeftClose size={15}/>}</button>}</div>
      <nav aria-label="Launcher">{navigation.map(({ page, label, icon: Icon }) => <button key={page} title={label} aria-current={isSelected(page) ? 'page' : undefined} className={`nav-item ${isSelected(page) ? 'active' : ''}`} onClick={() => go(page)}><Icon size={18} strokeWidth={1.8}/><span>{label}</span>{page === 'downloads' && active > 0 && <b>{active}</b>}</button>)}</nav>
    </div>
    <div className="sidebar-bottom">
      {account && <button className="nav-item signout" title="Sign out" onClick={() => { setForget(false); setSignOut(true) }}><LogOut size={17}/><span>Sign Out</span></button>}
      <button className="profile-tile" title="Manage and switch accounts" onClick={() => go('accounts')}><Avatar account={account}/><span className="profile-text"><strong>{account?.name ?? 'Select account'}</strong><span><i className={account?.kind === 'microsoft' ? 'green-dot' : 'amber-dot'}/>{account?.kind === 'microsoft' ? 'Microsoft' : account ? 'Local profile' : 'Signed out'}</span></span><CircleHelp className="profile-more" size={15}/></button>
      <footer><Activity size={13}/><span>Arcanum</span>{data && <span className="version">v{data.version}</span>}</footer>
    </div>
    {signOut && <Modal title="Sign out of Eclipe Client?" onClose={() => setSignOut(false)}><p className="muted">You can sign back in or choose another saved account. Your instances, skins and wardrobe stay here.</p><label className="check"><input type="checkbox" checked={forget} onChange={e => setForget(e.target.checked)}/> Remove this account and its saved credentials</label><div className="modal-actions"><button className="btn" onClick={() => { setSignOut(false); go('accounts') }}>Switch account</button><button className="btn danger" onClick={() => { setSignOut(false); void perform(() => api('signOut',{ forget }), 'Signed out').then(() => useLauncher.getState().welcome()) }}>Sign out</button></div></Modal>}
  </aside>
}
function Route({ page }: { page: Page }) {
  switch (page) {
    case 'home': return <Home/>
    case 'instances': return <Instances/>
    case 'new': return <CreateInstance/>
    case 'import': return <ImportInstance/>
    case 'detail': return <InstanceDetails/>
    case 'browse': return <BrowseContent/>
    case 'screenshots': return <Screenshots/>
    case 'skins': return <SkinSelector/>
    case 'editor': return <SkinEditor/>
    case 'wardrobe': return <Cosmetics/>
    case 'accounts': return <Accounts/>
    case 'downloads': return <Downloads/>
    case 'settings': return <SettingsPage/>
  }
}
export default function App() {
  const { data, pending, page, welcomed, load, poll, notify, go, error } = useLauncher()
  const settings = data?.settings
  const light = settings?.theme === 'Frost White'
  useEffect(() => {
    void load(); void poll()
    if (!desktop) return
    const timer = window.setInterval(() => { if (!document.hidden) void poll() }, 850)
    const listeners = [
      listen<Job>('job-finished', ({ payload }) => {
        void Promise.all([load(), poll()])
        if (payload.status === 'failed') {
          const retry = requiresMinecraftAccount(payload.error) ? undefined : () => void perform(() => api('retry',{ id: payload.id }))
          notify(payload.error, 'error', retry)
        }
        if (payload.status === 'completed') notify(`${payload.label} completed`, 'success')
      }),
      listen<string>('instance-imported', ({ payload }) => { void load().then(() => go('detail',payload)) }),
    ]
    return () => { clearInterval(timer); listeners.forEach((p) => { void p.then((unlisten) => unlisten()) }) }
  }, [load, poll, notify, go])
  const custom = settings?.theme === 'Custom RGB' ? [settings.primary, settings.secondary, settings.accent] : themes[settings?.theme as keyof typeof themes] || themes['Arcanum Purple']
  const style = { '--primary': custom[0], '--secondary': custom[1], '--accent': custom[2], '--scale': settings?.scale ?? 1, '--motion-factor': settings?.animationIntensity ?? 1 } as CSSProperties
  const firstRun = !welcomed && !activeAccount(data)
  return <MotionConfig reducedMotion={settings?.motion === false ? 'always' : 'user'}><div className={`app ${light ? 'light' : ''} ${settings?.motion === false ? 'reduce-motion' : ''} ${settings?.compact ? 'compact' : ''}`} style={style}>
    {settings?.background && <div className="custom-background" style={{ backgroundImage: `url("${settings.background}")`, opacity: settings.opacity, filter: `blur(${settings.blur}px)` }}/>}
    <TitleBar page={page}/>
    {pending ? <div className="splash"><img src="/logo.svg" alt=""/><h1>Eclipe Client</h1><Loading label="Opening launcher"/></div> :
      error ? <div className="splash"><Box/><h1>Launcher could not open</h1><p>{error}</p><button className="btn primary" onClick={() => void load()}>Retry</button></div> :
      firstRun ? <Welcome/> :
      <div className="app-shell"><Sidebar/><main className="workspace" key={page}><motion.div className="page" initial={{ opacity: .6, y: 4 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: settings?.motion === false ? 0 : .2 }}><Suspense fallback={<Loading/>}><Route page={page}/></Suspense></motion.div></main></div>}
    <Toasts/>
  </div></MotionConfig>
}
