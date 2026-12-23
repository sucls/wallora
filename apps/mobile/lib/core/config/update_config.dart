/// 更新分发配置：版本清单与 APK 由后端提供，地址跟随用户配置的服务端地址
/// （包括端口与 `/wallora` 之类的路径前缀），不再假设必须走同主机 80/443。
///
/// 例如服务端地址为 `http://192.168.0.100/wallora` 时，清单地址为
/// `http://192.168.0.100/wallora/wallora-update/latest.json`；
/// 服务端地址为 `http://127.0.0.1:17080` 时，清单地址为
/// `http://127.0.0.1:17080/wallora-update/latest.json`。
/// nginx 只保留 `/wallora/` 一条代理，去前缀后命中后端 `/wallora-update/*`。
Uri updateManifestUri(String apiBaseUrl) {
  final base = apiBaseUrl.trim().replaceFirst(RegExp(r'/+$'), '');
  return Uri.parse('$base/wallora-update/latest.json');
}
