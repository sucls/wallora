import 'dart:async';
import 'dart:convert';

import 'package:http/http.dart' as http;

import '../models/models.dart';
import '../storage/token_store.dart';
import 'api_exception.dart';

/// 后端统一响应外壳 `{code, message, data}`：code == 0 成功。
class ApiClient {
  ApiClient({required this.baseUrl, required this.storage, http.Client? httpClient})
      : _http = httpClient ?? http.Client();

  String baseUrl;
  final TokenStorage storage;
  final http.Client _http;

  Future<bool>? _refreshing;

  Future<dynamic> get(String path, {Map<String, String?>? query, bool auth = false}) =>
      _request('GET', path, query: query, auth: auth);

  Future<dynamic> post(String path, {Object? body, bool auth = false}) =>
      _request('POST', path, body: body, auth: auth);

  Future<dynamic> delete(String path, {bool auth = false}) => _request('DELETE', path, auth: auth);

  /// multipart/form-data 上传（用于用户投稿）；支持 401 刷新重试一次。
  Future<dynamic> upload(
    String path, {
    required String fileField,
    required String fileName,
    required List<int> bytes,
    Map<String, String> fields = const {},
    bool auth = false,
    bool allowRefresh = true,
  }) async {
    final uri = _buildUri(path, null);
    final request = http.MultipartRequest('POST', uri)
      ..headers['Accept'] = 'application/json'
      ..fields.addAll(fields)
      ..files.add(http.MultipartFile.fromBytes(fileField, bytes, filename: fileName));
    if (auth) {
      final token = await storage.accessToken();
      if (token != null && token.isNotEmpty) request.headers['Authorization'] = 'Bearer $token';
    }

    http.Response response;
    try {
      final streamed = await _http.send(request).timeout(const Duration(seconds: 60));
      response = await http.Response.fromStream(streamed);
    } on TimeoutException {
      throw const ApiException('上传超时，请检查网络后重试');
    } on ApiException {
      rethrow;
    } catch (_) {
      throw const ApiException('网络连接失败，请检查网络或服务端地址');
    }

    if (response.statusCode == 401 && auth && allowRefresh) {
      final refreshed = await _tryRefresh();
      if (refreshed) {
        return upload(path, fileField: fileField, fileName: fileName, bytes: bytes,
            fields: fields, auth: auth, allowRefresh: false);
      }
      await storage.clearTokens();
      throw const ApiException('登录已过期，请重新登录', code: 40100, statusCode: 401);
    }
    return _parseResponse(response);
  }

  void close() => _http.close();

  Future<dynamic> _request(
    String method,
    String path, {
    Map<String, String?>? query,
    Object? body,
    bool auth = false,
    bool allowRefresh = true,
  }) async {
    final uri = _buildUri(path, query);
    final headers = <String, String>{'Accept': 'application/json'};
    if (body != null) headers['Content-Type'] = 'application/json; charset=utf-8';
    if (auth) {
      final token = await storage.accessToken();
      if (token != null && token.isNotEmpty) headers['Authorization'] = 'Bearer $token';
    }

    http.Response response;
    try {
      final encoded = body == null ? null : jsonEncode(body);
      final request = switch (method) {
        'GET' => _http.get(uri, headers: headers),
        'POST' => _http.post(uri, headers: headers, body: encoded),
        'PUT' => _http.put(uri, headers: headers, body: encoded),
        'DELETE' => _http.delete(uri, headers: headers),
        _ => throw UnsupportedError('Unsupported method: $method'),
      };
      response = await request.timeout(const Duration(seconds: 15));
    } on TimeoutException {
      throw const ApiException('请求超时，请检查网络后重试');
    } on ApiException {
      rethrow;
    } catch (_) {
      throw const ApiException('网络连接失败，请检查网络或服务端地址');
    }

    if (response.statusCode == 401 && auth && allowRefresh) {
      final refreshed = await _tryRefresh();
      if (refreshed) {
        return _request(method, path, query: query, body: body, auth: auth, allowRefresh: false);
      }
      await storage.clearTokens();
      throw const ApiException('登录已过期，请重新登录', code: 40100, statusCode: 401);
    }

    return _parseResponse(response);
  }

  dynamic _parseResponse(http.Response response) {
    final decoded = _decodeBody(response);
    final httpOk = response.statusCode >= 200 && response.statusCode < 300;
    final code = decoded is Map ? decoded['code'] : null;
    if (httpOk && decoded is Map && (code == 0 || code == null)) {
      return decoded['data'];
    }

    final message = decoded is Map && decoded['message'] is String
        ? decoded['message'] as String
        : '请求失败（HTTP ${response.statusCode}）';
    throw ApiException(
      message,
      code: code is int ? code : -1,
      statusCode: response.statusCode,
    );
  }

  Uri _buildUri(String path, Map<String, String?>? query) {
    final base = baseUrl.endsWith('/') ? baseUrl.substring(0, baseUrl.length - 1) : baseUrl;
    final uri = Uri.parse('$base$path');
    if (query == null) return uri;
    final params = <String, String>{};
    query.forEach((key, value) {
      if (value != null && value.trim().isNotEmpty) params[key] = value;
    });
    return uri.replace(queryParameters: params.isEmpty ? null : params);
  }

  Object? _decodeBody(http.Response response) {
    if (response.bodyBytes.isEmpty) return null;
    try {
      final text = utf8.decode(response.bodyBytes);
      if (text.trim().isEmpty) return null;
      return jsonDecode(text);
    } on FormatException {
      return null;
    }
  }

  Future<bool> _tryRefresh() async {
    final inFlight = _refreshing;
    if (inFlight != null) return inFlight;
    final future = _doRefresh();
    _refreshing = future;
    try {
      return await future;
    } finally {
      _refreshing = null;
    }
  }

  Future<bool> _doRefresh() async {
    final refresh = await storage.refreshToken();
    if (refresh == null || refresh.isEmpty) return false;
    try {
      final data = await _request(
        'POST',
        '/api/v1/auth/refresh',
        body: {'refreshToken': refresh},
        allowRefresh: false,
      );
      if (data is Map) {
        final tokens = AuthTokens.fromJson(Map<String, dynamic>.from(data));
        if (tokens.accessToken.isEmpty) return false;
        await storage.saveTokens(tokens);
        return true;
      }
      return false;
    } on ApiException {
      return false;
    }
  }
}
