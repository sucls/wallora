package com.cycads.app.wallora.ingest.adapter.directory;

import org.springframework.stereotype.Component;

import java.nio.file.Path;

/**
 * 目录扫描适配器工厂：创建时校验目录存在可读且 manifest.json 可解析，
 * 让配置错误在保存图源时即返回 400，而不是等第一次扫描才暴露。
 */
@Component
public class DirectoryAdapterFactory {

    public DirectoryAdapter create(DirectoryProfile profile) {
        Path root = Path.of(profile.path()).toAbsolutePath().normalize();
        return new DirectoryAdapter(profile, root).validate();
    }
}
