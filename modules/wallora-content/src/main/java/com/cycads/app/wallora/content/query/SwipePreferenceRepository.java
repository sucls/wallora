package com.cycads.app.wallora.content.query;

import com.cycads.app.wallora.content.domain.SwipePreference;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SwipePreferenceRepository extends JpaRepository<SwipePreference, Long> {

    Optional<SwipePreference> findByUserIdAndDimensionAndRefId(Long userId, String dimension, Long refId);

    Optional<SwipePreference> findByUserIdIsNullAndDeviceFpAndDimensionAndRefId(
            String deviceFp, String dimension, Long refId);

    List<SwipePreference> findByUserId(Long userId);

    List<SwipePreference> findByUserIdIsNullAndDeviceFp(String deviceFp);
}
