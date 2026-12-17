import { useCallback, useEffect, useMemo, useState } from 'react';
import { RotateCcw, Shuffle } from 'lucide-react';
import { pickImages, prefersReducedMotion } from './shared';
import type { SceneProps } from './types';

const CARD_COUNT = 10;
const ENTER_STEP = 320;
const STACK_STEP = 180;
const ENTER_DURATION = 1400;

/** 确定性伪随机：同一轮得到同一组轨迹，重播时可复现。 */
function makeRandom(seed: number) {
  let state = seed || 1;
  return () => {
    state = (state * 1664525 + 1013904223) % 4294967296;
    return state / 4294967296;
  };
}

/** 胶片叠影：剧照从左右两侧 3D 飞入，全部到场后左右交叉叠成一摞，悬停抬起。 */
export default function CinemaStackScene({ images, onSelect }: SceneProps) {
  const pool = useMemo(() => pickImages(images, CARD_COUNT), [images]);
  const [round, setRound] = useState(0);
  const [stackNonce, setStackNonce] = useState(0);
  const [entered, setEntered] = useState<boolean[]>(() => pool.map(() => false));
  const [stacked, setStacked] = useState<boolean[]>(() => pool.map(() => false));

  // 入场起点左右交替；终态规整左右交叉：偶数张偏左、奇数张偏右，成对向外错开成"人"字叠放
  const layout = useMemo(() => {
    const random = makeRandom(round + 17);
    return pool.map((image, index) => {
      const side = index % 2 === 0 ? -1 : 1;
      const pair = Math.floor(index / 2); // 第几对，决定向外错开的距离
      return {
        image,
        ex: side * 900,
        ey: (random() - 0.5) * 260,
        ez: -1800,
        er: side * (25 + random() * 20),
        ery: side * 40,
        // 左右交叉：水平按对递增错开、垂直交替，形成整齐的扑克牌式交叉叠放
        sx: side * (30 + pair * 27),
        sy: (index % 2 === 0 ? -1 : 1) * (14 + pair * 7) - 24,
        sz: index * 18,
        sr: side * (5 + pair * 2),
        sc: 0.8,
      };
    });
  }, [pool, round]);

  // 入场时序：依次飞入 → 全部入场后触发交错叠放
  useEffect(() => {
    if (pool.length === 0) return;
    const blank = pool.map(() => false);
    setEntered(blank);
    setStacked(blank);

    if (prefersReducedMotion()) {
      setEntered(pool.map(() => true));
      setStacked(pool.map(() => true));
      return;
    }

    const timers: number[] = [];
    let innerFrame = 0;
    const outerFrame = window.requestAnimationFrame(() => {
      innerFrame = window.requestAnimationFrame(() => {
        pool.forEach((_, index) => {
          timers.push(
            window.setTimeout(() => {
              setEntered((current) => {
                const next = [...current];
                next[index] = true;
                return next;
              });
            }, index * ENTER_STEP),
          );
        });
        timers.push(
          window.setTimeout(
            () => setStackNonce((value) => value + 1),
            (pool.length - 1) * ENTER_STEP + ENTER_DURATION,
          ),
        );
      });
    });

    return () => {
      window.cancelAnimationFrame(outerFrame);
      if (innerFrame) window.cancelAnimationFrame(innerFrame);
      timers.forEach((timer) => window.clearTimeout(timer));
    };
  }, [round, pool]);

  // 交错叠放：重新交错只重跑这一段，不重播入场
  useEffect(() => {
    if (stackNonce === 0 || pool.length === 0) return;
    const timers = pool.map((_, index) =>
      window.setTimeout(() => {
        setStacked((current) => {
          const next = [...current];
          next[index] = true;
          return next;
        });
      }, index * STACK_STEP + 200),
    );
    return () => timers.forEach((timer) => window.clearTimeout(timer));
  }, [stackNonce, pool]);

  const replay = useCallback(() => setRound((value) => value + 1), []);
  const restack = useCallback(() => {
    if (prefersReducedMotion()) return;
    setStacked(pool.map(() => false));
    setStackNonce((value) => value + 1);
  }, [pool]);

  if (pool.length === 0) return null;

  return (
    <div className="cinema-stack-scene">
      <div className="cinema-bar cinema-bar--top" aria-hidden="true" />
      <div className="cinema-bar cinema-bar--bottom" aria-hidden="true" />
      <div className="cinema-vignette" aria-hidden="true" />

      <div className="cinema-stack">
        {layout.map((card, index) => (
          <button
            key={`${card.image.id}-${index}`}
            type="button"
            className={`cinema-card ${entered[index] ? 'is-entered' : ''} ${stacked[index] ? 'is-stacked' : ''}`}
            style={{
              ['--ex' as string]: `${card.ex}px`,
              ['--ey' as string]: `${card.ey}px`,
              ['--ez' as string]: `${card.ez}px`,
              ['--er' as string]: `${card.er}deg`,
              ['--ery' as string]: `${card.ery}deg`,
              ['--sx' as string]: `${card.sx}px`,
              ['--sy' as string]: `${card.sy}px`,
              ['--sz' as string]: `${card.sz}px`,
              ['--sr' as string]: `${card.sr}deg`,
              zIndex: 10 + index,
            }}
            onClick={() => onSelect(card.image)}
            aria-label={`查看 ${card.image.title}`}
          >
            <img src={card.image.imageUrl} alt={card.image.title} loading="lazy" decoding="async" draggable={false} />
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
          重新交错
        </button>
      </div>
      <p className="scene-hint cinema-hint">左右飞入 · 交叉叠放 · 悬停抬起，点击查看大图</p>
    </div>
  );
}
