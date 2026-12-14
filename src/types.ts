export type Account = { id: string; name: string; kind: 'offline' | 'microsoft'; skin: string; cape: string; model: 'default' | 'slim'; lastUsed: number }
export type Instance = {
  id: string; name: string; description: string; version: string; loader: string; loaderVersion: string;
  color: string; icon: string; background: string; group: string; favorite: boolean; created: number;
  lastPlayed: number; playtime: number; customDirectory: string; minRam: number; maxRam: number;
  java: string; jvm: string; width: number; height: number; fullscreen: boolean | null; installed: boolean
}
export type Settings = {
  activeAccount: string; selectedInstance: string; theme: string; primary: string; secondary: string; accent: string;
  background: string; opacity: number; blur: number; motion: boolean; animationIntensity: number; scale: number;
  compact: boolean; collapsed: boolean; tray: boolean; startMinimized: boolean; hideGame: boolean; restoreGame: boolean;
  notifications: boolean; rememberInstance: boolean; minRam: number; maxRam: number; java: string; autoJava: boolean;
  jvm: string; width: number; height: number; fullscreen: boolean; defaultLoader: string; defaultVersion: string;
  connections: number; bandwidth: number; timeout: number; retries: number; proxy: string; lowPerformance: boolean;
  showConsole: boolean; consoleLanguage: string; startWithWindows: boolean
}
export type Skin = { id: string; name: string; image: string; model: 'default' | 'slim'; favorite: boolean }
export type Job = { id: string; label: string; instance: string; status: string; task: string; done: number; total: number; speed: number; updated: number; error: string }
export type Version = { id: string; type: string; releaseTime: string }
export type Manifest = { latest: { release: string; snapshot: string }; versions: Version[] }
export type Loader = { id: string; stable: boolean; recommended?: boolean }
export type ProjectHit = { project_id: string; project_type: string; title: string; author: string; description: string; icon_url: string; downloads: number; follows: number; versions: string[]; categories: string[] }
export type Project = { id: string; title: string; description: string; body: string; slug: string; project_type: string; icon_url: string; source_url: string | null; issues_url: string | null; wiki_url: string | null; license: { id: string; name: string }; gallery: { url: string; title: string; featured: boolean }[] }
export type ProjectVersion = { id: string; name: string; version_number: string; changelog: string; version_type: string; game_versions: string[]; loaders: string[]; dependencies: { dependency_type: string; project_id: string }[] }
export type Installed = { id: string; file: string; title: string; category: string; version: string; versionId?: string; project: string; size: number; icon?: string; enabled: boolean }
export type FileEntry = { name: string; size: number; directory: boolean; modified: number }
export type CosmeticConfig = { equipped?: Record<string, string>; favorites?: string[]; color?: string; particleColor?: string; speed?: number }
export type Preset = { id: string; name: string; value: CosmeticConfig }
export type Draft = { name: string; image: string; model: Skin['model'] }
export type Page = 'home' | 'instances' | 'browse' | 'screenshots' | 'skins' | 'wardrobe' | 'accounts' | 'downloads' | 'settings' | 'new' | 'import' | 'detail' | 'editor'
export type LaunchAccount = 'ready' | 'signIn' | 'verifyOwnership' | 'reauthenticate'
export type Snapshot = { version: string; settings: Settings; accounts: Account[]; instances: Instance[]; skins: Skin[]; cosmetics: CosmeticConfig; presets: Preset[]; editor: Draft | null; recentContent: Installed[]; launchAccount: LaunchAccount; offlineReady: boolean; microsoftConfigured: boolean }
