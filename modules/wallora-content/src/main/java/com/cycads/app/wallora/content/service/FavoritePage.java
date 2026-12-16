package com.cycads.app.wallora.content.service;

import java.util.List;

/**
 * 收藏列表分页结果；游标为收藏记录 id。
 */
public record FavoritePage(List<ImageSummary> items, String nextCursor, boolean hasMore) {
}
