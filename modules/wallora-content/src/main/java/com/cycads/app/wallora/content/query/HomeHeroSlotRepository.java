package com.cycads.app.wallora.content.query;

import com.cycads.app.wallora.content.domain.HomeHeroSlot;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface HomeHeroSlotRepository extends JpaRepository<HomeHeroSlot, Long> {

    List<HomeHeroSlot> findAllByOrderBySortOrderAsc();
}
