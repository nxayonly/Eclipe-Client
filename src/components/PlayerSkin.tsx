import { useEffect, useRef, useState } from 'react'
import { SkinViewer, IdleAnimation, RunningAnimation, WalkingAnimation, WaveAnimation } from 'skinview3d'
import { BoxGeometry, Group, Mesh, MeshStandardMaterial, RingGeometry } from 'three'
import { Crosshair, RotateCcw, RotateCw, UserRound } from 'lucide-react'
import { capes } from '../services/capes'
import { defaultSkins } from '../services/skins'
import { useLauncher } from '../stores/launcher'
import type { Account, CosmeticConfig } from '../types'

export const defaultSkin = defaultSkins[0].image
export type Animation = 'Idle' | 'Walk' | 'Run' | 'Wave' | 'Still'
type CameraSide = 'front' | 'back' | 'side'
const animations = { Idle: IdleAnimation, Walk: WalkingAnimation, Run: RunningAnimation, Wave: WaveAnimation }

function resetCamera(viewer: SkinViewer, side: CameraSide) {
  viewer.resetCameraPose()
  const position = viewer.camera.position
  if (side === 'back') { position.x *= -1; position.z *= -1 }
  if (side === 'side') { position.x = position.z; position.z = 0 }
  viewer.controls.update()
}

export function PlayerSkin({ account, skin, model, cape, cosmetics, animation = 'Idle', layers = true, side = 'front', visibleParts, controls = true, spin = true }: {
  account?: Account; skin?: string; model?: 'default' | 'slim'; cape?: string; cosmetics?: CosmeticConfig; animation?: Animation;
  layers?: boolean; side?: CameraSide; controls?: boolean; spin?: boolean; visibleParts?: string[]
}) {
  const wrap = useRef<HTMLDivElement>(null)
  const canvas = useRef<HTMLCanvasElement>(null)
  const viewer = useRef<SkinViewer | null>(null)
  const [failed, setFailed] = useState(false)
  const [rotate, setRotate] = useState(spin)
  const settings = useLauncher(s => s.data?.settings)
  const motion = (settings?.motion ?? true) && !matchMedia('(prefers-reduced-motion: reduce)').matches
  useEffect(() => {
    if (!canvas.current || !wrap.current) return
    const node = wrap.current
    let preview: SkinViewer
    try {
      preview = new SkinViewer({ canvas: canvas.current, zoom: .83, fov: 46, pixelRatio: settings?.lowPerformance ? 1 : Math.min(devicePixelRatio, 1.7) })
    } catch { setFailed(true); return }
    viewer.current = preview
    preview.globalLight.intensity = 2.9
    preview.cameraLight.intensity = 1.1
    preview.controls.enableDamping = true
    const resize = new ResizeObserver(() => preview.setSize(Math.max(1, node.clientWidth), Math.max(1, node.clientHeight)))
    resize.observe(node)
    let intersecting = true
    const update = () => {
      const gameInForeground = !document.hasFocus() && useLauncher.getState().jobs.some(job => job.status === 'running')
      preview.renderPaused = document.hidden || !intersecting || gameInForeground
    }
    const intersection = new IntersectionObserver(([entry]) => { intersecting = entry.isIntersecting; update() })
    intersection.observe(node)
    const unsubscribe = useLauncher.subscribe((state, previous) => { if (state.jobs !== previous.jobs) update() })
    document.addEventListener('visibilitychange', update)
    window.addEventListener('focus', update)
    window.addEventListener('blur', update)
    update()
    return () => {
      unsubscribe()
      resize.disconnect()
      intersection.disconnect()
      document.removeEventListener('visibilitychange', update)
      window.removeEventListener('focus', update)
      window.removeEventListener('blur', update)
      preview.dispose()
      viewer.current = null
    }
  }, [settings?.lowPerformance])
  useEffect(() => {
    const preview = viewer.current
    if (!preview) return
    let current = true
    const selectedModel = model || account?.model || 'default'
    const fallback = selectedModel === 'slim' ? defaultSkins[1].image : defaultSkin
    const source = skin || account?.skin || fallback
    const image = new Image()
    if (source.startsWith('https:')) image.crossOrigin = 'anonymous'
    image.onload = () => { if (current && !preview.disposed) { try { preview.loadSkin(image, { model: selectedModel }); preview.render() } catch { void preview.loadSkin(fallback, { model: selectedModel }).catch(() => setFailed(true)) } } }
    image.onerror = () => { if (current && !preview.disposed) void preview.loadSkin(fallback, { model: selectedModel }).catch(() => setFailed(true)) }
    image.src = source
    return () => { current = false }
  }, [skin, account?.skin, account?.model, model, settings?.lowPerformance])
  useEffect(() => {
    const preview = viewer.current
    if (!preview) return
    const equipped = capes.find(item => item.id === cosmetics?.equipped?.Capes)
    const texture = cape ?? (equipped ? `/cosmetic-assets/${equipped.id}.png` : account?.cape)
    if (!texture) preview.loadCape(null)
    else {
      const image = new Image()
      if (texture.startsWith('https:')) image.crossOrigin = 'anonymous'
      image.onload = () => { if (!preview.disposed) preview.loadCape(image) }
      image.onerror = () => { if (!preview.disposed) preview.loadCape(null) }
      image.src = texture
      return () => { image.onload = null; image.onerror = null }
    }
  }, [cape, cosmetics?.equipped, account?.cape, settings?.lowPerformance])
  useEffect(() => {
    const preview = viewer.current
    if (!preview) return
    preview.autoRotate = rotate && motion
    preview.autoRotateSpeed = 0.22 * (settings?.animationIntensity ?? 1)
    preview.animation = motion && animation !== 'Still' ? new animations[animation]() : null
    if (preview.animation) preview.animation.speed = (cosmetics?.speed ?? 1) * (settings?.animationIntensity ?? 1)
    preview.playerObject.skin.setOuterLayerVisible(layers)
    for (const part of ['head', 'body', 'leftArm', 'rightArm', 'leftLeg', 'rightLeg'] as const) preview.playerObject.skin[part].visible = !visibleParts || visibleParts.includes(part)
    resetCamera(preview, side)
  }, [animation, rotate, layers, side, visibleParts, motion, cosmetics?.speed, settings?.animationIntensity, settings?.lowPerformance])
  useEffect(() => {
    const preview = viewer.current
    if (!preview) return
    const equipped = cosmetics?.equipped || {}
    const id = equipped.Hats || equipped.Crowns
    if (!id) return
    const material = new MeshStandardMaterial({ color: cosmetics?.color || '#c084fc', emissive: cosmetics?.color || '#702bd1', emissiveIntensity: .25 })
    const head = new Group()
    const add = (x: number, y: number, z: number, w: number, h: number, d: number) => {
      const mesh = new Mesh(new BoxGeometry(w, h, d), material)
      mesh.position.set(x,y,z)
      head.add(mesh)
      return mesh
    }
    if (id.includes('halo')) {
      const ring = new Mesh(new RingGeometry(5,5.7,32), material)
      ring.rotation.x = -Math.PI / 2
      ring.position.y = 4.8
      head.add(ring)
    } else if (id.includes('horn') || id.includes('ears')) {
      add(-3.5,2,0,1.5,3,1.5).rotation.z = .32
      add(3.5,2,0,1.5,3,1.5).rotation.z = -.32
    } else {
      add(0,1.8,0,9,1,9)
      for (const x of [-3.7,0,3.7]) add(x,3,4.1,1.1,id.includes('wizard') ? 3.8 : 2.3,1)
    }
    preview.playerObject.skin.head.add(head)
    return () => {
      head.removeFromParent()
      for (const child of head.children) if (child instanceof Mesh) child.geometry.dispose()
      material.dispose()
    }
  }, [cosmetics?.equipped, cosmetics?.color, settings?.lowPerformance])
  return <div className="player" ref={wrap}>
    <div className="player-shadow"/>
    <canvas ref={canvas} aria-label="Interactive Minecraft skin preview" hidden={failed}/>
    {failed && <div className="player-unavailable"><UserRound size={36}/> 3D preview requires WebGL</div>}
    {controls && !failed && <div className="player-controls">
      <button className="icon-btn" title="Reset camera" onClick={() => { setRotate(false); if (viewer.current) resetCamera(viewer.current, side) }}><Crosshair size={15}/></button>
      <button className={`icon-btn ${rotate ? 'selected' : ''}`} title={rotate ? 'Pause rotation' : 'Auto rotate'} onClick={() => setRotate(!rotate)}>{rotate ? <RotateCcw size={15}/> : <RotateCw size={15}/>}</button>
    </div>}
  </div>
}
