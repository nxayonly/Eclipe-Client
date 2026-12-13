import { ArrowDownToLine, CheckCircle2, CircleAlert, Download, Pause, Play, RotateCcw, Trash2, X } from 'lucide-react'
import { useState } from 'react'
import { api, bytes, currentJob, date, requiresMinecraftAccount } from '../services/launcher'
import { perform, useLauncher } from '../stores/launcher'
import { Confirm, Empty, PageHeading, Progress } from '../components/ui'
import type { Job } from '../types'

function DownloadRow({ job }: { job: Job }) {
  const command=(op:string)=>void perform(()=>api(op,{ id:job.id }))
  const account=useLauncher(s=>s.data?.launchAccount)
  const go=useLauncher(s=>s.go)
  const accountBlocked=account!=='ready'&&requiresMinecraftAccount(job.error)
  const active=currentJob(job.status)
  const running=job.status==='running'
  return <article className="download-row"><div className="resource-row"><span className="row-icon">{job.status==='completed'?<CheckCircle2 size={20}/>:job.error?<CircleAlert size={20}/>:<ArrowDownToLine size={20}/>}</span><div className="row-description"><strong>{job.label}</strong><span>{job.status} · {date(job.updated)}</span></div>{active&&!running&&<><button className="icon-btn" title={job.status==='paused'?'Resume':'Pause'} onClick={()=>command(job.status==='paused'?'resume':'pause')}>{job.status==='paused'?<Play size={17}/>:<Pause size={17}/>}</button><button className="icon-btn danger-text" title="Cancel" onClick={()=>command('cancel')}><X size={18}/></button></>}{!active&&job.status!=='completed'&&(accountBlocked?<button className="btn small" onClick={()=>go('accounts')}>Open Accounts</button>:<button className="btn small" onClick={()=>command('retry')}><RotateCcw size={16}/> Retry</button>)}</div><Progress job={job}/></article>
}
export default function Downloads() {
  const { jobs,go }=useLauncher()
  const [clear,setClear]=useState(false)
  const active=jobs.filter(j=>currentJob(j.status))
  const history=jobs.filter(j=>!currentJob(j.status))
  return <><PageHeading title="Downloads" subtitle="Track Minecraft installations and content downloads." icon={<Download/>} actions={<><button className="btn" onClick={()=>go('settings')}>Network settings</button><button className="btn" disabled={!history.length} onClick={()=>setClear(true)}><Trash2 size={16}/> Clear history</button></>}/>
    <div className="stats-strip"><div><span className="stat-icon violet"><Download size={18}/></span><span><small>Active tasks</small><strong>{active.length}</strong></span></div><div><span className="stat-icon blue"><ArrowDownToLine size={18}/></span><span><small>Current throughput</small><strong>{bytes(active.reduce((s,j)=>s+j.speed,0))}/s</strong></span></div><div><span className="stat-icon green"><CheckCircle2 size={18}/></span><span><small>Completed</small><strong>{history.filter(j=>j.status==='completed').length}</strong></span></div></div>
    <div className="panel form-stack"><h2>Active and queued</h2>{active.length?active.map(job=><DownloadRow key={job.id} job={job}/>):<Empty title="No active downloads" icon={<Download/>}/>}</div>
    <div className="panel form-stack"><h2>Download history</h2>{history.length?history.map(job=><DownloadRow key={job.id} job={job}/>):<Empty title="No download history"/>}</div>
    {clear&&<Confirm title="Clear download history?" text="This removes finished task records. Game and content files stay installed." confirm="Clear history" onClose={()=>setClear(false)} onConfirm={()=>void perform(()=>api('clearDownloads'),'Download history cleared')}/>}
  </>
}
