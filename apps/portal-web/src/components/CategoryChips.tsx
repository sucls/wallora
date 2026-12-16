import { Sparkles } from 'lucide-react';
import type { Category } from '../services/content';

interface Props {
  categories: Category[] | undefined;
  active?: string | null;
  onSelect?: (slug: string | null) => void;
}

export default function CategoryChips({ categories, active = null, onSelect }: Props) {
  const list = categories ?? [];
  return (
    <div className="category-strip" role="group" aria-label="分类筛选">
      <button
        type="button"
        className={`cat-chip ${active === null ? 'is-active' : ''}`}
        onClick={() => onSelect?.(null)}
        aria-pressed={active === null}
      >
        <Sparkles size={14} />
        全部
      </button>
      {list.map((category) => (
        <button
          key={category.slug}
          type="button"
          className={`cat-chip ${active === category.slug ? 'is-active' : ''}`}
          onClick={() => onSelect?.(category.slug)}
          aria-pressed={active === category.slug}
        >
          {category.name}
          <span className="cat-count">{category.imageCount}</span>
        </button>
      ))}
    </div>
  );
}
