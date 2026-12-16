package com.cycads.app.wallora.content.query;

import com.cycads.app.wallora.content.domain.ImageTag;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ImageTagRepository extends JpaRepository<ImageTag, ImageTag.Key> {

    boolean existsByImageIdAndTagId(Long imageId, Long tagId);

    void deleteByTagId(Long tagId);

    void deleteByImageIdAndTagId(Long imageId, Long tagId);
}
