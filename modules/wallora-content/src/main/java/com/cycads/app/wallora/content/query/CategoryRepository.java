package com.cycads.app.wallora.content.query;

import com.cycads.app.wallora.content.domain.Category;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    Optional<Category> findBySlug(String slug);

    boolean existsByParentId(Long parentId);

    /** 生效分类 + 各自「已上架且公开」图片数（父级汇总在服务层完成）。 */
    @Query(value = """
            select c.id                        as id,
                   c.name                      as name,
                   c.slug                      as slug,
                   c.parent_id                 as parentId,
                   count(i.id)                 as imageCount
              from cms_categories c
              left join cms_images i
                     on i.category_id = c.id
                    and i.status = 'published'
                    and i.visibility = 'public'
             where c.status = 'active'
             group by c.id, c.name, c.slug, c.parent_id, c.sort
             order by c.sort, c.id
            """, nativeQuery = true)
    List<CategorySummary> findActiveWithCounts();
}
