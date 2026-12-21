/// 应用运行配置。
///
/// 服务端地址通过编译期常量注入，避免把环境地址写死在业务代码里：
/// 局域网日常：`http://192.168.0.100/wallora`（nginx 80 端口按项目前缀映射）
/// USB 调试：`http://127.0.0.1:17080`（配合 `adb reverse tcp:17080 tcp:17080`）
///
/// 默认值 `10.0.2.2` 是 Android 模拟器访问宿主机 localhost 的别名；
/// 真机调试请改成电脑的局域网 IP。
class AppConfig {
  const AppConfig._();

  static const String apiBaseUrl = String.fromEnvironment(
    'WALLORA_API_BASE',
    defaultValue: 'http://10.0.2.2:17080',
  );

  static const String appVersion = '0.1.3';
}
