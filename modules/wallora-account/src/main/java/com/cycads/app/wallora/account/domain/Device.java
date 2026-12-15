package com.cycads.app.wallora.account.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/**
 * 游客设备（devices）：设备指纹由客户端生成，服务端校验格式后登记并记录最近活跃时间/IP。
 *
 * <p>用途是游客配额与防刷的计数主体（{@code daily_quota.scope=guest, subject_id=device_fp}）；
 * 设备与账号的绑定关系在登录后补记，当前不参与鉴权判定。
 */
@Entity
@Table(name = "devices")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Device {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_fp", nullable = false, unique = true, length = 64)
    private String deviceFp;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "last_ip", length = 64)
    private String lastIp;

    @Column(name = "last_active_at")
    private OffsetDateTime lastActiveAt;

    public static Device firstSeen(String deviceFp, String ip, OffsetDateTime at) {
        Device device = new Device();
        device.deviceFp = deviceFp;
        device.lastIp = ip;
        device.lastActiveAt = at;
        return device;
    }

    public void touch(String ip, OffsetDateTime at) {
        this.lastIp = ip;
        this.lastActiveAt = at;
    }

    public void bindUser(Long userId) {
        this.userId = userId;
    }
}
