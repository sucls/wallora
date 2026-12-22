package com.cycads.app.wallora.content.query;

import com.cycads.app.wallora.content.domain.ImageFile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ImageFileRepository extends JpaRepository<ImageFile, Long> {

    List<ImageFile> findByImageIdIn(Collection<Long> imageIds);

    List<ImageFile> findByImageId(Long imageId);

    Optional<ImageFile> findByImageIdAndVariantAndFormat(Long imageId, String variant, String format);
}
