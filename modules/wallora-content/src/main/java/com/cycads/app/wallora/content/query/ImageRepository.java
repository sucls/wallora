package com.cycads.app.wallora.content.query;

import com.cycads.app.wallora.content.domain.Image;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * 图片仓储。
 *
 * <p>纪律（方案 7.6）：实体维护与简单查询走派生方法；**列表与检索一律手写 native query +
 * 投影**。壁纸检索是多条件组合（分类 + 比例 + 授权位 + 色系 + 排序），派生查询生成的 SQL
 * 不可控，且极易 N+1。
 *
 * <p>公开查询必须同时满足 {@code status='published'} 与 {@code visibility='public'} 两个条件：
 * 即使审核流程被绕过，PRIVATE 素材也不会出现在公开列表里（纵深防御）。
 */
public interface ImageRepository extends JpaRepository<Image, Long> {

    /**
     * 公开上架列表，keyset 分页：按 id 倒序，避免深分页 OFFSET 退化。
     *
     * @param categoryId 可空；为空表示不限分类
     * @param lastId     上一页最后一条 id；首页传 Long.MAX_VALUE
     */
    @Query(value = """
            select i.id           as id,
                   i.title        as title,
                   i.width        as width,
                   i.height       as height,
                   i.dominant_color as dominantColor,
                   i.original_key as originalKey
              from images i
             where i.status = 'published'
               and i.visibility = 'public'
               -- 显式 cast：原生查询里 null 参数 Postgres 无法推断类型，会报 could not determine data type
               and (cast(:categoryId as bigint) is null or i.category_id = cast(:categoryId as bigint))
               and i.id < :lastId
             order by i.id desc
             limit :size
            """, nativeQuery = true)
    List<ImageCard> findPageByKeyset(@Param("categoryId") Long categoryId,
                                     @Param("lastId") long lastId,
                                     @Param("size") int size);

    /**
     * 非公开归档列表（后台专用，绝不可用于 C 端接口）。
     * 用于参考素材的检索与内部选型。
     */
    @Query(value = """
            select i.id           as id,
                   i.title        as title,
                   i.width        as width,
                   i.height       as height,
                   i.dominant_color as dominantColor,
                   i.original_key as originalKey
              from images i
             where i.visibility = 'private'
               and (cast(:categoryId as bigint) is null or i.category_id = cast(:categoryId as bigint))
               and i.id < :lastId
             order by i.id desc
             limit :size
            """, nativeQuery = true)
    List<ImageCard> findPrivatePageByKeyset(@Param("categoryId") Long categoryId,
                                            @Param("lastId") long lastId,
                                            @Param("size") int size);

    /** 授权可分发且已上架的内容数，用于运营看板与投诉时的自查。 */
    @Query(value = """
            select count(*)
              from images i
             where i.status = 'published'
               and i.visibility = 'public'
               and (i.rights_flags ->> 'canRedistribute')::boolean is true
            """, nativeQuery = true)
    long countDistributable();

    boolean existsBySourceAndExternalId(String source, String externalId);
}
