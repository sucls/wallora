package com.cycads.app.wallora.ingest.adapter.api;

import org.springframework.stereotype.Component;

import java.util.function.Function;
import com.cycads.app.wallora.ingest.adapter.api.http.HttpTransport;
import com.cycads.app.wallora.ingest.adapter.api.http.JdkHttpTransport;

/**
 * 声明式 API 适配器工厂：默认使用 JDK HttpClient 与进程环境变量，测试可注入桩传输与环境函数。
 *
 * <p>创建时即解析 {@code ${ENV}} 引用：环境变量缺失会立即报错，便于在保存配置或加载库配置时发现，
 * 而不是等第一次采集请求发出后才暴露。
 */
@Component
public class ApiAdapterFactory {

    private final HttpTransport defaultTransport;
    private final Function<String, String> environment;

    public ApiAdapterFactory() {
        this(new JdkHttpTransport(), System::getenv);
    }

    /** 测试/定制用：注入传输与环境变量来源。 */
    public ApiAdapterFactory(HttpTransport transport, Function<String, String> environment) {
        this.defaultTransport = transport;
        this.environment = environment;
    }

    public DeclarativeApiAdapter create(ApiProfile profile) {
        return new DeclarativeApiAdapter(profile, defaultTransport, environment);
    }

    public DeclarativeApiAdapter create(ApiProfile profile, HttpTransport transport) {
        return new DeclarativeApiAdapter(profile, transport, environment);
    }
}
