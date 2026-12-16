package com.cycads.app.wallora.storage.s3;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URI;

/**
 * 由 {@link S3Properties} 构建 S3 客户端与预签名器；S3StorageService 与同步服务共用同一套构建规则。
 */
public final class S3Clients {

    private S3Clients() {
    }

    public static S3Client client(S3Properties props) {
        requireConfigured(props);
        S3ClientBuilder builder = S3Client.builder()
                .region(Region.of(props.region()))
                .credentialsProvider(credentials(props))
                .serviceConfiguration(serviceConfig(props));
        if (!props.endpointOrEmpty().isEmpty()) {
            builder.endpointOverride(URI.create(props.endpointOrEmpty()));
        }
        return builder.build();
    }

    public static S3Presigner presigner(S3Properties props) {
        requireConfigured(props);
        S3Presigner.Builder builder = S3Presigner.builder()
                .region(Region.of(props.region()))
                .credentialsProvider(credentials(props))
                .serviceConfiguration(serviceConfig(props));
        if (!props.endpointOrEmpty().isEmpty()) {
            builder.endpointOverride(URI.create(props.endpointOrEmpty()));
        }
        return builder.build();
    }

    private static StaticCredentialsProvider credentials(S3Properties props) {
        return StaticCredentialsProvider.create(
                AwsBasicCredentials.create(props.accessKey().trim(), props.secretKey().trim()));
    }

    private static S3Configuration serviceConfig(S3Properties props) {
        return S3Configuration.builder()
                .pathStyleAccessEnabled(Boolean.TRUE.equals(props.pathStyle()))
                .build();
    }

    private static void requireConfigured(S3Properties props) {
        if (!props.configured()) {
            throw new IllegalStateException(
                    "S3 存储未配置：请设置 WALLORA_S3_ENDPOINT / WALLORA_S3_REGION / WALLORA_S3_BUCKET / "
                            + "WALLORA_S3_ACCESS_KEY / WALLORA_S3_SECRET_KEY 后重试");
        }
    }
}
