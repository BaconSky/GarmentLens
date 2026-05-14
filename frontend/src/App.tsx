import { useCallback, useEffect, useState } from 'react';
import { listGarments, type Garment } from './lib/api';
import { UploadForm } from './components/UploadForm';
import { GarmentList } from './components/GarmentList';
import './App.css';

export default function App() {
  const [garments, setGarments] = useState<Garment[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const refresh = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setGarments(await listGarments());
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load garments');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void refresh();
  }, [refresh]);

  function handleUploaded(g: Garment) {
    setGarments((prev) => [g, ...prev]);
  }

  function handleUpdated(updated: Garment) {
    setGarments((prev) => prev.map((g) => (g.id === updated.id ? updated : g)));
  }

  function handleDone(id: string) {
    setGarments((prev) => prev.filter((g) => g.id !== id));
  }

  return (
    <div className="app">
      <header className="app-header">
        <h1>GarmentLens</h1>
        <p className="tagline">Intake queue — {garments.length} {garments.length === 1 ? 'garment' : 'garments'} awaiting assessment</p>
      </header>

      <main className="app-main">
        <section className="upload-section">
          <UploadForm onUploaded={handleUploaded} />
        </section>

        {error && (
          <div className="error banner">
            {error} <button onClick={refresh} className="link">Retry</button>
          </div>
        )}

        {loading ? (
          <div className="loading">Loading…</div>
        ) : (
          <GarmentList garments={garments} onUpdated={handleUpdated} onDone={handleDone} />
        )}
      </main>
    </div>
  );
}
