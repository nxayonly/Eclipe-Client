import { useEffect, useState } from 'react'
import { ArrowLeft, ArrowRight, Box, Compass, Download, ExternalLink, Layers3, Star } from 'lucide-react'
import { api, categories, loaderName, loaders } from '../services/launcher'
import { perform, useLauncher } from '../stores/launcher'
import { Empty, Loading, Modal, PageHeading, SearchBox, Select } from '../components/ui'
import type { Instance, Project, ProjectHit, ProjectVersion } from '../types'

type HitList = { hits:ProjectHit[]; total_hits:number }
type Confirmed = { title:string; project:string; version:string }
type InstallSelection = { id:string; title:string; version?:string; kind:string }
export default function BrowseContent({ targetInstance, onBack, initialCategory, initialInstall }: {
  targetInstance?: Instance; onBack?: () => void; initialCategory?: keyof typeof categories; initialInstall?: InstallSelection
}) {
  const { browseTarget,data,go,notify }=useLauncher()
  const source=targetInstance ?? data?.instances.find(i=>i.id===browseTarget)
  const [category,setCategory]=useState<keyof typeof categories>(initialCategory ?? (browseTarget==='modpack'?'modpack':'mod'))
  const [query,setQuery]=useState('')
  const [game,setGame]=useState(source?.version || '')
  const [loader,setLoader]=useState(source?.loader && source.loader !== 'vanilla' ? source.loader : '')
  const [client,setClient]=useState('')
  const [server,setServer]=useState('')
  const [license,setLicense]=useState('')
  const [sort,setSort]=useState('relevance')
  const [offset,setOffset]=useState(0)
  const [result,setResult]=useState<HitList>()
  const [busy,setBusy]=useState(false)
  const [error,setError]=useState('')
  const [refresh,setRefresh]=useState(0)
  const [detail,setDetail]=useState('')
  const [install,setInstall]=useState(initialInstall)
  const [instance,setInstance]=useState(source?.id || data?.instances[0]?.id || '')
  const [plan,setPlan]=useState<Confirmed[]|null>(null)
  const [working,setWorking]=useState(false)
  useEffect(()=>{
    if(detail)return
    let live=true
    const timer=setTimeout(()=>{
      setBusy(true);setError('')
      const searchGame = targetInstance && category !== 'mod' && game === targetInstance.version ? '' : game
      void api<HitList>('search',{ search:{ query,category,game:searchGame,loader:category==='mod'?loader:'',client,server,license,sort,offset } }).then(rows=>{if(live)setResult(rows)}).catch(e=>{if(live)setError(String(e))}).finally(()=>{if(live)setBusy(false)})
    },260)
    return ()=>{live=false;clearTimeout(timer)}
  },[query,category,game,loader,client,server,license,sort,offset,detail,refresh])
  function showInstall(id:string,title:string,kind:string,version?:string){setPlan(null);setInstall({ id,title,kind,version })}
  async function run(){
    if(!install)return
    setWorking(true)
    if(install.kind==='modpack'){
      const key=await perform(()=>api<string>('pack',{ project:install.id,version:install.version || '' }))
      if(key){setInstall(undefined);go('downloads')}
    }else if(!plan){
      const rows=await perform(()=>api<Confirmed[]>('installPlan',{ id:instance,project:install.id,version:install.version || '' }),undefined,false)
      if(rows)setPlan(rows)
    }else{
      const key=await perform(()=>api<string>('install',{ id:instance,project:install.id,version:install.version || '' }))
      if(key){
        if(targetInstance){
          notify(`Installing ${install.title} into ${targetInstance.name}…`,'info')
          setInstall(undefined)
        }else{
          setInstall(undefined);go('downloads')
        }
      }
    }
    setWorking(false)
  }
  function filter<T>(setter:(v:T)=>void,value:T){setter(value);setOffset(0)}
  const categoryEntries = Object.entries(categories).filter(([k]) => !targetInstance || k !== 'modpack')
  return <>
    {detail?<ProjectDetail id={detail} back={()=>setDetail('')} install={showInstall}/>:<>
      {targetInstance ? <div className="section-head"><div><h2>Browse Content</h2><p className="muted">Adding directly to {targetInstance.name} · {targetInstance.version} · {loaderName(targetInstance.loader)}</p></div>{onBack&&<button className="btn small" onClick={onBack}><ArrowLeft size={15}/> Back to Content</button>}</div> : <PageHeading title="Browse Content" subtitle={source?`Compatible content for ${source.name}`:'Discover projects from Modrinth.'} icon={<Compass/>}/>}
      <div className="tabs">{categoryEntries.map(([key,label])=><button key={key} className={category===key?'selected':''} onClick={()=>filter(setCategory,key as keyof typeof categories)}>{label}</button>)}</div>
      <div className="filter-bar browse-filters"><SearchBox value={query} onChange={v=>filter(setQuery,v)} placeholder="Search Modrinth projects"/><input aria-label="Minecraft version" value={game} placeholder="Game version" onChange={e=>filter(setGame,e.target.value)}/><Select aria-label="Filter by loader" value={loader} onChange={e=>filter(setLoader,e.target.value)}><option value="">Any loader</option>{loaders.filter(l=>l!=='vanilla').map(l=><option value={l} key={l}>{loaderName(l)}</option>)}</Select><Select aria-label="Sort projects" value={sort} onChange={e=>filter(setSort,e.target.value)}><option value="relevance">Relevance</option><option value="downloads">Downloads</option><option value="follows">Popularity</option><option value="updated">Recently updated</option><option value="newest">Newest</option></Select></div>
      <div className="filter-bar advanced-browse"><Select aria-label="Client-side support" value={client} onChange={e=>filter(setClient,e.target.value)}><option value="">Any client support</option>{['required','optional','unsupported'].map(v=><option key={v} value={v}>Client {v}</option>)}</Select><Select aria-label="Server-side support" value={server} onChange={e=>filter(setServer,e.target.value)}><option value="">Any server support</option>{['required','optional','unsupported'].map(v=><option key={v} value={v}>Server {v}</option>)}</Select><input aria-label="License" value={license} placeholder="License ID (e.g. MIT)" onChange={e=>filter(setLicense,e.target.value)}/></div>
      {error?<div className="notice error">{error}<button className="btn small" onClick={()=>setRefresh(v=>v+1)}>Retry</button></div>:busy&&!result?<Loading label="Searching Modrinth"/>:result?.hits.length?<><div className="section-head browse-count"><p>{result.total_hits.toLocaleString()} results</p>{busy&&<span className="muted">Updating…</span>}</div><div className="project-grid">{result.hits.map(hit=><article className="project-card" key={hit.project_id}><button className="project-title" onClick={()=>setDetail(hit.project_id)}><span className="row-icon">{hit.icon_url?<img src={hit.icon_url} alt=""/>:<Layers3 size={23}/>}</span><span><strong>{hit.title}</strong><small>by {hit.author}</small></span></button><p>{hit.description}</p><div className="project-tags">{hit.categories.slice(0,3).map(c=><span className="meta-pill" key={c}>{c}</span>)}</div><div className="project-footer"><span title="Downloads"><Download size={13}/>{Intl.NumberFormat(undefined,{ notation:'compact' }).format(hit.downloads)}</span><span title="Followers"><Star size={13}/>{Intl.NumberFormat(undefined,{ notation:'compact' }).format(hit.follows)}</span><button className="btn small primary" onClick={()=>showInstall(hit.project_id,hit.title,hit.project_type)}>Install</button></div></article>)}</div><div className="pagination"><button className="btn small" disabled={!offset || busy} onClick={()=>setOffset(v=>Math.max(v-18,0))}><ArrowLeft size={15}/> Previous</button><span>Page {offset/18+1} of {Math.ceil(result.total_hits/18)}</span><button className="btn small" disabled={offset+18>=result.total_hits || busy} onClick={()=>setOffset(v=>v+18)}>Next <ArrowRight size={15}/></button></div></>:<Empty title="No matching projects" text="Try another search or change the filters."/>}
    </>}
    {install&&<Modal title={`Install ${install.title}`} onClose={()=>setInstall(undefined)}><div className="form-stack">
      {install.kind==='modpack'?<p className="muted">This modpack will be downloaded, verified and imported into a new isolated instance.</p>:!data?.instances.length?<Empty title="Create an instance first" action={<button className="btn primary" onClick={()=>go('new')}>New Instance</button>}/>:targetInstance?<p className="muted">Installing into <strong>{targetInstance.name}</strong> ({targetInstance.version} · {loaderName(targetInstance.loader)}).</p>:<label>Target instance<Select value={instance} onChange={e=>{setInstance(e.target.value);setPlan(null)}}>{data.instances.map(i=><option value={i.id} key={i.id}>{i.name} · {i.version} · {loaderName(i.loader)}</option>)}</Select></label>}
      {plan&&<div className="form-stack"><h3>Install summary</h3>{plan.map(row=><div className="simple-row" key={row.project}><Box size={16}/><strong>{row.title}</strong><span>{row.version}</span></div>)}</div>}
      <div className="modal-actions"><button className="btn" onClick={()=>setInstall(undefined)}>Cancel</button><button className="btn primary" disabled={working || install.kind!=='modpack'&&!instance} onClick={()=>void run()}>{working?'Working…':install.kind==='modpack'||plan?'Install':'Check compatibility'}</button></div>
    </div></Modal>}
  </>
}
function ProjectDetail({ id,back,install }:{ id:string;back:()=>void;install:(id:string,title:string,kind:string,version?:string)=>void }) {
  const [project,setProject]=useState<Project>()
  const [versions,setVersions]=useState<ProjectVersion[]>([])
  const [error,setError]=useState('')
  const [selected,setSelected]=useState<ProjectVersion>()
  const [tab,setTab]=useState('Description')
  useEffect(()=>{void api<Project>('project',{ id }).then(p=>{setProject(p);return api<ProjectVersion[]>('projectVersions',{ id,category:p.project_type })}).then(setVersions).catch(e=>setError(String(e)))},[id])
  if(error)return <div className="notice error">{error}<button className="btn small" onClick={back}>Back</button></div>
  if(!project)return <Loading label="Loading project"/>
  const banner=project.gallery.find(image=>image.featured)
  return <><button className="btn ghost breadcrumb" onClick={back}><ArrowLeft size={16}/> Browse Modrinth</button><section className="project-detail-hero" style={banner?{ backgroundImage:`linear-gradient(90deg,#0b0818ef,#0b08186b),url("${banner.url}")` }:undefined}><span className="row-icon big">{project.icon_url?<img src={project.icon_url} alt=""/>:<Box size={34}/>}</span><div><h1>{project.title}</h1><p>{project.description}</p></div><button className="btn primary" onClick={()=>install(id,project.title,project.project_type)}><Download size={17}/> Install</button></section>
    <div className="tabs">{['Description','Versions','Gallery'].map(v=><button className={tab===v?'selected':''} onClick={()=>setTab(v)} key={v}>{v}</button>)}</div>
    {tab==='Description'&&<div className="panel form-stack"><div className="actions"><span className="meta-pill">{project.license?.name || project.license?.id || 'License unavailable'}</span>{[project.source_url,project.wiki_url,project.issues_url].filter((v):v is string=>!!v).map((url,i)=><button key={url} className="btn small" onClick={()=>void perform(()=>api('external',{ url }),undefined,false)}><ExternalLink size={14}/> {i===0?'Project link':new URL(url).hostname}</button>)}</div><div className="markdown-text">{project.body.replace(/!\[[^\]]*\]\([^)]*\)/g,'').trim()}</div></div>}
    {tab==='Versions'&&<div className="panel form-stack">{versions.slice(0,100).map(v=><div className="resource-row" key={v.id}><div className="row-description"><strong>{v.name}</strong><span>{v.game_versions.join(', ')} · {v.loaders.join(', ')} · {v.version_type}</span></div><button className="btn small" onClick={()=>setSelected(v)}>Changelog</button><button className="btn small primary" onClick={()=>install(id,project.title,project.project_type,v.id)}>Install</button></div>)}</div>}
    {tab==='Gallery'&&(project.gallery.length?<div className="gallery">{project.gallery.map(img=><img key={img.url} src={img.url} alt={img.title || project.title}/>)}</div>:<Empty title="No images published"/>)}
    {selected&&<Modal title={selected.name} onClose={()=>setSelected(undefined)} wide><p className="markdown-text">{selected.changelog || 'No changelog provided.'}</p>{selected.dependencies.length>0&&<div className="form-stack"><h3>Dependencies</h3>{selected.dependencies.map((dep,i)=><p className="muted" key={i}>{dep.dependency_type} · {dep.project_id || 'Version reference'}</p>)}</div>}</Modal>}
  </>
}
