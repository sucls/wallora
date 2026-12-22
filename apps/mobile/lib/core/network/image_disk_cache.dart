import 'dart:async';
import 'dart:io';
import 'dart:typed_data';

import 'package:http/http.dart' as http;

import '../platform/native_bridge.dart';

/// 图片磁盘缓存异常（非 200 / 空响应等）。
class ImageCacheException implements Exception {
  const ImageCacheException(this.message);

  final String message;

  @override
  String toString() => message;
}

/// 网络图片磁盘缓存：按「去掉签名参数的 URL」缓存图片字节，退出重进不重复下载。
///
/// - 缓存目录：`<App cacheDir>/wallora_images`（与设置页「清理缓存」共用同一 cacheDir）；
/// - 签名参数（exp / sig）每次刷新都会变，因此缓存键忽略 query；
/// - 并发请求同一 URL 会合并为一次下载；下载成功先写 `.tmp` 再原子重命名；
/// - 启动后异步按容量上限（200MB）淘汰最旧文件。
class ImageDiskCache {
  ImageDiskCache._();

  static final ImageDiskCache instance = ImageDiskCache._();

  static const int _maxBytes = 200 * 1024 * 1024;
  static const Duration _timeout = Duration(seconds: 25);

  Future<Directory?>? _dirFuture;
  final Map<String, Future<Uint8List>> _inflight = <String, Future<Uint8List>>{};

  /// 缓存键：去掉 query（exp/sig），同一对象路径复用缓存。
  static String cacheKeyOf(String url) {
    final index = url.indexOf('?');
    return index < 0 ? url : url.substring(0, index);
  }

  Future<Directory?> _cacheDir() {
    return _dirFuture ??= _resolveDir();
  }

  Future<Directory?> _resolveDir() async {
    String? root;
    try {
      root = await NativeBridge.cacheDir();
    } catch (_) {
      root = null;
    }
    root ??= Directory.systemTemp.path;
    final dir = Directory('$root${Platform.pathSeparator}wallora_images');
    try {
      if (!await dir.exists()) {
        await dir.create(recursive: true);
      }
    } catch (_) {
      return null;
    }
    return dir;
  }

  static String _fileName(String key) {
    // 双 32 位哈希（FNV-1a + djb2）拼文件名，避免超长 URL 直接做文件名
    var h1 = 0x811c9dc5;
    var h2 = 5381;
    for (final code in key.codeUnits) {
      h1 ^= code;
      h1 = (h1 * 0x01000193) & 0xFFFFFFFF;
      h2 = ((h2 << 5) + h2 + code) & 0xFFFFFFFF;
    }
    return '${h1.toRadixString(16)}_${h2.toRadixString(16)}.img';
  }

  /// 读取图片字节：优先命中磁盘缓存，未命中才走网络并写盘。
  Future<Uint8List> load(String url) {
    final key = cacheKeyOf(url);
    final pending = _inflight[key];
    if (pending != null) {
      return pending;
    }
    final future = _load(url, key).whenComplete(() {
      _inflight.remove(key);
    });
    _inflight[key] = future;
    return future;
  }

  Future<Uint8List> _load(String url, String key) async {
    final dir = await _cacheDir();
    File? file;
    if (dir != null) {
      file = File('${dir.path}${Platform.pathSeparator}${_fileName(key)}');
      try {
        if (await file.exists()) {
          final bytes = await file.readAsBytes();
          if (bytes.isNotEmpty) {
            return bytes;
          }
        }
      } catch (_) {
        // 读盘失败按未命中处理，继续走网络
      }
    }
    final response = await http.get(Uri.parse(url)).timeout(_timeout);
    if (response.statusCode != 200) {
      throw ImageCacheException('图片下载失败（HTTP ${response.statusCode}）');
    }
    final bytes = response.bodyBytes;
    if (bytes.isEmpty) {
      throw const ImageCacheException('图片下载失败（空响应）');
    }
    if (file != null) {
      try {
        final tmp = File('${file.path}.tmp');
        await tmp.writeAsBytes(bytes, flush: true);
        await tmp.rename(file.path);
      } catch (_) {
        // 写盘失败不影响本次渲染
      }
    }
    return bytes;
  }

  /// 超过容量上限时按修改时间删除最旧文件；启动时常驻调用，失败静默。
  Future<void> pruneIfNeeded() async {
    final dir = await _cacheDir();
    if (dir == null) return;
    try {
      final entries = <MapEntry<File, FileStat>>[];
      var total = 0;
      await for (final entity in dir.list()) {
        if (entity is! File) continue;
        try {
          final stat = await entity.stat();
          total += stat.size;
          entries.add(MapEntry(entity, stat));
        } catch (_) {
          // 忽略单个文件 stat 失败
        }
      }
      if (total <= _maxBytes) return;
      entries.sort((a, b) => a.value.modified.compareTo(b.value.modified));
      for (final entry in entries) {
        if (total <= _maxBytes) break;
        try {
          await entry.key.delete();
          total -= entry.value.size;
        } catch (_) {
          // 删除失败跳过
        }
      }
    } catch (_) {
      // 清理失败不影响使用
    }
  }

}
