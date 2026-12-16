import type { CSSProperties } from 'react';

interface Props {
  size?: number;
  tone?: 'light' | 'dark';
  style?: CSSProperties;
}

/** 品牌标识：蓝色渐变圆角方块 + W，深色侧栏与浅色登录面板共用。 */
export default function BrandMark({ size = 32, tone = 'light', style }: Props) {
  return (
    <span
      className={`brand-mark brand-mark--${tone}`}
      style={{ width: size, height: size, fontSize: Math.round(size * 0.52), borderRadius: Math.round(size * 0.26), ...style }}
      aria-hidden="true"
    >
      W
    </span>
  );
}
