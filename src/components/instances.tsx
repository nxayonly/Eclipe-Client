import { ArrowUpRight, Box, Clock3, Ellipsis, LogIn, Play, Square, Star } from 'lucide-react'
import { api, currentJob, date, duration, loaderName } from '../services/launcher'
import { perform, useLauncher } from '../stores/launcher'
import { InstanceIcon } from './ui'
import type { Instance } from '../types'

export function PlayButton({ entry, large = false }: { entry?: Instance; large?: boolean }) {
  const jobs = useLauncher(s => s.jobs)
  const account = useLauncher(s => s.data?.launchAccount)
  const go = useLauncher(s => s.go)
  const active = entry && jobs.find(j => j.instance === entry.id && currentJob(j.status))
  const failed = entry && jobs.find(j => j.instance === entry.id)?.status === 'failed'
  const status = active?.status
  const accountBlocked = !!account && account !== 'ready' && !status
  const labels: Record<string,string> = { queued: 'Preparing', checking: 'Checking files', downloading: 'Downloading', installing: 'Installing', launching: 'Launching', paused: 'Paused', running: 'Stop Game' }
  return <button className={`btn primary ${large ? 'play-large' : 'small'} ${status === 'running' ? 'playing' : ''}`}
    disabled={!entry || !!active && status !== 'running'}
    onClick={() => {
      if (accountBlocked) go('accounts')
      else if (entry) void perform(() => api(status === 'running' ? 'stop' : 'launch',{ id: entry.id }))
    }}>
    {accountBlocked ? <LogIn size={large ? 20 : 14}/> : status === 'running' ? <Square size={large ? 20 : 14} fill="currentColor"/> : <Play size={large ? 22 : 14} fill="currentColor"/>}
    {accountBlocked ? (account === 'reauthenticate' ? 'Reconnect to play' : 'Sign in to play') : status ? labels[status] ?? status : failed ? 'Retry' : 'Play'}
  </button>
}
export function InstanceCard({ entry, onMenu, list = false }: { entry: Instance; list?: boolean; onMenu?: () => void }) {
  const go = useLauncher(s => s.go)
  return <article className={`instance-card ${list ? 'list-card' : ''}`}
    onClick={e => { if (!(e.target as HTMLElement).closest('button')) go('detail', entry.id) }}
    style={{ cursor: 'pointer', '--instance-color': entry.color || 'var(--primary)', ...(entry.background ? { backgroundImage: `linear-gradient(95deg,#0d0a15e8,#151020a8),url("${entry.background}")` } : {}) } as React.CSSProperties}>
    <div className="instance-card-top"><InstanceIcon entry={entry} size={45}/><button className="instance-name" onClick={() => go('detail',entry.id)}><strong>{entry.name}</strong><span>{entry.version} · {loaderName(entry.loader)}</span></button>
      <button title={entry.favorite ? 'Remove favorite' : 'Favorite instance'} className={`icon-btn favorite ${entry.favorite ? 'selected' : ''}`} onClick={() => void perform(() => api('favorite',{ id: entry.id }))}><Star size={16} fill={entry.favorite ? 'currentColor' : 'none'}/></button>
      {onMenu && <button className="icon-btn" title="More options" onClick={onMenu}><Ellipsis size={19}/></button>}
    </div>
    <div className="instance-card-meta"><span><i className={entry.installed ? 'green-dot' : 'muted-dot'}/>{entry.installed ? 'Installed' : 'Ready to install'}</span><span title={`Last played ${date(entry.lastPlayed)}`}><Clock3 size={13}/>{entry.playtime ? duration(entry.playtime) : 'Never played'}</span></div>
    <div className="instance-card-actions"><PlayButton entry={entry}/><button className="btn small ghost" title="Open instance" onClick={() => go('detail',entry.id)}>Manage <ArrowUpRight size={14}/></button></div>
  </article>
}
export function NewInstanceCard({ action }: { action: () => void }) {
  return <button className="new-card" onClick={action}><span className="empty-icon"><Box size={24}/></span><strong>Create your first instance</strong><span>Choose a Minecraft version and a mod loader.</span><span className="new-card-link">New instance <ArrowUpRight size={14}/></span></button>
}
