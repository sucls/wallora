import { useMemo } from 'react';
import { pickImages } from './shared';
import type { SceneProps } from './types';

interface FrameProps {
  image: ReturnType<typeof pickImages>[number];
  index: number;
  onSelect: SceneProps['onSelect'];
  row: 'top' | 'bottom';
}

function GalleryFrame({ image, index, onSelect, row }: FrameProps) {
  return (
    <button
      type="button"
      className={`gallery-frame gallery-frame--${row}`}
      onClick={() => onSelect(image)}
      aria-label={`查看 ${image.title}`}
      style={{ ['--i' as string]: index }}
    >
      <span className="gallery-mat">
        <img src={image.imageUrl} alt={image.title} loading="lazy" decoding="async" draggable={false} />
      </span>
    </button>
  );
}

/**
 * 漫游画廊：参考站「画廊布局」(image-gallery)。
 * 复式展厅的透视墙面：上下两排装裱相框沿反方向缓缓巡游，
 * 木框 + 米白卡纸 + 地面倒影 + 顶部暖色射灯；悬停停住并走近，点击看大图。
 */
export default function GalleryScene({ images, onSelect }: SceneProps) {
  const rows = useMemo(() => {
    const pool = pickImages(images, 14);
    return { top: pool.slice(0, 7), bottom: pool.slice(7, 14) };
  }, [images]);

  return (
    <div className="gallery-scene">
      <div className="gallery-beam" aria-hidden="true" />
      <div className="gallery-viewport">
        <div className="gallery-plane">
          <div className="gallery-row gallery-row--top">
            {[...rows.top, ...rows.top].map((image, index) => (
              <GalleryFrame key={`top-${image.id}-${index}`} image={image} index={index} onSelect={onSelect} row="top" />
            ))}
          </div>
          <div className="gallery-row gallery-row--bottom">
            {[...rows.bottom, ...rows.bottom].map((image, index) => (
              <GalleryFrame key={`bottom-${image.id}-${index}`} image={image} index={index} onSelect={onSelect} row="bottom" />
            ))}
          </div>
        </div>
      </div>
      <div className="gallery-vignette" aria-hidden="true" />
      <div className="gallery-label">
        <span>GALLERY WALK</span>
        <strong>漫游画廊</strong>
        <em>悬停暂停细看 · 点击走近大图</em>
      </div>
    </div>
  );
}
