package com.cycads.app.wallora.content.query;

import com.cycads.app.wallora.content.domain.TitleTerm;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TitleTermRepository extends JpaRepository<TitleTerm, Long> {

    List<TitleTerm> findAllByThemeKeyOrderByIdAsc(String themeKey);

    Optional<TitleTerm> findByThemeKeyAndKindAndTerm(String themeKey, String kind, String term);

    boolean existsByThemeKeyAndKindAndTerm(String themeKey, String kind, String term);
}
