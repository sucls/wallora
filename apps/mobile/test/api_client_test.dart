import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:wallora_mobile/core/models/models.dart';
import 'package:wallora_mobile/core/network/api_client.dart';
import 'package:wallora_mobile/core/network/api_exception.dart';
import 'package:wallora_mobile/core/network/wallora_api.dart';
import 'package:wallora_mobile/core/storage/token_store.dart';

http.Response _json(Object payload, [int status = 200]) {
  return http.Response.bytes(
    utf8.encode(jsonEncode(payload)),
    status,
    headers: {'content-type': 'application/json; charset=utf-8'},
  );
}

const _tokens = AuthTokens(
  accessToken: 'access-1',
  refreshToken: 'refresh-1',
  tokenType: 'Bearer',
  expiresIn: 7200,
  role: 'user',
  userId: 9,
  deviceFp: null,
);

void main() {
  test('携带 Bearer 令牌并解析统一响应 data', () async {
    late http.Request captured;
    final client = MockClient((request) async {
      captured = request;
      return _json({'code': 0, 'message': 'ok', 'data': {'ids': [1, 2]}});
    });
    final storage = MemoryTokenStorage();
    await storage.saveTokens(_tokens);
    final api = WalloraApi(ApiClient(baseUrl: 'http://example.test', storage: storage, httpClient: client));

    final ids = await api.favoriteIds();

    expect(ids, {1, 2});
    expect(captured.headers['Authorization'], 'Bearer access-1');
    expect(captured.url.toString(), 'http://example.test/api/v1/favorites/ids');
  });

  test('查询参数忽略空值并正确编码', () async {
    late Uri captured;
    final client = MockClient((request) async {
      captured = request.url;
      return _json({
        'code': 0,
        'message': 'ok',
        'data': {'items': <Object>[], 'hasMore': false, 'nextCursor': null},
      });
    });
    final api = WalloraApi(ApiClient(baseUrl: 'http://example.test', storage: MemoryTokenStorage(), httpClient: client));

    await api.images(category: 'nature-landscape', query: '   ', cursor: 'c1', size: 12);

    expect(captured.path, '/api/v1/images');
    expect(captured.queryParameters['category'], 'nature-landscape');
    expect(captured.queryParameters['cursor'], 'c1');
    expect(captured.queryParameters['size'], '12');
    expect(captured.queryParameters.containsKey('q'), isFalse);
    expect(captured.queryParameters.containsKey('tag'), isFalse);
  });

  test('401 时使用 refreshToken 刷新并重试一次', () async {
    var calls = 0;
    final client = MockClient((request) async {
      calls++;
      if (request.url.path == '/api/v1/auth/refresh') {
        final body = jsonDecode(request.body) as Map<String, dynamic>;
        expect(body['refreshToken'], 'refresh-1');
        return _json({
          'code': 0,
          'message': 'ok',
          'data': {
            'accessToken': 'access-2',
            'refreshToken': 'refresh-2',
            'tokenType': 'Bearer',
            'expiresIn': 7200,
            'role': 'user',
            'userId': 9,
          },
        });
      }
      if (request.headers['Authorization'] == 'Bearer access-2') {
        return _json({'code': 0, 'message': 'ok', 'data': {'ids': [7]}});
      }
      return _json({'code': 40100, 'message': '未登录或登录已过期'}, 401);
    });
    final storage = MemoryTokenStorage();
    await storage.saveTokens(_tokens);
    final api = WalloraApi(ApiClient(baseUrl: 'http://example.test', storage: storage, httpClient: client));

    final ids = await api.favoriteIds();

    expect(ids, {7});
    expect(await storage.accessToken(), 'access-2');
    expect(await storage.refreshToken(), 'refresh-2');
    expect(calls, 3);
  });

  test('刷新失败时清空令牌并抛出登录过期错误', () async {
    final client = MockClient((request) async {
      return _json({'code': 40100, 'message': '未登录或登录已过期'}, 401);
    });
    final storage = MemoryTokenStorage();
    await storage.saveTokens(_tokens);
    final api = WalloraApi(ApiClient(baseUrl: 'http://example.test', storage: storage, httpClient: client));

    await expectLater(
      () => api.favoriteIds(),
      throwsA(isA<ApiException>().having((e) => e.message, 'message', contains('登录已过期'))),
    );
    expect(await storage.accessToken(), isNull);
  });

  test('业务错误码映射为可读提示', () async {
    final client = MockClient((request) async {
      return _json({'code': 41001, 'message': '今日下载额度已用完'}, 429);
    });
    final api = WalloraApi(ApiClient(baseUrl: 'http://example.test', storage: MemoryTokenStorage(), httpClient: client));

    await expectLater(
      () => api.images(),
      throwsA(isA<ApiException>()
          .having((e) => e.message, 'message', '今日下载额度已用完')
          .having((e) => e.isQuotaExceeded, 'isQuotaExceeded', isTrue)),
    );
  });

  test('网络异常转为统一提示', () async {
    final client = MockClient((request) async => throw Exception('socket failed'));
    final api = WalloraApi(ApiClient(baseUrl: 'http://example.test', storage: MemoryTokenStorage(), httpClient: client));

    await expectLater(
      () => api.categories(),
      throwsA(isA<ApiException>().having((e) => e.isNetworkError, 'isNetworkError', isTrue)),
    );
  });
}
