import { GarmentCard } from './GarmentCard';
import type { Garment } from '../lib/api';

type Props = {
  garments: Garment[];
  onUpdated: (g: Garment) => void;
  onDone: (id: string) => void;
};

export function GarmentList({ garments, onUpdated, onDone }: Props) {
  if (garments.length === 0) {
    return <div className="empty">No garments in the queue. Upload one to start.</div>;
  }
  return (
    <div className="garment-list">
      {garments.map((g) => (
        <GarmentCard key={g.id} garment={g} onUpdated={onUpdated} onDone={onDone} />
      ))}
    </div>
  );
}
