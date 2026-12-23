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

/// MockClient 只接受 http.Request，无法捕获 MultipartRequest；此处用 BaseClient 直接拦截 send。
class _UploadClient extends http.BaseClient {
  _UploadClient(this.handler);

  final Future<http.Response> Function(http.BaseRequest request) handler;

  @override
  Future<http.StreamedResponse> send(http.BaseRequest request) async {
    final response = await handler(request);
    return http.StreamedResponse(
      http.ByteStream.fromBytes(response.bodyBytes),
      response.statusCode,
      headers: response.headers,
      reasonPhrase: response.reasonPhrase,
    );
  }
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

  test('翻看队列与反馈映射到领域模型', () async {
    final client = MockClient((request) async {
      if (request.url.path == '/api/v1/swipe/feed') {
        return _json({
          'code': 0,
          'message': 'ok',
          'data': {
            'items': [
              {
                'id': 21,
                'title': '星海',
                'author': 'Wallora 用户 3',
                'width': 1080,
                'height': 1920,
                'ratio': 1.7778,
                'dominantColor': '#112233',
                'categoryId': 11,
                'imageUrl': '/files/orig.jpg',
                'thumbUrl': '/files/thumb.jpg',
                'blurDataUrl': 'data:image/jpeg;base64,AAAA',
              },
            ],
            'nextCursor': '21',
          },
        });
      }
      return _json({'code': 0, 'message': 'ok', 'data': {'imageId': 21, 'action': 'like', 'favorited': true}});
    });
    final storage = MemoryTokenStorage();
    await storage.saveTokens(_tokens);
    final api = WalloraApi(ApiClient(baseUrl: 'http://example.test', storage: storage, httpClient: client));

    final feed = await api.swipeFeed();
    expect(feed.items.single.listImageUrl, '/files/thumb.jpg');
    expect(feed.items.single.blurDataUrl, 'data:image/jpeg;base64,AAAA');
    expect(feed.nextCursor, '21');
    expect(await api.swipeFeedback(21, 'like'), isTrue);
  });

  test('投稿上传走 multipart 并携带登录态与授权字段', () async {
    late http.MultipartRequest captured;
    final client = _UploadClient((request) async {
      captured = request as http.MultipartRequest;
      return _json({
        'code': 0,
        'message': 'ok',
        'data': {
          'id': 7,
          'userId': 9,
          'title': '我的投稿',
          'fileSize': 3,
          'contentType': 'image/jpeg',
          'sha256': 'abc',
          'width': 800,
          'height': 600,
          'status': 'PENDING',
        },
      });
    });
    final storage = MemoryTokenStorage();
    await storage.saveTokens(_tokens);
    final api = WalloraApi(ApiClient(baseUrl: 'http://example.test', storage: storage, httpClient: client));

    final result = await api.submitImage(
      fileName: 'ugc.jpg',
      bytes: [1, 2, 3],
      title: '我的投稿',
      categoryId: 12,
      notes: '原创',
    );

    expect(result.status, 'PENDING');
    expect(captured.headers['Authorization'], 'Bearer access-1');
    expect(captured.fields['title'], '我的投稿');
    expect(captured.fields['categoryId'], '12');
    expect(captured.fields['notes'], '原创');
    expect(captured.files.single.field, 'file');
    expect(captured.files.single.filename, 'ugc.jpg');
  });
}
