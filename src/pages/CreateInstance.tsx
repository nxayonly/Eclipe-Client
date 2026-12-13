import { ArrowLeft, ArrowRight, Box, Check, Download, FolderInput, Layers3, Plus } from 'lucide-react'
import { useState } from 'react'
import { api, loaderName } from '../services/launcher'
import { perform, useLauncher } from '../stores/launcher'
import { InstanceAdvanced, InstanceAppearance, LoaderPicker, newInstance, VersionPicker } from '../components/InstanceForm'
import { InstanceIcon, PageHeading } from '../components/ui'
import type { Instance } from '../types'

const steps = ['Setup type','Appearance','Minecraft','Mod loader','Java & memory','Review']
export default function CreateInstance() {
  const { go, data } = useLauncher()
  const [step,setStep] = useState(0)
  const [busy,setBusy] = useState(false)
  const [value,setValue] = useState<Instance>({ ...newInstance, version:data?.settings.defaultVersion ?? '',loader:data?.settings.defaultLoader || 'vanilla' })
  const change = (patch: Partial<Instance>) => setValue(v => ({ ...v,...patch }))
  const allowed = step === 1 ? value.name.trim().length > 0 : step === 2 ? !!value.version : step === 3 ? value.loader === 'vanilla' || !!value.loaderVersion : true
  const create = async () => {
    setBusy(true)
    const entry = await perform(() => api<Instance>('addInstance',{ instance:value }), 'Instance created')
    if (entry) {
      await perform(() => api('repair',{ id:entry.id }))
      go('detail',entry.id)
    }
    setBusy(false)
  }
  return <><PageHeading title="New Instance" subtitle="Set up a separate Minecraft installation." icon={<Plus/>} actions={<button className="btn" onClick={() => go('instances')}><ArrowLeft size={16}/> Instances</button>}/>
    <div className="wizard"><div className="wizard-steps">{steps.map((name,index) => <button key={name} className={index===step?'active':''} disabled={index>step} onClick={() => setStep(index)}><span>{index<step?<Check size={14}/>:index+1}</span>{name}</button>)}</div>
    <section className="panel wizard-panel"><div className="section-head"><div><h2>{steps[step]}</h2><p>Step {step+1} of {steps.length}</p></div></div>
      {step===0 && <div className="setup-choices">
        <button onClick={() => setStep(1)}><Box/><strong>Custom Setup</strong><span>Pick your version, loader and runtime.</span><ArrowRight size={16}/></button>
        <button onClick={() => go('import')}><FolderInput/><strong>Import Instance</strong><span>Restore a pack or local installation.</span><ArrowRight size={16}/></button>
        <button onClick={() => go('browse','modpack')}><Layers3/><strong>Modrinth Modpack</strong><span>Download a published modpack.</span><ArrowRight size={16}/></button>
      </div>}
      {step===1 && <InstanceAppearance value={value} change={change}/>}
      {step===2 && <VersionPicker value={value} change={change}/>}
      {step===3 && <LoaderPicker value={value} change={change}/>}
      {step===4 && <InstanceAdvanced value={value} change={change} custom/>}
      {step===5 && <div className="form-stack"><div className="simple-row"><InstanceIcon entry={value} size={56}/><div><h2>{value.name}</h2><p className="muted">Minecraft {value.version} · {loaderName(value.loader)} {value.loaderVersion}</p></div></div><dl className="facts"><dt>Memory</dt><dd>{value.minRam || data?.settings.minRam}–{value.maxRam || data?.settings.maxRam} MB</dd><dt>Java</dt><dd>{value.java || 'Automatic'}</dd><dt>Game directory</dt><dd>{value.customDirectory || 'Managed by Eclipe'}</dd></dl></div>}
      <div className="modal-actions"><button className="btn" onClick={() => step ? setStep(step-1) : go('instances')}>{step ? 'Back' : 'Cancel'}</button>{step>0 && (step===5 ? <button className="btn primary" disabled={busy} onClick={() => void create()}><Download size={17}/> {busy?'Creating…':'Create Instance'}</button> : <button className="btn primary" disabled={!allowed} onClick={() => setStep(step+1)}>Continue <ArrowRight size={16}/></button>)}</div>
    </section></div></>
}
