package com.cycads.app.wallora.content.query;

import com.cycads.app.wallora.content.domain.Favorite;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface FavoriteRepository extends JpaRepository<Favorite, Long> {

    Optional<Favorite> findByUserIdAndImageId(Long userId, Long imageId);

    boolean existsByUserIdAndImageId(Long userId, Long imageId);

    @Modifying
    @Query("delete from Favorite f where f.userId = :userId and f.imageId = :imageId")
    int deleteByUserIdAndImageId(@Param("userId") Long userId, @Param("imageId") Long imageId);

    /** 当前用户收藏的图片 id（倒序），供列表页标记已收藏状态。 */
    @Query("select f.imageId from Favorite f where f.userId = :userId order by f.id desc")
    List<Long> findImageIdsByUserId(@Param("userId") Long userId);

    /**
     * 收藏列表，按收藏记录 id 倒序 keyset 分页；只返回仍处于「已上架且公开」的图片，
     * 图片下架后自动从收藏列表消失，但保留收藏记录。
     */
    @Query(value = """
            select f.id           as favoriteId,
                   i.id           as id,
                   i.title        as title,
                   i.author       as author,
                   i.width        as width,
                   i.height       as height,
                   i.dominant_color as dominantColor,
                   i.original_key as originalKey,
                   i.category_id  as categoryId
              from cms_favorites f
              join cms_images i on i.id = f.image_id
             where f.user_id = :userId
               and i.status = 'published'
               and i.visibility = 'public'
               and f.id < :lastId
             order by f.id desc
             limit :size
            """, nativeQuery = true)
    List<FavoriteCard> findPageByUser(@Param("userId") Long userId,
                                      @Param("lastId") long lastId,
                                      @Param("size") int size);
}
