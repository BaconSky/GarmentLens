import { useRef, useState, type FormEvent } from 'react';
import { uploadGarment, type Garment } from '../lib/api';

type Props = {
  onUploaded: (g: Garment) => void;
};

export function UploadForm({ onUploaded }: Props) {
  const [uploading, setUploading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const fileRef = useRef<HTMLInputElement>(null);

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    const file = fileRef.current?.files?.[0];
    if (!file) {
      setError('Pick an image first.');
      return;
    }
    setUploading(true);
    try {
      const garment = await uploadGarment(file);
      onUploaded(garment);
      if (fileRef.current) fileRef.current.value = '';
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Upload failed');
    } finally {
      setUploading(false);
    }
  }

  return (
    <form className="upload-form" onSubmit={handleSubmit}>
      <label className="file-picker">
        <span>Image</span>
        <input
          ref={fileRef}
          type="file"
          accept="image/jpeg,image/png,image/webp"
          disabled={uploading}
        />
      </label>
      <button type="submit" disabled={uploading}>
        {uploading ? (
          <>
            <span className="spinner" aria-hidden="true" /> Uploading &amp; classifying…
          </>
        ) : (
          'Add garment'
        )}
      </button>
      {error && <div className="error">{error}</div>}
    </form>
  );
}
