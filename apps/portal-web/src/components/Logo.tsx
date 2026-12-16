import { Link } from 'react-router-dom';

export default function Logo({ compact = false }: { compact?: boolean }) {
  return (
    <Link to="/" className="brand" aria-label="Wallora 首页">
      <span className="brand-mark" aria-hidden="true">
        <svg viewBox="0 0 64 64" width="32" height="32">
          <defs>
            <linearGradient id="brand-grad" x1="0" y1="0" x2="1" y2="1">
              <stop offset="0" stopColor="#7c5cff" />
              <stop offset="0.5" stopColor="#ff5fa2" />
              <stop offset="1" stopColor="#4ee1ff" />
            </linearGradient>
          </defs>
          <circle cx="32" cy="32" r="20" fill="none" stroke="url(#brand-grad)" strokeWidth="4" />
          <path d="M32 12 A20 20 0 0 1 52 32 L32 32 Z" fill="url(#brand-grad)" opacity="0.92" />
          <circle cx="32" cy="32" r="5.5" fill="#07070c" />
        </svg>
      </span>
      {!compact && (
        <span className="brand-text">
          <strong>Wallora</strong>
          <em>WALLPAPER GALLERY</em>
        </span>
      )}
    </Link>
  );
}
