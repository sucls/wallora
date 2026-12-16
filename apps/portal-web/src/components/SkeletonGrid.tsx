interface Props {
  count?: number;
  variant?: 'masonry' | 'stage';
}

/** 加载骨架：固定比例占位避免 CLS，渐隐扫光提示加载中。 */
export default function SkeletonGrid({ count = 10, variant = 'masonry' }: Props) {
  const heights = [1.4, 1.1, 1.6, 1.25, 1.5, 1.05, 1.35, 1.55, 1.2, 1.45, 1.3, 1.6];
  return (
    <div className={variant === 'masonry' ? 'masonry' : 'stage-skeleton'} aria-hidden="true">
      {Array.from({ length: count }).map((_, index) => (
        <div
          key={index}
          className="skeleton-tile"
          style={{ aspectRatio: `1 / ${heights[index % heights.length]}` }}
        />
      ))}
    </div>
  );
}
