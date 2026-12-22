import { useQuery } from '@tanstack/react-query';
import { listTagTypes, type AdminTagTypeView } from '../services/tagTypes';

export const TAG_TYPES_QUERY_KEY = ['admin-tag-types'] as const;

/** 标签类型字典（后端可维护）：页面据此渲染类型名、颜色与可选项。 */
export function useTagTypes() {
  const query = useQuery({
    queryKey: TAG_TYPES_QUERY_KEY,
    queryFn: listTagTypes,
    staleTime: 60_000,
  });
  const types: AdminTagTypeView[] = query.data ?? [];
  const labelOf = (code: string): string => types.find((item) => item.code === code)?.label ?? code;
  const colorOf = (code: string): string => types.find((item) => item.code === code)?.color || 'default';
  return { types, labelOf, colorOf, isPending: query.isPending, refetch: query.refetch };
}
