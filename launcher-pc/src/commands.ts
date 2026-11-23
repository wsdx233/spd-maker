import { invoke } from '@tauri-apps/api/core';

export type Mode = 'vanilla' | 'modded';
export type Java = 'system' | '17' | '21';
export type Platform = 'pc' | 'android';
export type PathKind = 'jar' | 'folder' | 'import' | 'export';

export interface Release {
  version: string;
  size: number;
}

export interface Instance {
  id: string;
  name: string;
  version: string;
  mode: Mode;
}

export interface Mod {
  name: string;
  id: string;
  version: string;
  kind: 'fabric' | 'lua' | 'api';
  enabled: boolean;
}

export interface OutputLine {
  seq: number;
  level: 'info' | 'error';
  text: string;
}

interface GameOutput {
  running: boolean;
  lines: OutputLine[];
}

export const commands = {
  releases: (page: number) => invoke<Release[]>('releases', { page }),
  createInstance: (instance: Instance) => invoke<Instance>('create_instance', { ...instance }),
  instances: () => invoke<Instance[]>('instances'),
  cloneInstance: (id: string, newId: string, name: string) =>
    invoke<Instance>('clone_instance', { id, newId, name }),
  mods: (id: string) => invoke<Mod[]>('mods', { id }),
  installMod: (id: string, path: string, consent: boolean) =>
    invoke<void>('install_mod', { id, path, consent }),
  toggleMod: (id: string, name: string, enabled: boolean) =>
    invoke<void>('toggle_mod', { id, name, enabled }),
  validateInstance: (id: string, java: Java) => invoke<void>('validate_instance', { id, java }),
  play: (id: string, java: Java, luaDev: boolean) => invoke<void>('play', { id, java, luaDev }),
  installRuntime: (java: Exclude<Java, 'system'>) => invoke<void>('install_runtime', { java }),
  gameOutput: (id: string, after: number) => invoke<GameOutput>('game_output', { id, after }),
  exportPack: (id: string, path: string, platform: Platform, java: Java) =>
    invoke<void>('export_pack', { id, path, platform, java }),
  importPack: (path: string, consent: boolean) => invoke<Instance>('import_pack', { path, consent }),
  pushLua: (id: string, name: string, address: string, port: number, key: string, consent: boolean) =>
    invoke<void>('push_lua', { id, name, address, port, key, consent }),
  pickPath: (kind: PathKind) => invoke<string | null>('pick_path', { kind }),
};

export function errorMessage(error: unknown) {
  if (typeof error === 'string') return error;
  if (error instanceof Error) return error.message;
  return 'An unexpected error occurred.';
}
