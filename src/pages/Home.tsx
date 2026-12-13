import { ArrowDownToLine, ArrowRight, Box, Clock3, Compass, Download, Globe, HardDrive, Layers3, Plus, ScanFace, Sparkles, Star } from 'lucide-react'
import { api, currentJob, duration, loaderName, requiresMinecraftAccount } from '../services/launcher'
import { activeAccount, perform, selectedInstance, useLauncher } from '../stores/launcher'
import { InstanceCard, NewInstanceCard, PlayButton } from '../components/instances'
import { PlayerSkin } from '../components/PlayerSkin'
import { Empty, Progress, Select } from '../components/ui'

export default function Home() {
  const { data, jobs, go, update } = useLauncher()
  const account = activeAccount(data)
  const instance = selectedInstance(data)
  const instances = data?.instances ?? []
  const task = jobs.find(j => j.instance === instance?.id && (currentJob(j.status) || j.status === 'failed' && !requiresMinecraftAccount(j.error)))
  const active = jobs.filter(j => currentJob(j.status) && j.status !== 'running')
  const latest = [...instances].filter(i => i.lastPlayed).sort((a,b) => b.lastPlayed-a.lastPlayed)[0]
  const onSelect = (id: string) => { if (data) void perform(() => update({ ...data.settings, selectedInstance: id }), undefined, false) }
  return <>
    <div className="home-heading"><div><h1>Home</h1><p>Your Minecraft control center</p></div><button className="btn small" onClick={() => go('downloads')}><Download size={16}/> Downloads {active.length > 0 && <span className="pip">{active.length}</span>}</button></div>
    <section className="hero">
      <div className="hero-art"/>
      <div className="hero-copy">
        <div className="hero-kicker"><Sparkles size={13}/> ECLIPE ARCANUM</div>
        <h2>{account ? <>Welcome back,<br/><em>{account.name}</em></> : <>Your World.<br/><em>Your Adventure.</em></>}</h2>
        <div className="hero-status">{account ? <><i className={account.kind === 'microsoft' ? 'green-dot' : 'amber-dot'}/>{account.kind === 'microsoft' ? 'Microsoft account' : 'Offline profile'}{data?.cosmetics.equipped?.Badges && <span className="meta-pill"><Star size={11}/> {data.cosmetics.equipped.Badges}</span>}</> : <button className="btn ghost small" onClick={() => go('accounts')}>Choose an account <ArrowRight size={14}/></button>}</div>
        <div className="hero-instance">
          <Box size={17}/>
          {instances.length ? <Select aria-label="Selected instance" value={instance?.id || ''} onChange={e => onSelect(e.target.value)}>{instances.map(i => <option key={i.id} value={i.id}>{i.name} · {i.version} · {loaderName(i.loader)}</option>)}</Select> : <button className="hero-new" onClick={() => go('new')}>Choose or create an instance <ArrowRight size={15}/></button>}
        </div>
        <div className="hero-actions"><PlayButton entry={instance} large/><button className="btn glass hero-icon" title="Edit skin" onClick={() => go('skins')}><ScanFace size={19}/></button><button className="btn glass hero-icon" title="Customize cosmetics" onClick={() => go('wardrobe')}><Sparkles size={19}/></button></div>
        {task && <Progress job={task} compact/>}
      </div>
      <div className="hero-player"><div className="player-platform"/><PlayerSkin account={account} cosmetics={data?.cosmetics}/><span className="preview-hint">Drag to rotate <span>·</span> Scroll to zoom</span></div>
    </section>
    <div className="stats-strip">
      <div><span className="stat-icon violet"><Layers3 size={18}/></span><span><small>Instances</small><strong>{instances.length}</strong></span></div>
      <div><span className="stat-icon blue"><Clock3 size={18}/></span><span><small>Total playtime</small><strong>{duration(instances.reduce((s,i) => s+i.playtime,0))}</strong></span></div>
      <div><span className="stat-icon gold"><Star size={18}/></span><span><small>Favorites</small><strong>{instances.filter(i => i.favorite).length}</strong></span></div>
      <div><span className="stat-icon green"><HardDrive size={18}/></span><span><small>Last played</small><strong>{latest?.name || '—'}</strong></span></div>
    </div>
    <section className="home-section"><div className="section-head"><div><h2>Your Instances</h2><p>Launch and manage your Minecraft setups.</p></div><div className="actions"><button className="btn small" onClick={() => go('import')}><ArrowDownToLine size={16}/> Import</button><button className="btn primary small" onClick={() => go('new')}><Plus size={16}/> New Instance</button></div></div>
      <div className="instance-grid">{instances.length ? [...instances].sort((a,b) => Number(b.favorite)-Number(a.favorite) || b.lastPlayed-a.lastPlayed).slice(0,3).map(entry => <InstanceCard entry={entry} key={entry.id}/>) : <NewInstanceCard action={() => go('new')}/>}</div>
    </section>
    <section className="dashboard-grid">
      <article className="panel"><div className="section-head"><h2>Active downloads</h2><button className="btn small ghost" onClick={() => go('downloads')}>View all <ArrowRight size={14}/></button></div>{active.length ? active.slice(0,2).map(job => <Progress key={job.id} job={job}/>) : <Empty title="Nothing downloading" icon={<Download size={20}/>}/>}</article>
      <article className="panel"><div className="section-head"><h2>Recently installed</h2><button className="btn small ghost" onClick={() => go('browse')}><Compass size={15}/> Browse</button></div>{data?.recentContent.length ? data.recentContent.map(c => <div className="simple-row" key={c.id}><Box size={15}/><strong>{c.title}</strong><span>{c.version}</span></div>) : <Empty title="No installed content yet" icon={<Box size={20}/>}/>}</article>
      <article className="panel"><div className="section-head"><h2>Minecraft News</h2><Globe size={18}/></div><p className="muted">Read release notes and updates from Minecraft.</p><button className="btn small" onClick={() => void perform(() => api('external',{ url: 'https://www.minecraft.net/updates' }), undefined, false)}>Minecraft updates <ArrowRight size={14}/></button></article>
      <article className="panel"><div className="section-head"><h2>Eclipe announcements</h2><Sparkles size={18}/></div><p className="muted">Eclipe Arcanum {data?.version}</p><button className="btn small" onClick={() => go('settings')}>Launcher information <ArrowRight size={14}/></button></article>
    </section>
  </>
}
