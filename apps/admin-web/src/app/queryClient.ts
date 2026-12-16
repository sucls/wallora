import { QueryClient } from '@tanstack/react-query';
import { ApiError } from '../services/http';

export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      // 4xx 属确定性失败（参数错误、无权限），重试无意义；网络抖动最多重试 1 次
      retry: (failureCount, error) => {
        if (error instanceof ApiError && error.status >= 400 && error.status < 500) {
          return false;
        }
        return failureCount < 1;
      },
      refetchOnWindowFocus: false,
      staleTime: 10_000,
    },
  },
});
