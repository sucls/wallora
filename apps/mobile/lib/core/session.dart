import 'package:flutter/widgets.dart';

import 'models/models.dart';
import 'network/api_exception.dart';
import 'network/wallora_api.dart';
import 'storage/token_store.dart';

enum SessionPhase { loading, guest, authenticated }

/// 会话与登录态：启动时恢复令牌或登记游客；登录 / 注册 / 退出；维护收藏集合。
class Session extends ChangeNotifier {
  Session({required this.storage, required this.api});

  final TokenStorage storage;
  final WalloraApi api;

  SessionPhase phase = SessionPhase.loading;
  MeView? me;
  Set<int> favoriteIds = <int>{};
  String? lastError;

  bool get isLoading => phase == SessionPhase.loading;
  bool get isLoggedIn => phase == SessionPhase.authenticated;
  bool get isGuest => !isLoggedIn;

  /// 启动 / 重试：有令牌先校验身份，未登录或令牌失效时登记游客。
  Future<void> bootstrap() async {
    phase = SessionPhase.loading;
    lastError = null;
    notifyListeners();
    try {
      final token = await storage.accessToken();
      if (token != null && token.isNotEmpty) {
        try {
          final view = await api.me();
          me = view;
          if (view.isGuest) {
            phase = SessionPhase.guest;
          } else {
            phase = SessionPhase.authenticated;
            await _reloadFavorites();
          }
          notifyListeners();
          return;
        } on ApiException catch (e) {
          if (!e.isUnauthorized) {
            // 网络不可用时保留令牌，不把用户强行登出；展示游客态并给出错误提示。
            lastError = e.message;
            phase = SessionPhase.guest;
            notifyListeners();
            return;
          }
          await storage.clearTokens();
        }
      }
      await _loginAsGuest();
    } on ApiException catch (e) {
      lastError = e.message;
      phase = SessionPhase.guest;
      notifyListeners();
    } catch (_) {
      lastError = '初始化失败，请检查网络后重试';
      phase = SessionPhase.guest;
      notifyListeners();
    }
  }

  Future<void> _loginAsGuest() async {
    final fp = await storage.deviceFp();
    final tokens = await api.guest(fp);
    await storage.saveTokens(tokens);
    me = MeView(
      role: tokens.role,
      userId: null,
      deviceFp: fp,
      email: null,
      phone: null,
      nickname: null,
      permissions: const [],
    );
    favoriteIds = <int>{};
    phase = SessionPhase.guest;
    lastError = null;
    notifyListeners();
  }

  Future<void> login(String account, String password) async {
    final tokens = await api.login(account, password);
    await storage.saveTokens(tokens);
    await _adoptTokens(tokens);
  }

  Future<void> register({
    String? email,
    String? phone,
    required String password,
    String? nickname,
  }) async {
    final tokens = await api.register(
      email: email,
      phone: phone,
      password: password,
      nickname: nickname,
    );
    await storage.saveTokens(tokens);
    await _adoptTokens(tokens);
  }

  Future<void> _adoptTokens(AuthTokens tokens) async {
    final view = await api.me();
    me = view;
    phase = SessionPhase.authenticated;
    await _reloadFavorites();
    lastError = null;
    notifyListeners();
  }

  Future<void> logout() async {
    await storage.clearTokens();
    me = null;
    favoriteIds = <int>{};
    phase = SessionPhase.guest;
    notifyListeners();
    try {
      await _loginAsGuest();
    } on ApiException catch (e) {
      lastError = e.message;
      notifyListeners();
    }
  }

  Future<void> _reloadFavorites() async {
    try {
      favoriteIds = await api.favoriteIds();
    } on ApiException {
      favoriteIds = <int>{};
    }
  }

  /// 同步服务端的收藏状态（如翻看 like 自动收藏 / 撤回自动收藏）。
  void syncFavorite(int imageId, bool favorited) {
    if (favoriteIds.contains(imageId) == favorited) return;
    final next = Set<int>.of(favoriteIds);
    if (favorited) {
      next.add(imageId);
    } else {
      next.remove(imageId);
    }
    favoriteIds = next;
    notifyListeners();
  }

  /// 收藏 / 取消收藏；未登录时抛出 [AuthRequiredException]，由页面引导登录。
  Future<bool> toggleFavorite(int imageId) async {
    if (!isLoggedIn) throw const AuthRequiredException();
    final wasFavorited = favoriteIds.contains(imageId);
    final favorited = wasFavorited
        ? await api.removeFavorite(imageId)
        : await api.addFavorite(imageId);
    final next = Set<int>.of(favoriteIds);
    if (favorited) {
      next.add(imageId);
    } else {
      next.remove(imageId);
    }
    favoriteIds = next;
    notifyListeners();
    return favorited;
  }
}

/// 把 [Session] 暴露给整棵组件树，会话变化时依赖它的组件自动重建。
class SessionScope extends InheritedNotifier<Session> {
  const SessionScope({super.key, required Session session, required super.child}) : super(notifier: session);

  static Session of(BuildContext context) {
    final scope = context.dependOnInheritedWidgetOfExactType<SessionScope>();
    assert(scope != null, 'SessionScope not found in widget tree');
    return scope!.notifier!;
  }
}
