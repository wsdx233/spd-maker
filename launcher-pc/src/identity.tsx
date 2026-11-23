import { useState } from 'react';
import type { FormEvent } from 'react';
import { commands, errorMessage } from './commands';
import type { Instance } from './commands';
import { Modal } from './dialogs';

export function IdentityFields({ defaultName = '' }: { defaultName?: string }) {
  return (
    <div className="field-grid">
      <label>
        Display name
        <input name="name" defaultValue={defaultName} maxLength={100} required autoFocus placeholder="My dungeon" />
      </label>
      <label>
        Instance ID
        <input name="id" maxLength={64} pattern={'[A-Za-z0-9][A-Za-z0-9_\\-]*'} required placeholder="my-dungeon" aria-describedby="instance-id-help" />
        <small id="instance-id-help">Start with a letter or digit. Use letters, digits, dashes, or underscores.</small>
      </label>
    </div>
  );
}

export function readIdentity(form: HTMLFormElement) {
  const fields = new FormData(form);
  const id = String(fields.get('id') ?? '');
  const name = String(fields.get('name') ?? '').trim();
  if (!name) throw new Error('Enter a display name.');
  return { id, name };
}

export function CloneDialog({ instance, onCreated, onDismiss }: {
  instance: Instance;
  onCreated: (instance: Instance) => void;
  onDismiss: () => void;
}) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy) return;
    setBusy(true);
    setError('');
    try {
      const { id, name } = readIdentity(event.currentTarget);
      const copy = await commands.cloneInstance(instance.id, id, name);
      onDismiss();
      onCreated(copy);
    } catch (cause) {
      setError(errorMessage(cause));
      setBusy(false);
    }
  }

  return (
    <Modal title="Clone instance" onDismiss={onDismiss} busy={busy}>
      <p>Create a separate copy of <strong>{instance.name}</strong>, including its saves and settings.</p>
      <form className="flow" onSubmit={submit}>
        <fieldset disabled={busy} className="flow">
          <IdentityFields defaultName={`${instance.name} copy`.slice(0, 100)} />
          {error && <p role="alert" className="notice error">{error}</p>}
        </fieldset>
        {busy && <p role="status">Cloning…</p>}
        <div className="actions dialog-actions">
          <button type="button" disabled={busy} onClick={onDismiss}>Cancel</button>
          <button className="primary" type="submit" disabled={busy}>Clone instance</button>
        </div>
      </form>
    </Modal>
  );
}
