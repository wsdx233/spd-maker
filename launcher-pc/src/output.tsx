import { useEffect, useRef, useState } from 'react';
import { commands, errorMessage } from './commands';
import type { OutputLine } from './commands';

const LINE_LIMIT = 1000;
const POLL_INTERVAL = 1000;

export function useGameOutput(id: string) {
  const cursor = useRef(0);
  const [lines, setLines] = useState<OutputLine[]>([]);
  const [running, setRunning] = useState<boolean>();
  const [error, setError] = useState('');
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    let active = true;
    let timer: number | undefined;

    async function poll() {
      try {
        const after = cursor.current;
        const result = await commands.gameOutput(id, after);
        if (!active) return;
        setRunning(result.running);
        setError('');
        const fresh = result.lines.filter((line) => line.seq > after);
        if (fresh.length) {
          for (const line of fresh) cursor.current = Math.max(cursor.current, line.seq);
          setLines((previous) => previous.concat(fresh).slice(-LINE_LIMIT));
        }
      } catch (cause) {
        if (active) setError(errorMessage(cause));
      } finally {
        if (active) timer = window.setTimeout(poll, POLL_INTERVAL);
      }
    }

    void poll();
    return () => {
      active = false;
      clearTimeout(timer);
    };
  }, [id, revision]);

  return {
    lines,
    running,
    error,
    markLaunched: () => {
      setRunning(true);
      setRevision((value) => value + 1);
    },
  };
}

export function OutputPanel({ lines, running, error }: { lines: OutputLine[]; running?: boolean; error: string }) {
  const log = useRef<HTMLDivElement>(null);
  const [follow, setFollow] = useState(true);

  useEffect(() => {
    if (follow && log.current) log.current.scrollTop = log.current.scrollHeight;
  }, [lines, follow]);

  return (
    <section className="panel flow" aria-labelledby="output-heading">
      <div className="section-bar">
        <h3 id="output-heading">Game output</h3>
        <label className="check-row"><input type="checkbox" checked={follow} onChange={(event) => setFollow(event.target.checked)} />Follow output</label>
      </div>
      {error && <p className="notice error" role="status">Couldn’t read output. Retrying… {error}</p>}
      <div className="console" ref={log} tabIndex={0} aria-label="Game output log" role="region">
        {lines.length ? lines.map((line) => (
          <div className={line.level === 'error' ? 'log-line log-error' : 'log-line'} key={line.seq}>
            {line.level === 'error' && <span className="log-label">ERROR </span>}{line.text}
          </div>
        )) : <div className="muted">{running ? 'Waiting for game output…' : 'No game output yet.'}</div>}
      </div>
    </section>
  );
}
