package com.cycads.app.wallora.content.query;

import com.cycads.app.wallora.content.domain.Tag;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TagRepository extends JpaRepository<Tag, Long> {

    List<Tag> findByType(String type);

    Optional<Tag> findByNameAndType(String name, String type);

    /** 标签列表投影：带「已上架且公开」图片数。 */
    interface TagCountView {
        Long getId();

        String getName();

        String getType();

        Long getImageCount();
    }

    /** 图片详情内的标签投影。 */
    interface TagRefView {
        Long getId();

        String getName();

        String getType();
    }

    @Query(value = """
            select t.id                        as id,
                   t.name                      as name,
                   t.type                      as type,
                   count(i.id)                 as imageCount
              from cms_tags t
              left join cms_image_tags it on it.tag_id = t.id
              left join cms_images i
                     on i.id = it.image_id
                    and i.status = 'published'
                    and i.visibility = 'public'
             group by t.id, t.name, t.type
             order by t.type, t.name
            """, nativeQuery = true)
    List<TagCountView> findWithPublishedCounts();

    @Query(value = """
            select t.id      as id,
                   t.name    as name,
                   t.type    as type
              from cms_tags t
              join cms_image_tags it on it.tag_id = t.id
             where it.image_id = :imageId
             order by t.type, t.name
            """, nativeQuery = true)
    List<TagRefView> findRefsByImageId(@Param("imageId") Long imageId);

    /** 批量取多张图片的标签（管理端列表用，避免逐行查询）。 */
    interface ImageTagRow {
        Long getImageId();

        Long getId();

        String getName();

        String getType();
    }

    @Query(value = """
            select it.image_id as imageId,
                   t.id        as id,
                   t.name      as name,
                   t.type      as type
              from cms_image_tags it
              join cms_tags t on t.id = it.tag_id
             where it.image_id in (:imageIds)
             order by t.type, t.name
            """, nativeQuery = true)
    List<ImageTagRow> findRefsByImageIds(@Param("imageIds") List<Long> imageIds);

    /** 管理端标签计数：统计全部图片（含未上架/私有）。 */
    @Query(value = """
            select t.id                        as id,
                   t.name                      as name,
                   t.type                      as type,
                   count(it.image_id)          as imageCount
              from cms_tags t
              left join cms_image_tags it on it.tag_id = t.id
             group by t.id, t.name, t.type
             order by t.type, t.name
            """, nativeQuery = true)
    List<TagCountView> findWithAdminCounts();
}
