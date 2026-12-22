import 'package:flutter/services.dart';

/// 本机安装包版本信息（来自 Android PackageManager）。
class AppPackageInfo {
  const AppPackageInfo({required this.versionName, required this.versionCode});

  final String versionName;
  final int versionCode;
}

/// 原生能力桥：保存到相册、设为壁纸、相册选图、缓存统计与清理、
/// 读取版本号、下载并调起 APK 安装（Android 端由 MainActivity 的 MethodChannel 实现）。
class NativeBridge {
  const NativeBridge._();

  static const MethodChannel _channel = MethodChannel('wallora/native');

  static Future<void> saveImageToGallery(
    Uint8List bytes, {
    required String fileName,
    required String mimeType,
  }) async {
    await _channel.invokeMethod<void>('saveToGallery', {
      'bytes': bytes,
      'fileName': fileName,
      'mimeType': mimeType,
    });
  }

  /// [target] 取值：`home`（桌面）/ `lock`（锁屏）/ `both`（两者）。
  static Future<void> setWallpaper(Uint8List bytes, {String target = 'both'}) async {
    await _channel.invokeMethod<void>('setWallpaper', {
      'bytes': bytes,
      'target': target,
    });
  }

  /// 打开系统相册选择图片，复制到应用私有目录后返回文件绝对路径；取消时返回 null。
  static Future<String?> pickImage({int maxSize = 2048}) async {
    return _channel.invokeMethod<String>('pickImage', {'maxSize': maxSize});
  }

  /// 删除应用私有目录下的已选图片（头像 / 背景图）。
  static Future<void> deleteStoredFile(String path) async {
    if (path.isEmpty) return;
    await _channel.invokeMethod<void>('deleteFile', {'path': path});
  }

  /// 应用缓存目录绝对路径（磁盘图片缓存放在其子目录，清空缓存时一并清理）。
  static Future<String?> cacheDir() async {
    return _channel.invokeMethod<String>('getCacheDir');
  }

  /// 应用临时缓存目录占用字节数。
  static Future<int> cacheSize() async {
    return await _channel.invokeMethod<int>('cacheSize') ?? 0;
  }

  /// 清空应用临时缓存目录。
  static Future<void> clearCache() async {
    await _channel.invokeMethod<void>('clearCache');
  }

  /// 读取当前安装包的 versionName / versionCode。
  static Future<AppPackageInfo> appInfo() async {
    final map = await _channel.invokeMapMethod<String, dynamic>('getAppInfo');
    final name = (map?['versionName'] as String?) ?? '';
    final rawCode = map?['versionCode'];
    final code = rawCode is int ? rawCode : int.tryParse('$rawCode') ?? 0;
    return AppPackageInfo(versionName: name, versionCode: code);
  }

  /// 使用系统 DownloadManager 下载 APK，完成后自动调起系统安装器。
  /// 返回 `started` 表示已开始下载；`need_permission` 表示已跳转「安装未知应用」授权页，
  /// 授权后需再次调用。
  static Future<String> downloadAndInstallApk({
    required String url,
    required String fileName,
  }) async {
    final result = await _channel.invokeMethod<String>('downloadAndInstall', {
      'url': url,
      'fileName': fileName,
    });
    return result ?? 'started';
  }
}
