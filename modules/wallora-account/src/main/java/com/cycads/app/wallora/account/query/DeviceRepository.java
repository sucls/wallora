package com.cycads.app.wallora.account.query;

import com.cycads.app.wallora.account.domain.Device;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface DeviceRepository extends JpaRepository<Device, Long> {

    Optional<Device> findByDeviceFp(String deviceFp);
}
