package com.cycads.app.wallora.content.query;

import com.cycads.app.wallora.content.domain.TagType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface TagTypeRepository extends JpaRepository<TagType, String> {

    List<TagType> findAllByOrderBySortAscCodeAsc();

    @Query("select t.code from TagType t")
    List<String> findAllCodes();
}
