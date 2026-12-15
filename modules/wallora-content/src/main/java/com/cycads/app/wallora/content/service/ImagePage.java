package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.content.query.ImageCard;

import java.util.List;

/**
 * 内容列表分页结果。游标为最后一条的 id，客户端原样回传即可，禁止自行拼装。
 *
 * @param items      当前页
 * @param nextCursor 下一页游标；无下一页时为 null
 * @param hasMore    是否还有下一页
 */
public record ImagePage(List<ImageCard> items, String nextCursor, boolean hasMore) {
}
