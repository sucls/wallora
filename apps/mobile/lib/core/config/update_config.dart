/// 更新分发配置：版本清单与 APK 由同主机的 80/443 端口静态目录提供，
/// 与业务 API 端口（如 17080）解耦。
///
/// 例如服务端地址为 `http://192.168.0.100/wallora` 或 `http://192.168.0.100:17080` 时，
/// 更新清单地址为 `http://192.168.0.100/wallora-update/latest.json`。
Uri updateOriginUri(String apiBaseUrl) {
  final uri = Uri.parse(apiBaseUrl.trim());
  // http 走 80、https 走 443：Uri 不指定 port 时输出不带端口的标准地址。
  return Uri(
    scheme: uri.scheme == 'https' ? 'https' : 'http',
    host: uri.host,
  );
}

Uri updateManifestUri(String apiBaseUrl) {
  final origin = updateOriginUri(apiBaseUrl);
  return origin.replace(path: '/wallora-update/latest.json');
}
