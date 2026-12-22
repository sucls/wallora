import 'dart:io';
import 'dart:typed_data';

import 'package:flutter_test/flutter_test.dart';
import 'package:wallora_mobile/core/network/image_disk_cache.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  test('并发 load 与命中磁盘缓存都能正常完成（whenComplete 不自锁）', () async {
    // flutter_test 默认把所有 HttpClient 请求 mock 成 400，这里恢复真实本地回环请求。
    final previousOverrides = HttpOverrides.current;
    HttpOverrides.global = null;
    addTearDown(() => HttpOverrides.global = previousOverrides);

    final payload = Uint8List.fromList(List<int>.generate(2048, (i) => i % 251));
    final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
    var requests = 0;
    server.listen((request) {
      requests += 1;
      request.response
        ..statusCode = 200
        ..headers.contentType = ContentType('image', 'jpeg')
        ..add(payload)
        ..close();
    });
    addTearDown(() => server.close(force: true));

    // 唯一路径，避免命中历史测试留下的缓存文件。
    final url = 'http://127.0.0.1:${server.port}/cache-test-${DateTime.now().microsecondsSinceEpoch}.jpg?exp=1&sig=a';
    final cache = ImageDiskCache.instance;

    // 同时发起两次：第一次走网络，第二次复用 inflight；两者都必须在 5 秒内返回。
    final results = await Future.wait([
      cache.load(url),
      cache.load(url),
    ]).timeout(const Duration(seconds: 5));
    expect(results[0], payload);
    expect(results[1], payload);
    expect(requests, 1);

    // 第三次命中磁盘缓存，不再发请求。
    final again = await cache.load(url).timeout(const Duration(seconds: 5));
    expect(again, payload);
    expect(requests, 1);
  });
}
