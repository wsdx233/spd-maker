import { useState } from 'react';
import type { FormEvent } from 'react';
import { commands, errorMessage } from './commands';
import type { Instance, Java, Platform } from './commands';
import { Modal } from './dialogs';

export function ExportDialog({ instance, java, onDismiss, onExported }: {
  instance: Instance;
  java: Java;
  onDismiss: () => void;
  onExported: () => void;
}) {
  const [platform, setPlatform] = useState<Platform>('pc');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (busy) return;
    setBusy(true);
    setError('');
    try {
      const path = await commands.pickPath('export');
      if (path === null) return;
      await commands.exportPack(instance.id, path, platform, java);
      onDismiss();
      onExported();
    } catch (cause) {
      setError(errorMessage(cause));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal title="Export pack" onDismiss={onDismiss} busy={busy}>
      <p>Export <strong>{instance.name}</strong> as an <code>.spdpack</code> file.</p>
      <p className="muted">Packs contain instance metadata and enabled mods, not saves or settings.</p>
      <form className="flow" onSubmit={submit}>
        <label>
          Target platform
          <select value={platform} disabled={busy} onChange={(event) => setPlatform(event.target.value as Platform)} aria-describedby="platform-help">
            <option value="pc">PC</option>
            <option value="android" disabled={instance.mode !== 'modded'}>Android</option>
          </select>
          <small id="platform-help">
            {instance.mode === 'vanilla' ? 'Android export requires a modded instance.' : platform === 'android' ? 'All enabled mods must be Android-compatible Lua or API mods. API mods require the Android SDK for conversion.' : 'Creates a pack for the desktop launcher.'}
          </small>
        </label>
        {error && <p className="notice error" role="alert">Couldn’t export the pack. {error}</p>}
        {busy && <p role="status">Exporting…</p>}
        <div className="actions dialog-actions">
          <button type="button" disabled={busy} onClick={onDismiss}>Cancel</button>
          <button className="primary" type="submit" disabled={busy}>Choose save location</button>
        </div>
      </form>
    </Modal>
  );
}
