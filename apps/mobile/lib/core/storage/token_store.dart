import 'dart:math';

import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../models/models.dart';

/// 令牌与设备标识的持久化抽象，便于测试注入内存实现。
abstract class TokenStorage {
  Future<String?> accessToken();

  Future<String?> refreshToken();

  Future<void> saveTokens(AuthTokens tokens);

  Future<void> clearTokens();

  /// 设备指纹（16–64 位），游客登记用；首次生成后长期保存。
  Future<String> deviceFp();
}

/// 生产实现：访问 / 刷新令牌进系统安全存储（Android Keystore 加密），
/// 设备指纹为生成值，放普通偏好存储即可。
class SecureTokenStorage implements TokenStorage {
  SecureTokenStorage({FlutterSecureStorage? secure}) : _secure = secure ?? const FlutterSecureStorage();

  static const _kAccess = 'wallora.access_token';
  static const _kRefresh = 'wallora.refresh_token';
  static const _kDeviceFp = 'wallora.device_fp';

  final FlutterSecureStorage _secure;
  SharedPreferences? _prefs;

  String? _accessCache;
  String? _refreshCache;
  bool _accessLoaded = false;
  bool _refreshLoaded = false;

  Future<SharedPreferences> _prefsInstance() async => _prefs ??= await SharedPreferences.getInstance();

  @override
  Future<String?> accessToken() async {
    if (_accessLoaded) return _accessCache;
    _accessCache = await _secure.read(key: _kAccess);
    _accessLoaded = true;
    return _accessCache;
  }

  @override
  Future<String?> refreshToken() async {
    if (_refreshLoaded) return _refreshCache;
    _refreshCache = await _secure.read(key: _kRefresh);
    _refreshLoaded = true;
    return _refreshCache;
  }

  @override
  Future<void> saveTokens(AuthTokens tokens) async {
    _accessCache = tokens.accessToken;
    _accessLoaded = true;
    await _secure.write(key: _kAccess, value: tokens.accessToken);
    final refresh = tokens.refreshToken;
    if (refresh != null && refresh.isNotEmpty) {
      _refreshCache = refresh;
      _refreshLoaded = true;
      await _secure.write(key: _kRefresh, value: refresh);
    }
  }

  @override
  Future<void> clearTokens() async {
    _accessCache = null;
    _refreshCache = null;
    _accessLoaded = true;
    _refreshLoaded = true;
    await _secure.delete(key: _kAccess);
    await _secure.delete(key: _kRefresh);
  }

  @override
  Future<String> deviceFp() async {
    final prefs = await _prefsInstance();
    final existing = prefs.getString(_kDeviceFp);
    if (existing != null && existing.length >= 16) return existing;
    final random = Random.secure();
    final buffer = StringBuffer();
    for (var i = 0; i < 32; i++) {
      buffer.write(random.nextInt(16).toRadixString(16));
    }
    final fp = buffer.toString();
    await prefs.setString(_kDeviceFp, fp);
    return fp;
  }
}

/// 测试 / 预览用内存实现。
class MemoryTokenStorage implements TokenStorage {
  MemoryTokenStorage({this.fingerprint = '0123456789abcdef0123456789abcdef'});

  final String fingerprint;
  String? _access;
  String? _refresh;

  @override
  Future<String?> accessToken() async => _access;

  @override
  Future<String?> refreshToken() async => _refresh;

  @override
  Future<void> saveTokens(AuthTokens tokens) async {
    _access = tokens.accessToken;
    if (tokens.refreshToken != null && tokens.refreshToken!.isNotEmpty) {
      _refresh = tokens.refreshToken;
    }
  }

  @override
  Future<void> clearTokens() async {
    _access = null;
    _refresh = null;
  }

  @override
  Future<String> deviceFp() async => fingerprint;
}
