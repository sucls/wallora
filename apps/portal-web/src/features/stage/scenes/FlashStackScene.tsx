import { useCallback, useEffect, useMemo, useState } from 'react';
import { Layers, RotateCcw, Shuffle } from 'lucide-react';
import { prefersReducedMotion } from './shared';
import type { SceneProps } from './types';

const BATCH_SIZE = 17;
const ENTER_MS = 1100;

type Pattern = 'fan' | 'stagger';

/** 确定性伪随机：同一批得到同一组错位，保证重播可复现。 */
function makeRandom(seed: number) {
  let state = seed || 1;
  return () => {
    state = (state * 1664525 + 1013904223) % 4294967296;
    return state / 4294967296;
  };
}

/**
 * 帧闪剧照：逐张串行入场——上一张图片加载完成并放大入场结束后，才加载下一张。
 * 每张入场由小到大放大（带光晕层次）；全部到齐后摊成扇形 / 错落阶梯。
 * 重播从完整图片集换一批，避免总是同一组图。
 */
export default function FlashStackScene({ images, onSelect }: SceneProps) {
  const [batch, setBatch] = useState(0);
  const [pattern, setPattern] = useState<Pattern>('fan');
  const [activeIndex, setActiveIndex] = useState(0);
  const [entered, setEntered] = useState<boolean[]>(() => images.slice(0, BATCH_SIZE).map(() => false));
  const [stacked, setStacked] = useState(false);
  const [stackNonce, setStackNonce] = useState(0);

  // 每次重播（batch+1）从完整图片集顺序取新的一批，循环复用
  const pool = useMemo(() => {
    if (images.length === 0) return [];
    const size = Math.min(BATCH_SIZE, images.length);
    return Array.from({ length: size }, (_, i) => images[(batch * size + i) % images.length]);
  }, [images, batch]);

  const layout = useMemo(() => {
    const random = makeRandom(batch + 53);
    const mid = (pool.length - 1) / 2 || 1;
    return pool.map((image, index) => {
      const jitter = () => (random() - 0.5) * 1.4;
      const t = (index - mid) / mid;
      if (pattern === 'fan') {
        // 按数量自适应：17 张时角度与位移同步放大，保证每张都露出边缘
        return {
          image,
          sx: `${(t * 27 + jitter()).toFixed(2)}cqw`,
          sy: `${(Math.abs(t) * 4.2 + jitter()).toFixed(2)}cqh`,
          sr: `${(t * 34 + jitter()).toFixed(2)}deg`,
          sc: 0.84,
        };
      }
      return {
        image,
        sx: `${(t * 33 + jitter()).toFixed(2)}cqw`,
        sy: `${((index % 2 === 0 ? -1 : 1) * 4 + Math.abs(t) * 7 + jitter()).toFixed(2)}cqh`,
        sr: `${(t * 18 + jitter()).toFixed(2)}deg`,
        sc: 0.82,
      };
    });
  }, [pool, batch, pattern]);

  const markLoaded = useCallback((index: number) => {
    setEntered((current) => (current[index] ? current : current.map((value, i) => (i === index ? true : value))));
  }, []);

  // 串行推进：当前这张加载完成（entered）后，等入场动画结束再放行下一张
  useEffect(() => {
    if (prefersReducedMotion() || activeIndex >= pool.length || !entered[activeIndex]) return;
    const timer = window.setTimeout(() => setActiveIndex((value) => value + 1), ENTER_MS);
    return () => window.clearTimeout(timer);
  }, [activeIndex, entered, pool.length]);

  // 全部入场后摊开；重新摊开（stackNonce）时快速再触发一次
  useEffect(() => {
    if (prefersReducedMotion() || pool.length === 0 || activeIndex < pool.length) return;
    const timer = window.setTimeout(() => setStacked(true), stackNonce === 0 ? 300 : 160);
    return () => window.clearTimeout(timer);
  }, [activeIndex, pool.length, stackNonce]);

  // 减少动效偏好：直接全部就位
  useEffect(() => {
    if (!prefersReducedMotion()) return;
    setEntered(pool.map(() => true));
    setActiveIndex(pool.length);
    setStacked(true);
  }, [pool, batch]);

  const replay = useCallback(() => {
    setBatch((value) => value + 1);
    setActiveIndex(0);
    setEntered(pool.map(() => false));
    setStacked(false);
    setStackNonce(0);
  }, [pool]);

  const restack = useCallback(() => {
    if (prefersReducedMotion()) return;
    setStacked(false);
    setStackNonce((value) => value + 1);
  }, []);

  const switchPattern = useCallback(() => {
    if (prefersReducedMotion()) return;
    setStacked(false);
    setPattern((value) => (value === 'fan' ? 'stagger' : 'fan'));
    setStackNonce((value) => value + 1);
  }, []);

  if (pool.length === 0) return null;

  return (
    <div className="flash-stack-scene">
      <div className="cinema-bar cinema-bar--top" aria-hidden="true" />
      <div className="cinema-bar cinema-bar--bottom" aria-hidden="true" />
      <div className="cinema-vignette" aria-hidden="true" />

      <div className="flash-stack">
        {layout.map((card, index) => (
          <button
            key={`${batch}-${card.image.id}-${index}`}
            type="button"
            className={`flash-card ${stacked ? 'is-stacked' : ''}`}
            style={{
              ['--sx' as string]: card.sx,
              ['--sy' as string]: card.sy,
              ['--sr' as string]: card.sr,
              ['--sc' as string]: `${card.sc}`,
              // 正在入场的卡片置顶，避免放大过程被已到位卡片遮挡
              zIndex: !stacked && index === activeIndex ? 200 : 10 + index,
            }}
            onClick={() => onSelect(card.image)}
            aria-label={`查看 ${card.image.title}`}
          >
            <span className={`flash-card-inner ${entered[index] ? 'is-entering' : ''}`}>
              <img
                src={index <= activeIndex ? card.image.imageUrl : undefined}
                alt={card.image.title}
                loading="eager"
                decoding="async"
                draggable={false}
                onLoad={() => markLoaded(index)}
              />
              <span className="flash-card-shade" aria-hidden="true" />
              <span className="flash-card-title">
                <strong>{card.image.title}</strong>
                <em>{card.image.author ?? 'Wallora'}</em>
              </span>
              <span className="flash-card-ring" aria-hidden="true" />
            </span>
          </button>
        ))}
      </div>

      <div className="cinema-controls">
        <button type="button" className="scene-chip" onClick={replay}>
          <RotateCcw size={14} />
          重播
        </button>
        <button type="button" className="scene-chip" onClick={restack}>
          <Shuffle size={14} />
          重新摊开
        </button>
        <button type="button" className="scene-chip" onClick={switchPattern} aria-pressed={pattern === 'stagger'}>
          <Layers size={14} />
          {pattern === 'fan' ? '扇形摊开' : '错落阶梯'}
        </button>
      </div>
      <p className="scene-hint cinema-hint">
        {pool.length} 张逐张加载 · 放大入场 · {pattern === 'fan' ? '扇形摊开' : '错落阶梯'} · 点击查看大图
      </p>
    </div>
  );
}
