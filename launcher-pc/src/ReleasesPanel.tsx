import { useCallback, useState } from 'react';
import type { FormEvent } from 'react';
import { commands, errorMessage } from './commands';
import type { Instance, Mode } from './commands';
import { IdentityFields, readIdentity } from './identity';
import { useRequest } from './useRequest';

const AUDITED_VERSION = '4.0.2';
const LAST_PAGE = 1000;

function formatSize(bytes: number) {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 ** 2) return `${(bytes / 1024).toFixed(1)} KiB`;
  return `${(bytes / 1024 ** 2).toFixed(1)} MiB`;
}

export function ReleasesPanel({ creating, onCreatingChange, onCreated }: {
  creating: boolean;
  onCreatingChange: (creating: boolean) => void;
  onCreated: (instance: Instance) => void;
}) {
  const [page, setPage] = useState(1);
  const [version, setVersion] = useState('');
  const [mode, setMode] = useState<Mode>('vanilla');
  const [error, setError] = useState('');
  const request = useCallback(() => commands.releases(page), [page]);
  const { state, reload } = useRequest(request);
  const releases = state.status === 'ready' ? state.data : [];
  const release = releases.find((item) => item.version === version) ?? releases[0];
  const instanceVersion = release?.version.replace(/^v(?=\d)/, '');
  const supportsMods = instanceVersion === AUDITED_VERSION;
  const selectedMode = supportsMods ? mode : 'vanilla';

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!instanceVersion || creating) return;
    onCreatingChange(true);
    setError('');
    try {
      const identity = readIdentity(event.currentTarget);
      onCreated(await commands.createInstance({ ...identity, version: instanceVersion, mode: selectedMode }));
    } catch (cause) {
      setError(errorMessage(cause));
    } finally {
      onCreatingChange(false);
    }
  }

  return (
    <>
      <header className="page-heading">
        <p className="eyebrow">OFFICIAL RELEASES</p>
        <h2>New instance</h2>
        <p className="muted">Choose a Shattered Pixel Dungeon release. Each instance has separate game data and settings.</p>
      </header>
      <form onSubmit={submit} className="panel flow" aria-busy={creating}>
        <fieldset className="flow" disabled={creating}>
          <IdentityFields />
          <div className="release-picker flow">
            <div className="section-bar">
              <h3>Game version</h3>
              <div className="actions pagination" aria-label="Release pages">
                <button type="button" onClick={() => setPage((value) => value - 1)} disabled={page === 1 || state.status === 'loading'}>Previous</button>
                <span className="muted" aria-live="polite">Page {page}</span>
                <button type="button" onClick={() => setPage((value) => value + 1)} disabled={page === LAST_PAGE || state.status !== 'ready' || !releases.length}>Next</button>
              </div>
            </div>
            {state.status === 'loading' && <p role="status" className="muted">Loading releases…</p>}
            {state.status === 'error' && (
              <div className="notice error">
                <p role="alert">Couldn’t load releases. {state.error}</p>
                <button type="button" onClick={reload}>Retry</button>
              </div>
            )}
            {state.status === 'ready' && !releases.length && <p className="muted">No desktop releases on this page.</p>}
            {release && (
              <label>
                Official desktop JAR
                <select value={release.version} onChange={(event) => { setVersion(event.target.value); setError(''); }}>
                  {releases.map((item) => <option key={item.version} value={item.version}>{item.version} · {formatSize(item.size)}</option>)}
                </select>
              </label>
            )}
          </div>
          <label>
            Mode
            <select value={selectedMode} onChange={(event) => setMode(event.target.value as Mode)} disabled={!release} aria-describedby="mode-help">
              <option value="vanilla">Vanilla</option>
              <option value="modded" disabled={!supportsMods}>Modded</option>
            </select>
            <small id="mode-help">Vanilla runs without mods. Modded mode supports the audited {AUDITED_VERSION} release.</small>
          </label>
        </fieldset>
        {error && <p className="notice error" role="alert">Couldn’t create the instance. {error}</p>}
        {creating && <p role="status">Creating instance…</p>}
        <div className="actions">
          <button className="primary" type="submit" disabled={!release || creating}>Create instance</button>
        </div>
      </form>
    </>
  );
}
