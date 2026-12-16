import { useCallback, useMemo } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { addFavorite, fetchFavoriteIds, removeFavorite } from '../services/favorites';
import { getSession } from '../services/session';

export function favoriteIdsKey(userId: number | null) {
  return ['favorite-ids', userId] as const;
}

/** 当前登录用户的收藏 id 集合（未登录时为空集，不发请求）。 */
export function useFavoriteIds() {
  const { isLoggedIn, session } = useAuth();
  const query = useQuery({
    queryKey: favoriteIdsKey(session?.userId ?? null),
    queryFn: fetchFavoriteIds,
    enabled: isLoggedIn,
    staleTime: 30_000,
  });
  const ids = useMemo(() => new Set(query.data ?? []), [query.data]);
  return { ids, isLoading: query.isLoading };
}

/**
 * 收藏切换：未登录时先弹出登录弹窗，登录成功后自动继续收藏（pending action）。
 * 已登录时乐观更新 + 失败回滚。
 */
export function useToggleFavorite() {
  const { isLoggedIn, openAuth } = useAuth();
  const { showToast } = useToast();
  const qc = useQueryClient();

  const mutation = useMutation({
    mutationFn: ({ imageId, next }: { imageId: number; next: boolean }) =>
      next ? addFavorite(imageId) : removeFavorite(imageId),
    onMutate: async ({ imageId, next }) => {
      const key = favoriteIdsKey(getSession()?.userId ?? null);
      await qc.cancelQueries({ queryKey: key });
      const previous = qc.getQueryData<number[]>(key) ?? [];
      const updated = next
        ? Array.from(new Set([...previous, imageId]))
        : previous.filter((id) => id !== imageId);
      qc.setQueryData<number[]>(key, updated);
      return { previous, key };
    },
    onError: (error, _vars, context) => {
      if (context) {
        qc.setQueryData(context.key, context.previous);
      }
      showToast(error instanceof Error ? error.message : '操作失败，请稍后重试', 'error');
    },
    onSuccess: (_data, vars) => {
      showToast(vars.next ? '已加入收藏' : '已取消收藏', 'success');
    },
    onSettled: () => {
      qc.invalidateQueries({ queryKey: ['favorites'] });
      qc.invalidateQueries({ queryKey: ['favorite-ids'] });
    },
  });

  const { mutate } = mutation;

  const toggle = useCallback(
    (imageId: number) => {
      const execute = () => {
        const key = favoriteIdsKey(getSession()?.userId ?? null);
        const current = new Set(qc.getQueryData<number[]>(key) ?? []);
        mutate({ imageId, next: !current.has(imageId) });
      };
      if (!isLoggedIn) {
        openAuth('登录后即可收藏喜欢的壁纸', execute);
        return;
      }
      execute();
    },
    [isLoggedIn, openAuth, qc, mutate],
  );

  return { toggle, isPending: mutation.isPending };
}
