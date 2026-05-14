import { useState } from 'react';
import { markGarmentDone, overrideGarment, type Garment, type Override } from '../lib/api';

type Props = {
  garment: Garment;
  onUpdated: (g: Garment) => void;
  onDone: (id: string) => void;
};

const COMPLEXITY_OPTIONS = ['', 'low', 'medium', 'high'];

export function GarmentCard({ garment, onUpdated, onDone }: Props) {
  const [editing, setEditing] = useState(false);
  const [draft, setDraft] = useState<Override>(initialDraft(garment));
  const [saving, setSaving] = useState(false);
  const [marking, setMarking] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function handleSave() {
    setSaving(true);
    setError(null);
    try {
      const updated = await overrideGarment(garment.id, draft);
      onUpdated(updated);
      setEditing(false);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Save failed');
    } finally {
      setSaving(false);
    }
  }

  async function handleDone() {
    if (!confirm('Mark this garment as fully processed? It will drop off the queue.')) return;
    setMarking(true);
    setError(null);
    try {
      await markGarmentDone(garment.id);
      onDone(garment.id);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Mark-done failed');
      setMarking(false);
    }
    // If success, the card unmounts when the parent drops it from the list,
    // so we don't reset `marking` in that branch.
  }

  function startEditing() {
    setDraft(initialDraft(garment));
    setError(null);
    setEditing(true);
  }

  function cancelEditing() {
    setEditing(false);
    setError(null);
  }

  return (
    <article className={`garment-card status-${garment.classificationStatus.toLowerCase()}`}>
      <img className="garment-image" src={garment.imageUrl} alt="Garment" />
      <div className="garment-body">
        <div className="status-row">
          <span className={`badge badge-${garment.classificationStatus.toLowerCase()}`}>
            {garment.classificationStatus}
          </span>
        </div>

        {editing ? (
          <div className="edit-form">
            <TextField label="Type" value={draft.type ?? ''} onChange={(v) => setDraft((d) => ({ ...d, type: v }))} />
            <TextField label="Damage" value={draft.damage ?? ''} onChange={(v) => setDraft((d) => ({ ...d, damage: v }))} />
            <TextField label="Material" value={draft.material ?? ''} onChange={(v) => setDraft((d) => ({ ...d, material: v }))} />
            <SelectField
              label="Complexity"
              value={draft.complexity ?? ''}
              options={COMPLEXITY_OPTIONS}
              onChange={(v) => setDraft((d) => ({ ...d, complexity: v }))}
            />
            <div className="actions">
              <button onClick={handleSave} disabled={saving}>
                {saving ? 'Saving…' : 'Save'}
              </button>
              <button onClick={cancelEditing} disabled={saving} className="secondary">
                Cancel
              </button>
            </div>
          </div>
        ) : (
          <>
            <dl className="attrs">
              <AttrRow label="Type" value={garment.type} />
              <AttrRow label="Damage" value={garment.damage} />
              <AttrRow label="Material" value={garment.material} />
              <AttrRow label="Complexity" value={garment.complexity} />
            </dl>
            <div className="actions">
              <button onClick={startEditing} disabled={marking}>Edit</button>
              <button onClick={handleDone} disabled={marking} className="done-btn">
                {marking ? 'Marking…' : 'Mark done'}
              </button>
            </div>
          </>
        )}

        {error && <div className="error">{error}</div>}
      </div>
    </article>
  );
}

function initialDraft(g: Garment): Override {
  return {
    type: g.type ?? '',
    damage: g.damage ?? '',
    material: g.material ?? '',
    complexity: g.complexity ?? '',
  };
}

function AttrRow({ label, value }: { label: string; value: string | null }) {
  return (
    <>
      <dt>{label}</dt>
      <dd>{value || <em>—</em>}</dd>
    </>
  );
}

function TextField({ label, value, onChange }: { label: string; value: string; onChange: (v: string) => void }) {
  return (
    <label className="field">
      <span>{label}</span>
      <input value={value} onChange={(e) => onChange(e.target.value)} />
    </label>
  );
}

function SelectField({
  label,
  value,
  options,
  onChange,
}: {
  label: string;
  value: string;
  options: string[];
  onChange: (v: string) => void;
}) {
  return (
    <label className="field">
      <span>{label}</span>
      <select value={value} onChange={(e) => onChange(e.target.value)}>
        {options.map((o) => (
          <option key={o} value={o}>
            {o || '—'}
          </option>
        ))}
      </select>
    </label>
  );
}
