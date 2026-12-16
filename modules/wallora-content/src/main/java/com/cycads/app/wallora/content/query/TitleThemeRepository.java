package com.cycads.app.wallora.content.query;

import com.cycads.app.wallora.content.domain.TitleTheme;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TitleThemeRepository extends JpaRepository<TitleTheme, String> {

    List<TitleTheme> findAllByOrderBySortAscThemeKeyAsc();
}
