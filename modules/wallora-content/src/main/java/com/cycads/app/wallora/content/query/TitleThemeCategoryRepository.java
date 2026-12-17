package com.cycads.app.wallora.content.query;

import com.cycads.app.wallora.content.domain.TitleThemeCategory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TitleThemeCategoryRepository extends JpaRepository<TitleThemeCategory, Long> {

    List<TitleThemeCategory> findAllByThemeKeyOrderByCategoryIdAsc(String themeKey);

    List<TitleThemeCategory> findAll();
}
