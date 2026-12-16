const dateTimeFormatter = new Intl.DateTimeFormat('zh-CN', {
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
  hour12: false,
});

/** 统一时间展示；空值或非法时间返回占位符。 */
export function formatDateTime(value?: string | null, fallback = '—'): string {
  if (!value) {
    return fallback;
  }
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) {
    return fallback;
  }
  return dateTimeFormatter.format(date);
}

/** 从任意异常提取可展示的消息。 */
export function errorMessage(error: unknown, fallback = '操作失败，请稍后重试'): string {
  if (error instanceof Error && error.message) {
    return error.message;
  }
  return fallback;
}

/** 适配器全限定类名 → 短名，便于表格展示。 */
export function shortClassName(className: string): string {
  const index = className.lastIndexOf('.');
  return index >= 0 ? className.slice(index + 1) : className;
}
