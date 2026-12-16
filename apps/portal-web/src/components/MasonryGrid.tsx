import type { ImageCard } from '../services/content';
import ImageTile from './ImageTile';

interface Props {
  images: ImageCard[];
  onSelect: (image: ImageCard) => void;
  variant?: 'default' | 'compact';
}

export default function MasonryGrid({ images, onSelect, variant = 'default' }: Props) {
  return (
    <div className={`masonry ${variant === 'compact' ? 'masonry--compact' : ''}`}>
      {images.map((image, index) => (
        <ImageTile key={image.id} image={image} index={index} onSelect={onSelect} />
      ))}
    </div>
  );
}
