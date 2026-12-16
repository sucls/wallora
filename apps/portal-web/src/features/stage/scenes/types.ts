import type { ImageCard } from '../../../services/content';

export interface SceneProps {
  images: ImageCard[];
  onSelect: (image: ImageCard) => void;
}
