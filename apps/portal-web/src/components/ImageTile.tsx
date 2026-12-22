import { useEffect, useRef, useState, type CSSProperties } from 'react';
import { Heart } from 'lucide-react';
import { useFavoriteIds, useToggleFavorite } from '../hooks/useFavorites';
import type { ImageCard } from '../services/content';

interface Props {
  image: ImageCard;
  index: number;
  onSelect: (image: ImageCard) => void;
  showFavorite?: boolean;
}

export default function ImageTile({ image, index, onSelect, showFavorite = true }: Props) {
  const [loaded, setLoaded] = useState(false);
  const imgRef = useRef<HTMLImageElement>(null);
  const { ids } = useFavoriteIds();
  const { toggle, isPending } = useToggleFavorite();
  const favorited = ids.has(image.id);
  const ratio = image.width > 0 && image.height > 0 ? image.width / image.height : 1;

  useEffect(() => {
    if (imgRef.current?.complete) setLoaded(true);
  }, []);

  return (
    <figure
      className="tile anim-fade-up"
      style={
        {
          '--tint': image.dominantColor ?? '#14141f',
          '--i': Math.min(index, 12),
          '--aspect': `${image.width} / ${image.height}`,
        } as CSSProperties
      }
    >
      <button
        type="button"
        className="tile-hit"
        onClick={() => onSelect(image)}
        aria-label={`查看 ${image.title}，${image.width}×${image.height}`}
      >
        <span className="tile-frame" style={{ aspectRatio: ratio }}>
          <img
            ref={imgRef}
            src={image.thumbUrl ?? image.imageUrl}
            alt={image.title}
            loading="lazy"
            decoding="async"
            width={image.width}
            height={image.height}
            className={loaded ? 'is-loaded' : ''}
            onLoad={() => setLoaded(true)}
          />
          <span className="tile-overlay" aria-hidden="true" />
        </span>
        <span className="tile-caption">
          <strong>{image.title}</strong>
          <em>
            {image.author ?? 'Wallora'} · {image.width}×{image.height}
          </em>
        </span>
      </button>
      {showFavorite && (
        <button
          type="button"
          className={`tile-fav ${favorited ? 'is-active' : ''}`}
          onClick={(event) => {
            event.stopPropagation();
            toggle(image.id);
          }}
          disabled={isPending}
          aria-label={favorited ? `取消收藏 ${image.title}` : `收藏 ${image.title}`}
          aria-pressed={favorited}
        >
          <Heart size={16} fill={favorited ? 'currentColor' : 'none'} />
        </button>
      )}
    </figure>
  );
}
