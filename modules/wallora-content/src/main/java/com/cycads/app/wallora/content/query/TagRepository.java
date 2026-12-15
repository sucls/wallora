package com.cycads.app.wallora.content.query;

import com.cycads.app.wallora.content.domain.Tag;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TagRepository extends JpaRepository<Tag, Long> {

    List<Tag> findByType(String type);
}
