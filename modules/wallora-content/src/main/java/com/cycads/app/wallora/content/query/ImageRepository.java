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
     * @param categoryId 可空；为空表示不限分类；父级类目会包含其直接子分类的图片
     * @param keyword    可空；标题或作者模糊匹配
     * @param tagName    可空；标签名称精确匹配
     * @param lastId     上一页最后一条 id；首页传 Long.MAX_VALUE
     */
    @Query(value = """
            select i.id           as id,
                   i.title        as title,
                   i.author       as author,
                   i.width        as width,
                   i.height       as height,
                   i.dominant_color as dominantColor,
                   i.original_key as originalKey,
                   i.category_id  as categoryId
              from cms_images i
             where i.status = 'published'
               and i.visibility = 'public'
               -- 显式 cast：原生查询里 null 参数 Postgres 无法推断类型，会报 could not determine data type
               and (cast(:categoryId as bigint) is null
                    or i.category_id = cast(:categoryId as bigint)
                    or i.category_id in (select c2.id from cms_categories c2
                                          where c2.parent_id = cast(:categoryId as bigint)))
               and (cast(:keyword as text) is null
                    or i.title ilike '%' || cast(:keyword as text) || '%'
                    or coalesce(i.author, '') ilike '%' || cast(:keyword as text) || '%')
               and (cast(:tagName as text) is null
                    or exists (select 1 from cms_image_tags it join cms_tags t on t.id = it.tag_id
                                where it.image_id = i.id and t.name = cast(:tagName as text)))
               and i.id < :lastId
             order by i.id desc
             limit :size
            """, nativeQuery = true)
    List<ImageCard> findPageByKeyset(@Param("categoryId") Long categoryId,
                                     @Param("keyword") String keyword,
                                     @Param("tagName") String tagName,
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
              from cms_images i
             where i.visibility = 'private'
               and (cast(:categoryId as bigint) is null or i.category_id = cast(:categoryId as bigint))
               and i.id < :lastId
             order by i.id desc
             limit :size
            """, nativeQuery = true)
    List<ImageCard> findPrivatePageByKeyset(@Param("categoryId") Long categoryId,
                                            @Param("lastId") long lastId,
                                            @Param("size") int size);

    /** 翻看偏好加权：一次查出候选图片的标签关联，避免逐张 N+1。 */
    interface TagIdRow {
        Long getImageId();
        Long getTagId();
    }

    @Query(value = "select it.image_id as imageId, it.tag_id as tagId "
            + "from cms_image_tags it where it.image_id in (:imageIds)", nativeQuery = true)
    List<TagIdRow> findTagIds(@Param("imageIds") List<Long> imageIds);

    /** 授权可分发且已上架的内容数，用于运营看板与投诉时的自查。 */
    @Query(value = """
            select count(*)
              from cms_images i
             where i.status = 'published'
               and i.visibility = 'public'
               and (i.rights_flags ->> 'canRedistribute')::boolean is true
            """, nativeQuery = true)
    long countDistributable();

    boolean existsBySourceAndExternalId(String source, String externalId);

    java.util.Optional<Image> findBySourceAndExternalId(String source, String externalId);

    /** 随机命名候选去重用：标题是否已被占用（派生查询）。 */
    boolean existsByTitle(String title);

    /** 内容 SHA-256 去重（UGC 投稿与入库共用）。 */
    boolean existsBySha256(String sha256);

    // ── 管理端图库查询（全状态，含私有/未分类/无标签；仅由后台服务调用） ──────────────────────

    /** 管理端列表行投影（含未上架与私有图片、分类名与来源信息）。 */
    interface AdminImageRow {
        Long getId();

        String getTitle();

        String getAuthor();

        Integer getWidth();

        Integer getHeight();

        String getDominantColor();

        String getOriginalKey();

        Long getCategoryId();

        String getCategoryName();

        String getCategorySlug();

        String getSource();

        String getExternalId();

        String getLicense();

        String getStatus();

        String getVisibility();

        java.time.Instant getCreatedAt();

        java.time.Instant getFetchedAt();
    }

    /** 分组计数投影（状态 / 可见性 / 来源）。 */
    interface GroupCountRow {
        String getGroupKey();

        Long getCount();
    }

    @Query(value = """
            select i.id             as id,
                   i.title          as title,
                   i.author         as author,
                   i.width          as width,
                   i.height         as height,
                   i.dominant_color as dominantColor,
                   i.original_key   as originalKey,
                   i.category_id    as categoryId,
                   c.name           as categoryName,
                   c.slug           as categorySlug,
                   i.source         as source,
                   i.external_id    as externalId,
                   i.license        as license,
                   i.status         as status,
                   i.visibility     as visibility,
                   i.created_at     as createdAt,
                   i.fetched_at     as fetchedAt
              from cms_images i
              left join cms_categories c on c.id = i.category_id
             where (cast(:q as text) is null
                    or i.title ilike '%' || cast(:q as text) || '%'
                    or coalesce(i.author, '') ilike '%' || cast(:q as text) || '%'
                    or i.source ilike '%' || cast(:q as text) || '%'
                    or i.external_id ilike '%' || cast(:q as text) || '%')
               and (cast(:status as text) is null or i.status = cast(:status as text))
               and (cast(:visibility as text) is null or i.visibility = cast(:visibility as text))
               and (cast(:source as text) is null or i.source = cast(:source as text))
               and (cast(:categoryId as bigint) is null
                    or i.category_id = cast(:categoryId as bigint)
                    or i.category_id in (select c2.id from cms_categories c2
                                          where c2.parent_id = cast(:categoryId as bigint)))
               and (cast(:tagId as bigint) is null
                    or exists (select 1 from cms_image_tags it
                                where it.image_id = i.id and it.tag_id = cast(:tagId as bigint)))
               and (cast(:untagged as boolean) = false
                    or not exists (select 1 from cms_image_tags itg where itg.image_id = i.id))
               and (cast(:uncategorized as boolean) = false or i.category_id is null)
             order by i.id desc
             offset :offset rows fetch next :size rows only
            """, nativeQuery = true)
    List<AdminImageRow> findAdminPage(@Param("q") String q,
                                      @Param("status") String status,
                                      @Param("visibility") String visibility,
                                      @Param("source") String source,
                                      @Param("categoryId") Long categoryId,
                                      @Param("tagId") Long tagId,
                                      @Param("untagged") boolean untagged,
                                      @Param("uncategorized") boolean uncategorized,
                                      @Param("offset") int offset,
                                      @Param("size") int size);

    @Query(value = """
            select count(*)
              from cms_images i
             where (cast(:q as text) is null
                    or i.title ilike '%' || cast(:q as text) || '%'
                    or coalesce(i.author, '') ilike '%' || cast(:q as text) || '%'
                    or i.source ilike '%' || cast(:q as text) || '%'
                    or i.external_id ilike '%' || cast(:q as text) || '%')
               and (cast(:status as text) is null or i.status = cast(:status as text))
               and (cast(:visibility as text) is null or i.visibility = cast(:visibility as text))
               and (cast(:source as text) is null or i.source = cast(:source as text))
               and (cast(:categoryId as bigint) is null
                    or i.category_id = cast(:categoryId as bigint)
                    or i.category_id in (select c2.id from cms_categories c2
                                          where c2.parent_id = cast(:categoryId as bigint)))
               and (cast(:tagId as bigint) is null
                    or exists (select 1 from cms_image_tags it
                                where it.image_id = i.id and it.tag_id = cast(:tagId as bigint)))
               and (cast(:untagged as boolean) = false
                    or not exists (select 1 from cms_image_tags itg where itg.image_id = i.id))
               and (cast(:uncategorized as boolean) = false or i.category_id is null)
            """, nativeQuery = true)
    long countAdminPage(@Param("q") String q,
                        @Param("status") String status,
                        @Param("visibility") String visibility,
                        @Param("source") String source,
                        @Param("categoryId") Long categoryId,
                        @Param("tagId") Long tagId,
                        @Param("untagged") boolean untagged,
                        @Param("uncategorized") boolean uncategorized);

    /** 批量操作的筛选目标 ID（上限 5000，按 id 倒序）；条件与列表查询一致。 */
    @Query(value = """
            select i.id
              from cms_images i
             where (cast(:q as text) is null
                    or i.title ilike '%' || cast(:q as text) || '%'
                    or coalesce(i.author, '') ilike '%' || cast(:q as text) || '%'
                    or i.source ilike '%' || cast(:q as text) || '%'
                    or i.external_id ilike '%' || cast(:q as text) || '%')
               and (cast(:status as text) is null or i.status = cast(:status as text))
               and (cast(:visibility as text) is null or i.visibility = cast(:visibility as text))
               and (cast(:source as text) is null or i.source = cast(:source as text))
               and (cast(:categoryId as bigint) is null
                    or i.category_id = cast(:categoryId as bigint)
                    or i.category_id in (select c2.id from cms_categories c2
                                          where c2.parent_id = cast(:categoryId as bigint)))
               and (cast(:tagId as bigint) is null
                    or exists (select 1 from cms_image_tags it
                                where it.image_id = i.id and it.tag_id = cast(:tagId as bigint)))
               and (cast(:untagged as boolean) = false
                    or not exists (select 1 from cms_image_tags itg where itg.image_id = i.id))
               and (cast(:uncategorized as boolean) = false or i.category_id is null)
             order by i.id desc
             limit 5000
            """, nativeQuery = true)
    List<Long> findAdminIds(@Param("q") String q,
                            @Param("status") String status,
                            @Param("visibility") String visibility,
                            @Param("source") String source,
                            @Param("categoryId") Long categoryId,
                            @Param("tagId") Long tagId,
                            @Param("untagged") boolean untagged,
                            @Param("uncategorized") boolean uncategorized);

    @Query(value = "select i.status as groupKey, count(*) as count from cms_images i group by i.status", nativeQuery = true)
    List<GroupCountRow> countByStatus();

    @Query(value = "select i.visibility as groupKey, count(*) as count from cms_images i group by i.visibility", nativeQuery = true)
    List<GroupCountRow> countByVisibility();

    @Query(value = """
            select i.source as groupKey, count(*) as count
              from cms_images i
             group by i.source
             order by count(*) desc, i.source asc
            """, nativeQuery = true)
    List<GroupCountRow> countBySource();

    @Query(value = """
            select count(*)
              from cms_images i
             where not exists (select 1 from cms_image_tags it where it.image_id = i.id)
            """, nativeQuery = true)
    long countUntagged();

    @Query(value = "select count(*) from cms_images i where i.category_id is null", nativeQuery = true)
    long countUncategorized();
}
