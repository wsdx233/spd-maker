import { useRef, useState } from 'react';
import { commands, errorMessage } from './commands';
import type { Instance, Java } from './commands';
import { ConfirmDialog } from './dialogs';
import { ExportDialog } from './ExportDialog';
import { CloneDialog } from './identity';
import { InstancePanel } from './InstancePanel';
import type { RunAction } from './InstancePanel';
import { ReleasesPanel } from './ReleasesPanel';
import { useRequest } from './useRequest';

type AppDialog = { action: 'import'; path: string } | { action: 'clone' | 'export'; instance: Instance };

export function App() {
  const { state, reload } = useRequest(commands.instances);
  const [added, setAdded] = useState<Instance[]>([]);
  const [selectedId, setSelectedId] = useState<string>();
  const [view, setView] = useState<'instances' | 'releases'>('instances');
  const [java, setJava] = useState<Java>('system');
  const [dialog, setDialog] = useState<AppDialog>();
  const [pending, setPending] = useState('');
  const [creating, setCreating] = useState(false);
  const actionPending = useRef(false);
  const [notice, setNotice] = useState<{ text: string; error: boolean }>();
  const instancesById = new Map<string, Instance>((state.status === 'ready' ? state.data : []).map((instance) => [instance.id, instance]));
  for (const instance of added) instancesById.set(instance.id, instance);
  const instances = [...instancesById.values()].sort((left, right) => left.name.localeCompare(right.name) || left.id.localeCompare(right.id));
  const selected = instancesById.get(selectedId ?? '') ?? instances[0];
  const busy = pending !== '' || creating;

  function notify(text: string) {
    setNotice({ text, error: false });
  }

  function showInstance(instance: Instance) {
    setSelectedId(instance.id);
    setView('instances');
  }

  function addInstance(instance: Instance, message: string) {
    setAdded((items) => items.filter((item) => item.id !== instance.id).concat(instance));
    showInstance(instance);
    notify(message);
  }

  const runAction: RunAction = async (label, task) => {
    if (actionPending.current) return;
    actionPending.current = true;
    setPending(label);
    setNotice(undefined);
    try {
      const message = await task();
      if (message) notify(message);
    } catch (cause) {
      setNotice({ text: errorMessage(cause), error: true });
    } finally {
      actionPending.current = false;
      setPending('');
    }
  };

  function pickImport() {
    void runAction('Choosing a pack…', async () => {
      const path = await commands.pickPath('import');
      if (path !== null) setDialog({ action: 'import', path });
    });
  }

  function dismissDialog() {
    setDialog(undefined);
  }

  return (
    <div className="app">
      <header className="masthead">
        <div className="brand">
          <span className="brand-mark" aria-hidden="true"><span /></span>
          <div>
            <h1>SPD Maker</h1>
            <p className="eyebrow">DESKTOP LAUNCHER</p>
          </div>
        </div>
        <div className="actions header-actions">
          <button type="button" disabled={busy} aria-current={view === 'releases' ? 'page' : undefined} onClick={() => { setNotice(undefined); setView('releases'); }}>New instance</button>
          <button type="button" disabled={busy} onClick={pickImport}>Import pack</button>
        </div>
      </header>

      <div className="layout">
        <aside className="sidebar" aria-label="Saved instances">
          <div className="section-bar sidebar-heading">
            <h2>Instances</h2>
            <span className="badge" aria-label={`${instances.length} instances`}>{instances.length}</span>
          </div>
          {state.status === 'loading' && <p className="muted" role="status">Loading instances…</p>}
          {state.status === 'error' && (
            <div className="notice error">
              <p role="alert">Couldn’t load instances. {state.error}</p>
              <button type="button" disabled={busy} onClick={reload}>Retry</button>
            </div>
          )}
          {state.status === 'ready' && !instances.length && <p className="muted">No instances yet.</p>}
          <ul className="instance-list">
            {instances.map((instance) => (
              <li key={instance.id}>
                <button
                  type="button"
                  disabled={busy}
                  aria-current={view === 'instances' && selected?.id === instance.id ? 'page' : undefined}
                  onClick={() => { setNotice(undefined); showInstance(instance); }}
                >
                  <strong>{instance.name}</strong>
                  <small>{instance.version} · {instance.mode === 'modded' ? 'Modded' : 'Vanilla'}</small>
                </button>
              </li>
            ))}
          </ul>
        </aside>

        <main className="workspace flow">
          {pending && <p className="notice" role="status">{pending}</p>}
          {notice && <p className={`notice${notice.error ? ' error' : ' success'}`} role={notice.error ? 'alert' : 'status'}>{notice.text}</p>}
          {view === 'releases' ? (
            <ReleasesPanel creating={creating} onCreatingChange={setCreating} onCreated={(instance) => addInstance(instance, 'Instance created.')} />
          ) : selected ? (
            <InstancePanel
              key={selected.id}
              instance={selected}
              java={java}
              onJavaChange={setJava}
              onClone={() => setDialog({ action: 'clone', instance: selected })}
              onExport={() => setDialog({ action: 'export', instance: selected })}
              busy={busy}
              runAction={runAction}
              notify={notify}
            />
          ) : (
            <section className="panel empty-state flow">
              <p className="eyebrow">SHATTERED PIXEL DUNGEON</p>
              <h2>Your instances</h2>
              <p className="muted">Use New instance to choose an official release or Import pack to bring in a desktop pack.</p>
            </section>
          )}
        </main>
      </div>

      {dialog?.action === 'import' && (
        <ConfirmDialog
          title="Import pack"
          consentLabel="I trust the source of this pack and its contents."
          actionLabel="Import pack"
          onDismiss={dismissDialog}
          onConfirm={async () => addInstance(await commands.importPack(dialog.path, true), 'Pack imported.')}
        >
          <p className="file-path">{dialog.path}</p>
          <p className="notice warning">A pack can include mods that run code with your account’s permissions. Import only packs you trust.</p>
          <p className="muted">Only PC packs can be imported here. The pack keeps its instance ID and won’t overwrite an existing instance.</p>
        </ConfirmDialog>
      )}
      {dialog?.action === 'clone' && (
        <CloneDialog instance={dialog.instance} onDismiss={dismissDialog} onCreated={(instance) => addInstance(instance, 'Instance cloned.')} />
      )}
      {dialog?.action === 'export' && (
        <ExportDialog instance={dialog.instance} java={java} onDismiss={dismissDialog} onExported={() => notify('Pack exported.')} />
      )}
    </div>
  );
}
