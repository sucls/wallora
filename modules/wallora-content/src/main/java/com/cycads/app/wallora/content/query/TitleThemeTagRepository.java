package com.cycads.app.wallora.content.query;

import com.cycads.app.wallora.content.domain.TitleThemeTag;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TitleThemeTagRepository extends JpaRepository<TitleThemeTag, Long> {

    List<TitleThemeTag> findAllByThemeKeyOrderByTagIdAsc(String themeKey);

    List<TitleThemeTag> findAll();
}
