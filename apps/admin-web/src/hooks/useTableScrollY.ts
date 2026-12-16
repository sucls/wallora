import { useEffect, useRef, useState } from 'react';

/**
 * 表格内层滚动：测量卡片容器高度，扣除工具栏 / 表头 / 分页高度后得到 Table 的 scroll.y。
 * 这样数据区在表格内部滚动，页面本身不产生全局滚动条。
 */
export function useTableScrollY(chromeHeight = 152) {
  const ref = useRef<HTMLDivElement>(null);
  const [y, setY] = useState(360);

  useEffect(() => {
    const element = ref.current;
    if (!element) {
      return;
    }
    const update = () => {
      const height = element.clientHeight - chromeHeight;
      setY(Math.max(180, Math.round(height)));
    };
    update();
    const observer = new ResizeObserver(update);
    observer.observe(element);
    return () => observer.disconnect();
  }, [chromeHeight]);

  return { ref, y };
}
