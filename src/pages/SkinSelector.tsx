import { Download, Pencil, ScanFace } from 'lucide-react'
import { useState } from 'react'
import { PlayerSkin, type Animation } from '../components/PlayerSkin'
import { PageHeading, Select } from '../components/ui'
import { api, saveAt } from '../services/launcher'
import { defaultSkins } from '../services/skins'
import { activeAccount, perform, useLauncher } from '../stores/launcher'

const animations: Animation[] = ['Idle', 'Walk', 'Run', 'Wave', 'Still']
const sides = ['front', 'back', 'side'] as const

export default function SkinSelector() {
  const data = useLauncher((state) => state.data)
  const go = useLauncher((state) => state.go)
  const account = activeAccount(data)
  const [selected, setSelected] = useState<(typeof defaultSkins)[number]>(defaultSkins[0])
  const [animation, setAnimation] = useState<Animation>('Idle')
  const [side, setSide] = useState<(typeof sides)[number]>('front')
  const [layers, setLayers] = useState(true)
  const [cape, setCape] = useState(true)
  const [applying, setApplying] = useState(false)

  async function apply() {
    setApplying(true)
    try {
      await perform(() => api('applySkin', { id: selected.id }), `${selected.name} applied`)
    } finally {
      setApplying(false)
    }
  }

  async function edit() {
    const response = await fetch(selected.image)
    if (!response.ok) throw new Error(`Could not load ${selected.name}`)
    const blob = await response.blob()
    const image = await new Promise<string>((resolve, reject) => {
      const reader = new FileReader()
      reader.onload = () => resolve(String(reader.result))
      reader.onerror = () => reject(reader.error)
      reader.readAsDataURL(blob)
    })
    await api('draft', { draft: { name: selected.name, image, model: selected.model } })
    await useLauncher.getState().load()
    go('editor')
  }

  async function exportSkin() {
    const path = await saveAt(`${selected.name}.png`, ['png'])
    if (path) await api('exportSkin', { id: selected.id, path })
  }

  return <>
    <PageHeading title="Skin Selector" icon={<ScanFace/>}/>
    <div className="studio-grid">
      <section className="panel form-stack" aria-labelledby="available-skins">
        <div className="section-head"><h2 id="available-skins">Skin library</h2></div>
        <div className="skin-library">
          {defaultSkins.map((skin) => <button key={skin.id} type="button" className="skin-tile"
            aria-pressed={selected.id === skin.id} onClick={() => setSelected(skin)}>
            <span className="skin-preview" style={{ backgroundImage: `url("${skin.image}")` }}/>
            <strong>{skin.name}</strong>
            <small>{skin.description}</small>
          </button>)}
        </div>
      </section>
      <section className="panel studio-stage" aria-labelledby="skin-preview-title">
        <div className="section-head"><h2 id="skin-preview-title">{selected.name}</h2></div>
        <div className="stage">
          <PlayerSkin account={account} skin={selected.image} model={selected.model} animation={animation} layers={layers}
            side={side} cape={cape ? undefined : ''} cosmetics={data?.cosmetics} spin={false}/>
        </div>
        <div className="filter-bar">
          <Select aria-label="Skin animation" value={animation} onChange={e => setAnimation(e.target.value as Animation)}>
            {animations.map(option => <option key={option}>{option}</option>)}
          </Select>
          <Select aria-label="Camera view" value={side} onChange={e => setSide(e.target.value as typeof side)}>
            {sides.map(option => <option key={option}>{option}</option>)}
          </Select>
        </div>
        <div className="actions">
          <label className="check"><input type="checkbox" checked={layers} onChange={e => setLayers(e.target.checked)}/> Outer layer</label>
          <label className="check"><input type="checkbox" checked={cape} onChange={e => setCape(e.target.checked)}/> Cape</label>
        </div>
        <div className="actions studio-actions">
          <button type="button" className="btn primary" disabled={!account || applying} onClick={() => void apply()}>
            {applying ? 'Applying…' : 'Apply Skin'}
          </button>
          <button type="button" className="btn" onClick={() => void perform(edit, undefined, false)}><Pencil size={15}/> Edit</button>
          <button type="button" className="btn" onClick={() => void perform(exportSkin, undefined, false)}><Download size={15}/> Export</button>
        </div>
      </section>
    </div>
  </>
}
