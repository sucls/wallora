package com.cycads.app.wallora.release.query;

import com.cycads.app.wallora.release.domain.AppRelease;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AppReleaseRepository extends JpaRepository<AppRelease, Long> {

    List<AppRelease> findAllByOrderByVersionCodeDesc();

    List<AppRelease> findByPlatformAndChannelOrderByVersionCodeDesc(String platform, String channel);

    Optional<AppRelease> findFirstByPlatformAndChannelAndStatusOrderByVersionCodeDesc(
            String platform, String channel, String status);

    Optional<AppRelease> findByPlatformAndChannelAndVersionCode(
            String platform, String channel, long versionCode);

    @Query("select max(r.versionCode) from AppRelease r where r.platform = :platform and r.channel = :channel")
    Optional<Long> findMaxVersionCode(@Param("platform") String platform, @Param("channel") String channel);

    /** 发布/回滚前把同 platform+channel 下其余 PUBLISHED 记录置为 ARCHIVED。 */
    @Modifying
    @Query("update AppRelease r set r.status = 'ARCHIVED', r.publishedAt = null "
            + "where r.platform = :platform and r.channel = :channel and r.status = 'PUBLISHED' and r.id <> :keepId")
    int archiveOthers(@Param("platform") String platform, @Param("channel") String channel, @Param("keepId") Long keepId);
}
