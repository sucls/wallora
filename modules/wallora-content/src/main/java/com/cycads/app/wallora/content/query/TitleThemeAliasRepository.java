package com.cycads.app.wallora.content.query;

import com.cycads.app.wallora.content.domain.TitleThemeAlias;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TitleThemeAliasRepository extends JpaRepository<TitleThemeAlias, Long> {

    List<TitleThemeAlias> findAllByOrderByThemeKeyAscAliasAsc();

    List<TitleThemeAlias> findByThemeKeyOrderByAliasAsc(String themeKey);

    boolean existsByAlias(String alias);
}
