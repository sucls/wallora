import type { ImageCard } from '../../../services/content';

export function prefersReducedMotion(): boolean {
  return typeof window !== 'undefined' && window.matchMedia?.('(prefers-reduced-motion: reduce)').matches === true;
}

/** 图片不足时循环取用，保证每个场景都有足够素材。 */
export function pickImages(images: ImageCard[], count: number): ImageCard[] {
  if (images.length === 0) return [];
  return Array.from({ length: count }, (_, index) => images[index % images.length]);
}

/** 3D 环/轮盘场景用：把任意索引映射到 [-total/2, total/2) 的最短偏移。 */
export function wrapOffset(index: number, current: number, total: number): number {
  if (total <= 0) return 0;
  let offset = (index - current) % total;
  if (offset > total / 2) offset -= total;
  if (offset < -total / 2) offset += total;
  return offset;
}

/** 确定性洗牌：相同 seed 得到相同顺序，避免每次渲染顺序跳动。 */
export function seededShuffle<T>(items: T[], seed: number): T[] {
  const result = [...items];
  let state = seed || 1;
  const random = () => {
    state = (state * 1664525 + 1013904223) % 4294967296;
    return state / 4294967296;
  };
  for (let i = result.length - 1; i > 0; i -= 1) {
    const j = Math.floor(random() * (i + 1));
    [result[i], result[j]] = [result[j], result[i]];
  }
  return result;
}
