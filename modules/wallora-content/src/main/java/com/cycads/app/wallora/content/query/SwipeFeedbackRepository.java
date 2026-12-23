package com.cycads.app.wallora.content.query;

import com.cycads.app.wallora.content.domain.SwipeFeedback;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SwipeFeedbackRepository extends JpaRepository<SwipeFeedback, Long> {

    Optional<SwipeFeedback> findByUserIdAndImageId(Long userId, Long imageId);

    Optional<SwipeFeedback> findByUserIdIsNullAndDeviceFpAndImageId(String deviceFp, Long imageId);

    @Query("select f.imageId from SwipeFeedback f where f.userId = :userId")
    List<Long> findImageIdsByUserId(@Param("userId") Long userId);

    @Query("select f.imageId from SwipeFeedback f where f.userId is null and f.deviceFp = :deviceFp")
    List<Long> findImageIdsByDeviceFp(@Param("deviceFp") String deviceFp);
}
