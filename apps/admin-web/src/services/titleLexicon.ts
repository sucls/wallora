import type { components } from './api-types';
import { request } from './http';

export type TitleThemeView = components['schemas']['TitleThemeView'];
export type TitleThemeAliasView = components['schemas']['TitleThemeAliasView'];
export type TitleThemeCategoryView = components['schemas']['TitleThemeCategoryView'];
export type TitleThemeTagView = components['schemas']['TitleThemeTagView'];
export type TitleTermView = components['schemas']['TitleTermView'];
export type TitlePreviewItem = components['schemas']['TitlePreviewItem'];
export type TitleProviderInfo = components['schemas']['TitleProviderInfo'];
export type TitleThemeCreateRequest = components['schemas']['TitleThemeCreateRequest'];
export type TitleThemeUpdateRequest = components['schemas']['TitleThemeUpdateRequest'];
export type TitleTermCreateRequest = components['schemas']['TitleTermCreateRequest'];
export type TitleTermUpdateRequest = components['schemas']['TitleTermUpdateRequest'];
export type TitleAliasCreateRequest = components['schemas']['TitleAliasCreateRequest'];

export type TitleTermKind = NonNullable<TitleTermView['kind']>;

export const TITLE_TERM_KINDS: TitleTermKind[] = ['prefix', 'suffix', 'standalone'];

export const TITLE_TERM_LABELS: Record<TitleTermKind, string> = {
  prefix: '修饰意象',
  suffix: '主体名词',
  standalone: '独立标题',
};

export const TITLE_TERM_COLORS: Record<TitleTermKind, string> = {
  prefix: 'blue',
  suffix: 'purple',
  standalone: 'gold',
};

/** 主题命中方式（随机命名接口回传的 matchedBy）→ 中文说明。 */
export const TITLE_MATCH_LABELS: Record<string, string> = {
  category: '分类绑定',
  'parent-category': '父类目绑定',
  tag: '标签匹配',
  legacy: '别名规则',
  fallback: '默认主题',
};

function buildQuery(params: Record<string, string | number | undefined>): string {
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== '') search.set(key, String(value));
  }
  const qs = search.toString();
  return qs ? `?${qs}` : '';
}

export async function listTitleThemes(): Promise<TitleThemeView[]> {
  return request<TitleThemeView[]>('/api/admin/title-lexicon/themes');
}

export async function createTitleTheme(body: TitleThemeCreateRequest): Promise<TitleThemeView> {
  return request<TitleThemeView>('/api/admin/title-lexicon/themes', {
    method: 'POST',
    body: JSON.stringify(body),
  });
}

export async function updateTitleTheme(
  themeKey: string,
  body: TitleThemeUpdateRequest,
): Promise<TitleThemeView> {
  return request<TitleThemeView>(`/api/admin/title-lexicon/themes/${encodeURIComponent(themeKey)}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
}

export async function replaceThemeCategories(
  themeKey: string,
  categoryIds: number[],
): Promise<TitleThemeView> {
  return request<TitleThemeView>(
    `/api/admin/title-lexicon/themes/${encodeURIComponent(themeKey)}/categories`,
    { method: 'PUT', body: JSON.stringify({ categoryIds }) },
  );
}

export async function replaceThemeTags(themeKey: string, tagIds: number[]): Promise<TitleThemeView> {
  return request<TitleThemeView>(
    `/api/admin/title-lexicon/themes/${encodeURIComponent(themeKey)}/tags`,
    { method: 'PUT', body: JSON.stringify({ tagIds }) },
  );
}

export async function listTitleTerms(
  params: { themeKey?: string; kind?: TitleTermKind; q?: string } = {},
): Promise<TitleTermView[]> {
  return request<TitleTermView[]>(`/api/admin/title-lexicon/terms${buildQuery({ ...params })}`);
}

export async function createTitleTerm(body: TitleTermCreateRequest): Promise<TitleTermView> {
  return request<TitleTermView>('/api/admin/title-lexicon/terms', {
    method: 'POST',
    body: JSON.stringify(body),
  });
}

export async function updateTitleTerm(id: number, body: TitleTermUpdateRequest): Promise<TitleTermView> {
  return request<TitleTermView>(`/api/admin/title-lexicon/terms/${id}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
}

export async function deleteTitleTerm(id: number): Promise<void> {
  await request<null>(`/api/admin/title-lexicon/terms/${id}`, { method: 'DELETE' });
}

export async function createTitleAlias(body: TitleAliasCreateRequest): Promise<TitleThemeAliasView> {
  return request<TitleThemeAliasView>('/api/admin/title-lexicon/aliases', {
    method: 'POST',
    body: JSON.stringify(body),
  });
}

export async function deleteTitleAlias(id: number): Promise<void> {
  await request<null>(`/api/admin/title-lexicon/aliases/${id}`, { method: 'DELETE' });
}

export async function previewTitleNames(params: { themeKey?: string; count?: number } = {}): Promise<
  TitlePreviewItem[]
> {
  return request<TitlePreviewItem[]>(`/api/admin/title-lexicon/preview${buildQuery({ ...params })}`);
}

export async function getTitleProviders(): Promise<TitleProviderInfo> {
  return request<TitleProviderInfo>('/api/admin/title-lexicon/providers');
}
