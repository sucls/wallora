import { useMemo } from 'react';
import { useInfiniteQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Heart, LogIn } from 'lucide-react';
import MasonryGrid from '../components/MasonryGrid';
import SkeletonGrid from '../components/SkeletonGrid';
import { useAuth } from '../context/AuthContext';
import { useLightbox } from '../context/LightboxContext';
import { fetchFavorites, type FavoritePage } from '../services/favorites';
import type { ImageCard } from '../services/content';

export default function FavoritesPage() {
  const { isLoggedIn, openAuth, displayName } = useAuth();
  const { openImage } = useLightbox();

  const favoritesQuery = useInfiniteQuery({
    queryKey: ['favorites', { size: 30 }],
    queryFn: ({ pageParam }) => fetchFavorites({ size: 30, cursor: pageParam }),
    initialPageParam: undefined as string | undefined,
    getNextPageParam: (lastPage) => (lastPage.hasMore ? (lastPage.nextCursor ?? undefined) : undefined),
    enabled: isLoggedIn,
  });

  const images = useMemo<ImageCard[]>(
    () => favoritesQuery.data?.pages.flatMap((page: FavoritePage) => page.items) ?? [],
    [favoritesQuery.data],
  );

  if (!isLoggedIn) {
    return (
      <div className="page favorites-page">
        <div className="state-panel state-panel--locked anim-fade-up">
          <span className="state-icon">
            <Heart size={26} />
          </span>
          <h2>登录后查看你的收藏</h2>
          <p>浏览与下载壁纸无需登录；登录账号后，点击任意壁纸上的爱心就能收藏，并在这里集中管理。</p>
          <div className="state-actions">
            <button type="button" className="btn btn-primary" onClick={() => openAuth('登录后即可查看并同步你的收藏')}>
              <LogIn size={17} />
              登录 / 注册
            </button>
            <Link to="/explore" className="btn btn-ghost">
              先去逛逛
            </Link>
          </div>
        </div>
      </div>
    );
  }

  return (
    <div className="page favorites-page">
      <header className="page-head">
        <div>
          <p className="eyebrow">MY COLLECTION</p>
          <h1 className="page-title">
            {displayName} 的<span className="title-highlight">收藏</span>
          </h1>
          <p className="page-subtitle">在这里集中回看你喜欢的画面；取消收藏后会自动从列表移除。</p>
        </div>
      </header>

      {favoritesQuery.isLoading ? (
        <SkeletonGrid count={8} />
      ) : favoritesQuery.isError ? (
        <div className="state-panel">
          <Heart size={28} />
          <h3>收藏加载失败</h3>
          <p>{(favoritesQuery.error as Error)?.message ?? '请稍后重试'}</p>
          <button type="button" className="btn btn-primary" onClick={() => void favoritesQuery.refetch()}>
            重新加载
          </button>
        </div>
      ) : images.length === 0 ? (
        <div className="state-panel">
          <span className="state-icon">
            <Heart size={26} />
          </span>
          <h2>还没有收藏任何壁纸</h2>
          <p>在探索页或幻映秀场里，点击图片右上角的爱心即可收藏。</p>
          <Link to="/explore" className="btn btn-primary">
            去发现壁纸
          </Link>
        </div>
      ) : (
        <>
          <p className="result-count">
            共 <strong>{images.length}</strong> 张收藏
          </p>
          <MasonryGrid images={images} onSelect={(image) => openImage(image, images)} />
          {favoritesQuery.hasNextPage && (
            <div className="load-more">
              <button
                type="button"
                className="btn btn-ghost"
                onClick={() => void favoritesQuery.fetchNextPage()}
                disabled={favoritesQuery.isFetchingNextPage}
              >
                {favoritesQuery.isFetchingNextPage ? '加载中…' : '加载更多'}
              </button>
            </div>
          )}
        </>
      )}
    </div>
  );
}
