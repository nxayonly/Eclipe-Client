import { useEffect, useRef, type ReactNode } from 'react'
import { Box, Check, ChevronDown, CircleAlert, Info, LoaderCircle, Search, X } from 'lucide-react'
import { useLauncher } from '../stores/launcher'
import { bytes, duration, currentJob } from '../services/launcher'
import { defaultSkins } from '../services/skins'
import type { Account, Instance, Job } from '../types'

export function PageHeading({ title, subtitle, icon, actions }: { title: string; subtitle?: string; icon?: ReactNode; actions?: ReactNode }) {
  return <header className="page-heading"><div className="heading-title">{icon && <div className="heading-icon">{icon}</div>}<div><h1>{title}</h1>{subtitle && <p>{subtitle}</p>}</div></div>{actions && <div className="actions">{actions}</div>}</header>
}
export function Empty({ title, text, action, icon = <Box /> }: { title: string; text?: string; action?: ReactNode; icon?: ReactNode }) {
  return <div className="empty"><div className="empty-icon">{icon}</div><strong>{title}</strong>{text && <p>{text}</p>}{action}</div>
}
export function SearchBox({ value, onChange, placeholder = 'Search', className = '' }: { value: string; onChange: (v: string) => void; placeholder?: string; className?: string }) {
  return <label className={`search ${className}`}><Search size={16}/><input aria-label={placeholder} placeholder={placeholder} value={value} onChange={(e) => onChange(e.target.value)}/>{value && <button className="icon-btn" type="button" aria-label="Clear search" onClick={() => onChange('')}><X size={14}/></button>}</label>
}
export function Modal({ title, children, onClose, wide = false }: { title: string; children: ReactNode; onClose: () => void; wide?: boolean }) {
  const dialog = useRef<HTMLDialogElement>(null)
  useEffect(() => { const el = dialog.current; if (el && !el.open) el.showModal(); return () => { if (el?.open) el.close() } }, [])
  return <dialog className={wide ? 'modal wide' : 'modal'} ref={dialog} onCancel={(e) => { e.preventDefault(); onClose() }} aria-label={title} onClick={(e) => { if (e.target === e.currentTarget) onClose() }}><div className="modal-body"><div className="section-head"><h2>{title}</h2><button className="icon-btn" title="Close" onClick={onClose}><X size={18}/></button></div>{children}</div></dialog>
}
export function Confirm({ title, text, confirm = 'Confirm', onClose, onConfirm }: { title: string; text: string; confirm?: string; onClose: () => void; onConfirm: () => void }) {
  return <Modal title={title} onClose={onClose}><p className="muted">{text}</p><div className="modal-actions"><button className="btn" onClick={onClose} autoFocus>Cancel</button><button className="btn danger" onClick={() => { onConfirm(); onClose() }}>{confirm}</button></div></Modal>
}
export function Avatar({ account, className = '' }: { account?: Account; className?: string }) {
  const fallback = account?.model === 'slim' ? defaultSkins[1].image : defaultSkins[0].image
  return <span aria-hidden="true" className={`avatar ${className}`} style={{ backgroundImage: `url("${account?.skin || fallback}")` }} />
}
export function InstanceIcon({ entry, size = 42 }: { entry?: Instance; size?: number }) {
  return <span className="instance-icon" style={{ width: size, height: size, '--icon-color': entry?.color || 'var(--primary)' } as React.CSSProperties}>{entry?.icon ? <img src={entry.icon} alt=""/> : <Box size={Math.floor(size * .52)} strokeWidth={1.7}/>}</span>
}
export function Select({ children, ...props }: React.SelectHTMLAttributes<HTMLSelectElement>) {
  return <span className="select"><select {...props}>{children}</select><ChevronDown size={14} /></span>
}
export function Progress({ job, compact = false }: { job: Job; compact?: boolean }) {
  const percent = job.total ? Math.min(100, Math.floor(job.done / job.total * 100)) : job.status === 'completed' ? 100 : 0
  return <div className="progress"><div className="progress-info"><span>{job.error || job.task || job.status}</span><span>{job.total ? `${percent}%` : ''}</span></div><div className={'progress-track ' + (!job.total && currentJob(job.status) && job.status !== 'paused' ? 'indeterminate' : '')} role="progressbar" aria-label={job.task || job.status} aria-valuenow={job.total ? percent : undefined}><div style={{ width: `${percent}%` }}/></div>{!compact && job.total > 0 && <div className="progress-info"><span>{bytes(job.done)} / {bytes(job.total)}</span>{job.speed > 0 && <span>{bytes(job.speed)}/s · {duration(Math.max(0, job.total - job.done) / job.speed)} left</span>}</div>}</div>
}
export function Loading({ label = 'Loading' }: { label?: string }) { return <div className="loading" role="status"><LoaderCircle className="spin" size={22}/>{label}</div> }
export function Toasts() {
  const toasts = useLauncher((s) => s.toasts)
  const dismiss = useLauncher((s) => s.dismiss)
  return <div className="toasts" aria-live="polite">{toasts.map((t) => <div key={t.id} className={`toast ${t.style}`}>{t.style === 'error' ? <CircleAlert size={18}/> : t.style === 'success' ? <Check size={18}/> : <Info size={18}/>}<span>{t.text}</span>{t.retry && <button className="btn small" onClick={() => { dismiss(t.id); t.retry?.() }}>Retry</button>}<button className="icon-btn" onClick={() => dismiss(t.id)} title="Dismiss"><X size={15}/></button></div>)}</div>
}
