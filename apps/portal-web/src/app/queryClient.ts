import { QueryClient } from '@tanstack/react-query';
import { ApiError } from '../services/http';

export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 60_000,
      refetchOnWindowFocus: false,
      // 4xx 不重试（参数错误、未上架等重试没有意义）；网络抖动最多重试 1 次
      retry: (failureCount, error) => {
        if (error instanceof ApiError && error.status >= 400 && error.status < 500) {
          return false;
        }
        return failureCount < 1;
      },
    },
  },
});
