import { invoke } from '@tauri-apps/api/core'
import { open, save } from '@tauri-apps/plugin-dialog'

export const desktop = '__TAURI_INTERNALS__' in window
export function api<T = void>(action: string, body: Record<string, unknown> = {}) {
  return invoke<T>('request', { action, body })
}
export async function pick(label: string, extensions?: string[], directory = false) {
  return await open({ title: label, directory, multiple: false, filters: extensions ? [{ name: label, extensions }] : undefined })
}
export async function saveAt(path: string, extensions: string[]) {
  return await save({ defaultPath: path, filters: [{ name: extensions.join(', ').toUpperCase(), extensions }] })
}
export function bytes(value: number) {
  if (!value) return '0 B'
  const unit = Math.min(4, Math.floor(Math.log(value) / Math.log(1024)))
  return `${(value / 1024 ** unit).toLocaleString(undefined, { maximumFractionDigits: unit ? 1 : 0 })} ${['B','KB','MB','GB','TB'][unit]}`
}
export function duration(value: number) {
  return value >= 3600 ? `${(value / 3600).toFixed(1)} h` : value >= 60 ? `${Math.floor(value / 60)} min` : `${Math.floor(value)} sec`
}
export function date(value: number) {
  return value ? new Intl.DateTimeFormat(undefined, { dateStyle: 'medium' }).format(new Date(value * 1000)) : 'Never'
}
export const loaders = ['vanilla', 'fabric', 'forge', 'neoforge', 'quilt']
export const categories = { mod: 'Mods', resourcepack: 'Resource Packs', shader: 'Shaders', modpack: 'Modpacks', datapack: 'Data Packs' }
export const loaderName = (value: string) => ({ vanilla: 'Vanilla', fabric: 'Fabric', forge: 'Forge', neoforge: 'NeoForge', quilt: 'Quilt' })[value] ?? value
export const message = (error: unknown) => error instanceof Error ? error.message : String(error)
export const currentJob = (status: string) => !['completed', 'failed', 'cancelled'].includes(status)
export const requiresMinecraftAccount = (error: string) =>
  /verify minecraft java edition ownership|choose a minecraft account|sign in again|approved microsoft application id/i.test(error)
