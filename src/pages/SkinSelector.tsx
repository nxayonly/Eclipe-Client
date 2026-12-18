import { Download, ImagePlus, Link2, Pencil, Plus, ScanFace, Star, Trash2 } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { PlayerSkin, type Animation } from '../components/PlayerSkin'
import { Confirm, Empty, Modal, PageHeading, SearchBox, Select } from '../components/ui'
import { api, pick, saveAt } from '../services/launcher'
import { defaultSkins } from '../services/skins'
import { activeAccount, perform, useLauncher } from '../stores/launcher'
import type { Skin } from '../types'

const animations: Animation[] = ['Idle', 'Walk', 'Run', 'Wave', 'Still']
const sides = ['front', 'back', 'side'] as const
const activeProfileId = 'active-profile'

async function skinDataUrl(source: string) {
  if (source.startsWith('data:')) return source
  const image = new Image()
  if (source.startsWith('https:')) image.crossOrigin = 'anonymous'
  image.src = source
  try {
    await image.decode()
  } catch {
    throw new Error('Could not load the skin texture')
  }
  const canvas = document.createElement('canvas')
  canvas.width = image.naturalWidth
  canvas.height = image.naturalHeight
  const context = canvas.getContext('2d')
  if (!context) throw new Error('Could not open the skin texture')
  context.drawImage(image, 0, 0)
  return canvas.toDataURL('image/png')
}

export default function SkinSelector() {
  const data = useLauncher((state) => state.data)
  const go = useLauncher((state) => state.go)
  const account = activeAccount(data)
  const [selectedId, setSelectedId] = useState(activeProfileId)
  const [search, setSearch] = useState('')
  const [favoritesOnly, setFavoritesOnly] = useState(false)
  const [modelOverride, setModelOverride] = useState<Skin['model']>()
  const [animation, setAnimation] = useState<Animation>('Idle')
  const [side, setSide] = useState<(typeof sides)[number]>('front')
  const [layers, setLayers] = useState(true)
  const [cape, setCape] = useState(true)
  const [applying, setApplying] = useState(false)
  const [dialog, setDialog] = useState<'import' | 'rename' | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [deleting, setDeleting] = useState<Skin | null>(null)

  const accountModel = account?.model ?? 'default'
  const accountImage = account?.skin || defaultSkins[accountModel === 'slim' ? 1 : 0].image
  const activeProfile: Skin = {
    id: activeProfileId, name: 'Active profile', image: accountImage, model: accountModel, favorite: false,
  }
  const savedSkins = data?.skins ?? []
  const builtin = defaultSkins.find(skin => skin.id === selectedId)
  const saved = savedSkins.find(skin => skin.id === selectedId)
  const selected = builtin ?? saved ?? activeProfile
  const model = modelOverride ?? selected.model
  const name = selected.id === activeProfileId ? account?.name ?? 'Player preview' : selected.name
  const library = [
    activeProfile,
    ...defaultSkins.map(skin => ({ ...skin, favorite: false })),
    ...savedSkins,
  ].filter(skin =>
    skin.name.toLowerCase().includes(search.trim().toLowerCase()) && (!favoritesOnly || skin.favorite))

  function select(id: string) {
    setSelectedId(id)
    setModelOverride(undefined)
  }

  async function addSkin(source: { path?: string; url?: string; image?: string }, title: string, skinModel?: Skin['model']) {
    const skin = await api<Skin>('addSkin', { ...source, name: title, model: skinModel })
    setSearch('')
    setFavoritesOnly(false)
    select(skin.id)
    return skin
  }

  async function upload() {
    const path = await perform(() => pick('Choose Minecraft skin', ['png']), undefined, false)
    if (!path) return
    const title = path.split(/[\\/]/).pop()?.replace(/\.png$/i, '') || 'Uploaded skin'
    await perform(() => addSkin({ path }, title), 'Skin uploaded')
  }

  function saveAccountSkin() {
    if (!account) return
    void perform(async () => {
      const source = accountImage.startsWith('https:') ? { url: accountImage } : { image: await skinDataUrl(accountImage) }
      return addSkin(source, `${account.name} skin`, accountModel)
    }, 'Account skin saved')
  }

  async function submitDialog(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (submitting) return
    const form = new FormData(event.currentTarget)
    const title = String(form.get('name')).trim()
    const url = String(form.get('url') ?? '').trim()
    setSubmitting(true)
    try {
      const done = await perform(async () => {
        if (dialog === 'import') await addSkin({ url }, title)
        if (dialog === 'rename' && saved) await api('editSkin', { id: saved.id, name: title })
        return true
      }, dialog === 'import' ? 'Skin imported' : 'Skin renamed')
      if (done) setDialog(null)
    } finally {
      setSubmitting(false)
    }
  }

  async function apply() {
    if (!account || selected.id === activeProfileId || applying) return
    setApplying(true)
    try {
      await perform(async () => {
        if (saved && saved.model !== model) await api('editSkin', { id: saved.id, model })
        await api('applySkin', { id: selected.id })
      }, `${name} applied`)
    } finally {
      setApplying(false)
    }
  }

  async function edit() {
    const image = await skinDataUrl(selected.image)
    await api('draft', { draft: { name, image, model } })
    await useLauncher.getState().load()
    go('editor')
  }

  async function exportSkin() {
    const path = await saveAt(`${name}.png`, ['png'])
    if (path) await api('exportSkin', { id: selected.id, path })
  }

  return <>
    <PageHeading title="Skin Selector" subtitle="Organize your skins and preview your player in 3D." icon={<ScanFace/>}
      actions={<button type="button" className="btn primary" onClick={() => go('editor')}><Plus size={17}/> Create Skin</button>}/>
    <div className="studio-grid">
      <section className="panel form-stack" aria-labelledby="available-skins">
        <div className="section-head">
          <h2 id="available-skins">Skin library</h2>
          <button type="button" className="icon-btn" title="Favorite skins only" aria-label="Favorite skins only"
            aria-pressed={favoritesOnly} onClick={() => setFavoritesOnly(!favoritesOnly)}>
            <Star size={18} fill={favoritesOnly ? 'currentColor' : 'none'}/>
          </button>
        </div>
        <SearchBox value={search} onChange={setSearch} placeholder="Search skins"/>
        <div className="actions">
          <button type="button" className="btn small" onClick={() => void upload()}><ImagePlus size={15}/> Upload</button>
          <button type="button" className="btn small" onClick={() => setDialog('import')}><Link2 size={15}/> Import URL</button>
          <button type="button" className="btn small" disabled={!account} onClick={saveAccountSkin}>Save account skin</button>
        </div>
        <div className="skin-library">
          {library.map(skin => <button key={skin.id} type="button" className="skin-tile"
            aria-pressed={selected.id === skin.id} onClick={() => select(skin.id)}>
            <span className="skin-preview"><img src={skin.image} alt=""/></span>
            <strong>{skin.name}{skin.favorite && <Star size={12} fill="currentColor"/>}</strong>
            {skin.id !== activeProfileId && <small>{skin.model === 'slim' ? 'Slim arms' : 'Classic arms'}</small>}
          </button>)}
        </div>
        {!library.length && <Empty title="No matching skins"/>}
      </section>
      <section className="panel studio-stage" aria-labelledby="skin-preview-title">
        <div className="section-head">
          <div>
            <h2 id="skin-preview-title">{name}</h2>
            <p>{model === 'slim' ? 'Alex slim model' : 'Steve classic model'}</p>
          </div>
          {saved && <button type="button" className="icon-btn" title="Toggle favorite" aria-label="Toggle favorite"
            aria-pressed={saved.favorite} onClick={() => void perform(() => api('editSkin', { id: saved.id, favorite: !saved.favorite }))}>
            <Star size={18} fill={saved.favorite ? 'currentColor' : 'none'}/>
          </button>}
        </div>
        <div className="stage">
          <PlayerSkin account={account} skin={selected.image} model={model} animation={animation} layers={layers}
            side={side} cape={cape ? undefined : ''} cosmetics={data?.cosmetics} spin={false}/>
        </div>
        <div className="filter-bar">
          <Select aria-label="Skin model" value={model} disabled={!!builtin} onChange={e => setModelOverride(e.target.value as Skin['model'])}>
            <option value="default">Steve</option><option value="slim">Alex slim</option>
          </Select>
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
          <button type="button" className="btn primary" disabled={!account || selected.id === activeProfileId || applying} onClick={() => void apply()}>
            {applying ? 'Applying…' : 'Apply Skin'}
          </button>
          <button type="button" className="btn" onClick={() => void perform(edit, undefined, false)}><Pencil size={15}/> Edit</button>
          <button type="button" className="btn" disabled={selected.id === activeProfileId} onClick={() => void perform(exportSkin, undefined, false)}><Download size={15}/> Export</button>
          {saved && <>
            <button type="button" className="btn small" onClick={() => setDialog('rename')}>Rename</button>
            <button type="button" className="btn small" onClick={() => void perform(() => addSkin({ image: saved.image }, `${saved.name} Copy`, model), 'Skin duplicated')}>Duplicate</button>
            <button type="button" className="icon-btn danger-text" title="Delete skin" aria-label="Delete skin" onClick={() => setDeleting(saved)}>
              <Trash2 size={16}/>
            </button>
          </>}
        </div>
      </section>
    </div>
    {dialog && <Modal title={dialog === 'rename' ? 'Rename skin' : 'Import a skin from URL'} onClose={() => { if (!submitting) setDialog(null) }}>
      <form className="form-stack" onSubmit={submitDialog}>
        <label>Name<input name="name" required maxLength={80} defaultValue={dialog === 'rename' ? saved?.name : ''} autoFocus/></label>
        {dialog === 'import' && <label>HTTPS skin URL<input name="url" required type="url" placeholder="https://textures.minecraft.net/texture/…"/></label>}
        <div className="modal-actions"><button type="submit" className="btn primary" disabled={submitting}>Save skin</button></div>
      </form>
    </Modal>}
    {deleting && <Confirm title={`Delete ${deleting.name}?`} text="This removes the saved skin from your library." confirm="Delete skin"
      onClose={() => setDeleting(null)} onConfirm={() => void perform(async () => {
        await api('deleteSkin', { id: deleting.id })
        select(activeProfileId)
      }, 'Skin removed')}/>}
  </>
}
