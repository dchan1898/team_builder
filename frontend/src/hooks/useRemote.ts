import { useEffect, useState } from 'react';
export function useRemote<T>(load: () => Promise<T>) {
  const [data, setData] = useState<T | null>(null),
    [error, setError] = useState<Error | null>(null),
    [loading, setLoading] = useState(true),
    [revision, setRevision] = useState(0);
  useEffect(() => {
    let active = true;
    load()
      .then((d) => {
        if (active) setData(d);
      })
      .catch((e) => {
        if (active) setError(e instanceof Error ? e : new Error('요청에 실패했습니다.'));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [load, revision]);
  return {
    data,
    error,
    loading,
    retry: () => {
      setData(null);
      setError(null);
      setLoading(true);
      setRevision((n) => n + 1);
    },
  };
}
