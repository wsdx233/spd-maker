import { useCallback, useState } from 'react';
import { commands } from './commands';
import type { Instance, Java, Mod } from './commands';
import { ConfirmDialog, PushDialog } from './dialogs';
import { OutputPanel, useGameOutput } from './output';
import { useRequest } from './useRequest';

export type RunAction = (pending: string, task: () => Promise<string | void>) => Promise<void>;

type ModDialog = { action: 'install'; path: string } | { action: 'push'; mod: Mod };
const modKind = { fabric: 'Fabric', lua: 'Lua', api: 'API' } as const;

interface ModsProps {
  instance: Instance;
  busy: boolean;
  running: boolean;
  runAction: RunAction;
  notify: (message: string) => void;
}

function ModsPanel({ instance, busy, running, runAction, notify }: ModsProps) {
  const [dialog, setDialog] = useState<ModDialog>();
  const request = useCallback(() => commands.mods(instance.id), [instance.id]);
  const { state, reload } = useRequest(request);
  const mods = state.status === 'ready' ? state.data : [];
  const modChangesDisabled = busy || running;

  function pickMod(kind: 'jar' | 'folder') {
    void runAction('Choosing a mod…', async () => {
      const path = await commands.pickPath(kind);
      if (path !== null) setDialog({ action: 'install', path });
    });
  }

  function toggle(mod: Mod) {
    void runAction(mod.enabled ? 'Disabling mod…' : 'Enabling mod…', async () => {
      await commands.toggleMod(instance.id, mod.name, !mod.enabled);
      reload();
      return mod.enabled ? `Disabled ${mod.name}.` : `Enabled ${mod.name}.`;
    });
  }

  return (
    <section className="panel flow" aria-labelledby="mods-heading">
      <div className="section-bar">
        <h3 id="mods-heading">Mods</h3>
        <div className="actions">
          <button type="button" disabled={modChangesDisabled} onClick={() => pickMod('jar')}>Install JAR</button>
          <button type="button" disabled={modChangesDisabled} onClick={() => pickMod('folder')}>Install folder</button>
        </div>
      </div>
      {running && <p className="muted">Close the game to install, enable, or disable mods.</p>}
      {state.status === 'loading' && <p role="status" className="muted">Loading mods…</p>}
      {state.status === 'error' && (
        <div className="notice error">
          <p role="alert">Couldn’t load mods. {state.error}</p>
          <button type="button" disabled={busy} onClick={reload}>Retry</button>
        </div>
      )}
      {state.status === 'ready' && (mods.length ? (
        <ul className="mod-list">
          {mods.map((mod) => (
            <li key={mod.name} className="mod-row">
              <div>
                <strong>{mod.name}</strong>
                <p className="muted">{mod.id} · {mod.version} · {modKind[mod.kind]}</p>
              </div>
              <div className="actions">
                <label className="check-row">
                  <input type="checkbox" checked={mod.enabled} disabled={modChangesDisabled} onChange={() => toggle(mod)} aria-label={`Enable ${mod.name}`} />
                  {mod.enabled ? 'Enabled' : 'Disabled'}
                </label>
                {mod.kind === 'lua' && (
                  <button type="button" disabled={busy || !mod.enabled} onClick={() => setDialog({ action: 'push', mod })} aria-label={`Push Lua mod ${mod.name}`}>Push Lua</button>
                )}
              </div>
            </li>
          ))}
        </ul>
      ) : <p className="muted">No mods installed. Choose a JAR or mod folder to get started.</p>)}
      {dialog?.action === 'install' && (
        <ConfirmDialog
          title="Install mod"
          consentLabel="I trust this mod and want to install it."
          actionLabel="Install mod"
          onDismiss={() => setDialog(undefined)}
          onConfirm={async () => {
            await commands.installMod(instance.id, dialog.path, true);
            reload();
            notify('Mod installed.');
          }}
        >
          <p>Add this mod to <strong>{instance.name}</strong>?</p>
          <p className="file-path">{dialog.path}</p>
          <p className="notice warning">Mods can execute code with your account’s permissions. Install only from sources you trust.</p>
        </ConfirmDialog>
      )}
      {dialog?.action === 'push' && (
        <PushDialog instance={instance} mod={dialog.mod} onDismiss={() => setDialog(undefined)} onSent={() => notify('Lua mod sent.')} />
      )}
    </section>
  );
}

interface InstanceProps {
  instance: Instance;
  java: Java;
  onJavaChange: (java: Java) => void;
  onClone: () => void;
  onExport: () => void;
  busy: boolean;
  runAction: RunAction;
  notify: (message: string) => void;
}

export function InstancePanel({ instance, java, onJavaChange, onClone, onExport, busy, runAction, notify }: InstanceProps) {
  const [luaDev, setLuaDev] = useState(false);
  const { lines, running, error, markLaunched } = useGameOutput(instance.id);
  const modded = instance.mode === 'modded';

  return (
    <>
      <header className="page-heading section-bar">
        <div>
          <p className="eyebrow">INSTANCE</p>
          <h2>{instance.name}</h2>
          <p className="muted">{instance.id} · SPD {instance.version} · {modded ? 'Modded' : 'Vanilla'}</p>
        </div>
        <div className="actions">
          <button type="button" disabled={busy || running} onClick={onClone}>Clone</button>
          <button type="button" disabled={busy || running} onClick={onExport}>Export pack</button>
        </div>
      </header>
      <section className="panel flow" aria-labelledby="launch-heading">
        <div className="section-bar">
          <h3 id="launch-heading">Launch settings</h3>
          <span className={`badge${running ? ' running' : ''}`} role="status">{running ? 'Running' : error ? 'Status unavailable' : running === false ? 'Stopped' : 'Checking status…'}</span>
        </div>
        <div className="runtime-row">
          <label>
            Java runtime
            <select disabled={busy || running} value={java} onChange={(event) => onJavaChange(event.target.value as Java)}>
              <option value="system">System Java</option>
              <option value="17">Managed Java 17</option>
              <option value="21">Managed Java 21</option>
            </select>
          </label>
          {java !== 'system' && (
            <button type="button" disabled={busy || running} onClick={() => void runAction(`Installing Java ${java}…`, async () => {
              await commands.installRuntime(java);
              return `Java ${java} is ready.`;
            })}>Install Java {java}</button>
          )}
          {modded && (
            <label className="check-row lua-dev">
              <input type="checkbox" checked={luaDev} disabled={busy || running} onChange={(event) => setLuaDev(event.target.checked)} />
              Lua Dev mode
            </label>
          )}
        </div>
        {modded ? (
          <p className="notice warning" id="trust-warning"><strong>Only enable mods you trust.</strong> Launching or validating a modded instance can execute code from enabled mods with your account’s permissions.</p>
        ) : <p className="muted">Vanilla instances launch without mods.</p>}
        <div className="actions">
          <button type="button" disabled={busy || running} aria-describedby={modded ? 'trust-warning' : undefined} onClick={() => void runAction('Validating instance…', async () => {
            await commands.validateInstance(instance.id, java);
            return 'Instance validation passed.';
          })}>Validate</button>
          <button type="button" className="primary play" disabled={busy || running} aria-describedby={modded ? 'trust-warning' : undefined} onClick={() => void runAction('Starting game…', async () => {
            await commands.play(instance.id, java, modded && luaDev);
            markLaunched();
            return 'Game launch requested.';
          })}>Play</button>
        </div>
      </section>
      {modded && <ModsPanel instance={instance} busy={busy} running={running === true} runAction={runAction} notify={notify} />}
      <OutputPanel lines={lines} running={running} error={error} />
    </>
  );
}
