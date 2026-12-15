package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.content.query.ImageCard;
import com.cycads.app.wallora.content.query.ImageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 内容查询服务：对外唯一入口，屏蔽 keyset 分页细节与仓储。
 *
 * <p>控制器与其它模块只允许依赖本服务，不得直接注入 {@code ImageRepository}。
 * 这样「页大小上限、游标格式、过滤规则」改动时不需要动调用方。
 */
@Service
@RequiredArgsConstructor
public class ImageQueryService {

    private static final int MIN_SIZE = 1;
    private static final int MAX_SIZE = 60;
    private static final int DEFAULT_SIZE = 20;

    private final ImageRepository repository;

    /**
     * 上架列表（keyset 分页）。
     *
     * @param categoryId 可空：不限分类
     * @param cursor     空表示首页；否则为上一页返回的 nextCursor
     * @param size       页大小，超出范围会被钳制到 [1, 60]，非正数取默认 20
     */
    public ImagePage page(Long categoryId, String cursor, int size) {
        int effectiveSize = size <= 0 ? DEFAULT_SIZE : Math.min(Math.max(size, MIN_SIZE), MAX_SIZE);
        long lastId = parseCursor(cursor);

        // 多取一条判断是否还有下一页，避免额外 count 查询
        List<ImageCard> rows = repository.findPageByKeyset(categoryId, lastId, effectiveSize + 1);
        boolean hasMore = rows.size() > effectiveSize;
        List<ImageCard> items = hasMore ? rows.subList(0, effectiveSize) : rows;

        String next = null;
        if (hasMore && !items.isEmpty()) {
            next = String.valueOf(items.get(items.size() - 1).getId());
        }
        return new ImagePage(List.copyOf(items), next, hasMore);
    }

    /** 游标即上一页最后一条 id；非法值一律视为参数错误。 */
    private long parseCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return Long.MAX_VALUE;
        }
        try {
            long v = Long.parseLong(cursor.trim());
            if (v <= 0) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "游标必须为正整数");
            }
            return v;
        } catch (NumberFormatException e) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "游标格式非法");
        }
    }
}
