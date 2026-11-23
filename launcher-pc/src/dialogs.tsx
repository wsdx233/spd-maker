import { useEffect, useRef, useState } from 'react';
import type { FormEvent, ReactNode } from 'react';
import { commands, errorMessage } from './commands';
import type { Instance, Mod } from './commands';

interface ModalProps {
  title: string;
  onDismiss: () => void;
  children: ReactNode;
  busy?: boolean;
}

export function Modal({ title, onDismiss, children, busy = false }: ModalProps) {
  const ref = useRef<HTMLDialogElement>(null);

  useEffect(() => {
    const dialog = ref.current!;
    dialog.showModal();
    return () => dialog.close();
  }, []);

  return (
    <dialog
      ref={ref}
      aria-labelledby="dialog-title"
      onCancel={(event) => {
        event.preventDefault();
        if (!busy) onDismiss();
      }}
    >
      <h2 id="dialog-title">{title}</h2>
      {children}
    </dialog>
  );
}

interface ConfirmProps {
  title: string;
  children: ReactNode;
  consentLabel: string;
  actionLabel: string;
  onConfirm: () => Promise<void>;
  onDismiss: () => void;
}

export function ConfirmDialog({ title, children, consentLabel, actionLabel, onConfirm, onDismiss }: ConfirmProps) {
  const [consent, setConsent] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!consent || busy) return;
    setBusy(true);
    setError('');
    try {
      await onConfirm();
      onDismiss();
    } catch (cause) {
      setError(errorMessage(cause));
      setBusy(false);
    }
  }

  return (
    <Modal title={title} onDismiss={onDismiss} busy={busy}>
      {children}
      <form onSubmit={submit} className="flow">
        <label className="check-row">
          <input type="checkbox" checked={consent} disabled={busy} required onChange={(event) => setConsent(event.target.checked)} />
          {consentLabel}
        </label>
        {error && <p className="notice error" role="alert">{error}</p>}
        {busy && <p role="status">Working…</p>}
        <div className="actions dialog-actions">
          <button type="button" disabled={busy} onClick={onDismiss}>Cancel</button>
          <button type="submit" className="primary" disabled={!consent || busy}>{actionLabel}</button>
        </div>
      </form>
    </Modal>
  );
}

interface PushProps {
  instance: Instance;
  mod: Mod;
  onDismiss: () => void;
  onSent: () => void;
}

export function PushDialog({ instance, mod, onDismiss, onSent }: PushProps) {
  const [address, setAddress] = useState('');
  const [port, setPort] = useState('8765');
  const [destination, setDestination] = useState<{ address: string; port: number }>();
  const [consent, setConsent] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const keyInput = useRef<HTMLInputElement>(null);
  const reviewHeading = useRef<HTMLHeadingElement>(null);

  useEffect(() => {
    if (destination) reviewHeading.current?.focus();
  }, [destination]);

  function review(event: FormEvent) {
    event.preventDefault();
    const host = address.trim();
    const targetPort = Number(port);
    if (!host || !Number.isInteger(targetPort) || targetPort < 1 || targetPort > 65535) return;
    setDestination({ address: host, port: targetPort });
    setConsent(false);
    setError('');
  }

  async function send(event: FormEvent) {
    event.preventDefault();
    const input = keyInput.current;
    if (!destination || !consent || busy || !input?.value) return;
    setBusy(true);
    setError('');
    try {
      const request = commands.pushLua(instance.id, mod.name, destination.address, destination.port, input.value, true);
      input.value = '';
      await request;
      onDismiss();
      onSent();
    } catch {
      // A backend error might include the key. Never render or log the raw error here.
      setError('Push failed. Check that the device is reachable, Lua receiving is enabled, and the key is correct.');
      setBusy(false);
    } finally {
      input.value = '';
    }
  }

  return (
    <Modal title="Push Lua mod" onDismiss={onDismiss} busy={busy}>
      <p>Send <strong>{mod.name}</strong> from <strong>{instance.name}</strong> to a device on your local network.</p>
      {destination ? (
        <form key="confirm" onSubmit={send} autoComplete="off" className="flow">
          <h3 tabIndex={-1} ref={reviewHeading}>Confirm Lua push</h3>
          <p className="notice warning">
            This sends the mod to <strong>{destination.address}</strong> on port <strong>{destination.port}</strong> and may reload it on that device. Continue only if you trust both the mod and the recipient.
          </p>
          <label>
            Device key
            <input type="password" ref={keyInput} required pattern="[0-9A-Fa-f]{64}" maxLength={64} autoComplete="off" spellCheck={false} disabled={busy} aria-describedby="push-key-help" />
            <small id="push-key-help">Enter the 64-character hexadecimal key configured on the device.</small>
          </label>
          <label className="check-row">
            <input type="checkbox" checked={consent} required disabled={busy} onChange={(event) => setConsent(event.target.checked)} />
            I authorize this push to the device above.
          </label>
          {error && <p className="notice error" role="alert">{error}</p>}
          {busy && <p role="status">Sending…</p>}
          <div className="actions dialog-actions">
            <button type="button" disabled={busy} onClick={onDismiss}>Cancel</button>
            <button type="button" disabled={busy} onClick={() => setDestination(undefined)}>Change destination</button>
            <button type="submit" className="primary" disabled={!consent || busy}>Send Lua mod</button>
          </div>
        </form>
      ) : (
        <form key="target" onSubmit={review} className="flow">
          <label>
            Private or loopback IP address
            <input required autoFocus value={address} onChange={(event) => setAddress(event.target.value)} placeholder="192.168.1.10" />
          </label>
          <label>
            Port
            <input type="number" min="1" max="65535" step="1" required value={port} onChange={(event) => setPort(event.target.value)} />
          </label>
          <div className="actions dialog-actions">
            <button type="button" onClick={onDismiss}>Cancel</button>
            <button type="submit" className="primary" disabled={!address.trim()}>Review push</button>
          </div>
        </form>
      )}
    </Modal>
  );
}
