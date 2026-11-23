import { useEffect, useState } from 'react';
import { errorMessage } from './commands';

type LoadState<T> = { status: 'loading' } | { status: 'ready'; data: T } | { status: 'error'; error: string };
const loading = { status: 'loading' } as const;

export function useRequest<T>(request: () => Promise<T>) {
  const [revision, setRevision] = useState(0);
  const [settled, setSettled] = useState<{ request: typeof request; revision: number; result: LoadState<T> }>();

  useEffect(() => {
    let active = true;
    request().then(
      (data) => { if (active) setSettled({ request, revision, result: { status: 'ready', data } }); },
      (cause: unknown) => { if (active) setSettled({ request, revision, result: { status: 'error', error: errorMessage(cause) } }); },
    );
    return () => { active = false; };
  }, [request, revision]);

  return {
    state: settled?.request === request && settled.revision === revision ? settled.result : loading,
    reload: () => setRevision((value) => value + 1),
  };
}
