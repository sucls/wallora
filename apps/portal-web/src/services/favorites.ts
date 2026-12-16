import type { components } from './api-types';
import { queryString, request } from './http';

export type FavoriteState = components['schemas']['FavoriteState'];
export type FavoritePage = components['schemas']['FavoritePage'];
export type FavoriteIds = components['schemas']['FavoriteIds'];

export async function fetchFavoriteIds(): Promise<number[]> {
  const data = await request<FavoriteIds>('/api/v1/favorites/ids');
  return data.ids;
}

export async function fetchFavorites(params: { cursor?: string; size?: number } = {}): Promise<FavoritePage> {
  return request<FavoritePage>(`/api/v1/favorites${queryString({ ...params })}`);
}

export async function addFavorite(imageId: number): Promise<FavoriteState> {
  return request<FavoriteState>(`/api/v1/favorites/${imageId}`, { method: 'POST' });
}

export async function removeFavorite(imageId: number): Promise<FavoriteState> {
  return request<FavoriteState>(`/api/v1/favorites/${imageId}`, { method: 'DELETE' });
}
