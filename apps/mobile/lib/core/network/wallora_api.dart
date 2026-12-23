import '../models/models.dart';
import 'api_client.dart';

/// 业务接口封装：只做「路径 + 参数 → 模型」的映射，不持有页面状态。
class WalloraApi {
  const WalloraApi(this.client);

  final ApiClient client;

  Future<ImagePage> images({
    String? category,
    String? query,
    String? tag,
    String? cursor,
    int size = 24,
  }) async {
    final data = await client.get('/api/v1/images', query: {
      'category': category,
      'q': query,
      'tag': tag,
      'cursor': cursor,
      'size': '$size',
    });
    return ImagePage.fromJson(Map<String, dynamic>.from(data as Map));
  }

  Future<ImageDetail> imageDetail(int id) async {
    final data = await client.get('/api/v1/images/$id');
    return ImageDetail.fromJson(Map<String, dynamic>.from(data as Map));
  }

  Future<List<ImageCard>> homeHero() async {
    final data = await client.get('/api/v1/home-hero');
    return (data as List? ?? const [])
        .whereType<Map>()
        .map((e) => ImageCard.fromJson(Map<String, dynamic>.from(e)))
        .toList(growable: false);
  }

  Future<List<CategoryNode>> categories() async {
    final data = await client.get('/api/v1/categories');
    return (data as List? ?? const [])
        .whereType<Map>()
        .map((e) => CategoryNode.fromJson(Map<String, dynamic>.from(e)))
        .toList(growable: false);
  }

  Future<List<TagItem>> tags() async {
    final data = await client.get('/api/v1/tags');
    return (data as List? ?? const [])
        .whereType<Map>()
        .map((e) => TagItem.fromJson(Map<String, dynamic>.from(e)))
        .toList(growable: false);
  }

  Future<AuthTokens> guest(String deviceFp) async {
    final data = await client.post('/api/v1/auth/guest', body: {'deviceFp': deviceFp});
    return AuthTokens.fromJson(Map<String, dynamic>.from(data as Map));
  }

  Future<AuthTokens> login(String account, String password) async {
    final data = await client.post('/api/v1/auth/login', body: {
      'account': account,
      'password': password,
    });
    return AuthTokens.fromJson(Map<String, dynamic>.from(data as Map));
  }

  Future<AuthTokens> register({
    String? email,
    String? phone,
    required String password,
    String? nickname,
  }) async {
    final data = await client.post('/api/v1/auth/register', body: {
      'email': (email ?? '').trim().isEmpty ? null : email!.trim(),
      'phone': (phone ?? '').trim().isEmpty ? null : phone!.trim(),
      'password': password,
      'nickname': (nickname ?? '').trim().isEmpty ? null : nickname!.trim(),
    });
    return AuthTokens.fromJson(Map<String, dynamic>.from(data as Map));
  }

  Future<MeView> me() async {
    final data = await client.get('/api/v1/auth/me', auth: true);
    return MeView.fromJson(Map<String, dynamic>.from(data as Map));
  }

  Future<Set<int>> favoriteIds() async {
    final data = await client.get('/api/v1/favorites/ids', auth: true);
    final ids = data is Map ? data['ids'] : null;
    if (ids is! List) return <int>{};
    return ids.map((e) => int.tryParse('$e')).whereType<int>().toSet();
  }

  Future<ImagePage> favorites({String? cursor, int size = 24}) async {
    final data = await client.get('/api/v1/favorites', query: {
      'cursor': cursor,
      'size': '$size',
    }, auth: true);
    return ImagePage.fromJson(Map<String, dynamic>.from(data as Map));
  }

  /// 收藏 / 取消收藏；返回操作后的收藏状态。
  Future<bool> addFavorite(int imageId) async {
    final data = await client.post('/api/v1/favorites/$imageId', auth: true);
    if (data is Map && data['favorited'] is bool) return data['favorited'] as bool;
    return true;
  }

  Future<bool> removeFavorite(int imageId) async {
    final data = await client.delete('/api/v1/favorites/$imageId', auth: true);
    if (data is Map && data['favorited'] is bool) return data['favorited'] as bool;
    return false;
  }

  /// 翻看候选队列：游客与登录用户都可用（游客按 deviceFp 隔离偏好）。
  Future<SwipeFeed> swipeFeed({String? cursor, int size = 10}) async {
    final data = await client.get('/api/v1/swipe/feed', query: {
      'cursor': cursor,
      'size': '$size',
    }, auth: true);
    return SwipeFeed.fromJson(Map<String, dynamic>.from(data as Map));
  }

  /// 喜欢 / 不喜欢反馈；登录用户 like 时自动收藏，返回当前收藏状态。
  Future<bool> swipeFeedback(int imageId, String action) async {
    final data = await client.post('/api/v1/swipe/feedback', body: {
      'imageId': imageId,
      'action': action,
    }, auth: true);
    if (data is Map && data['favorited'] is bool) return data['favorited'] as bool;
    return false;
  }

  /// 撤回最近一次反馈（仅撤掉本次 like 自动创建的收藏）。
  Future<void> swipeUndo(int imageId) async {
    await client.delete('/api/v1/swipe/feedback/$imageId', auth: true);
  }

  Future<List<SubmissionView>> mySubmissions() async {
    final data = await client.get('/api/v1/submissions', auth: true);
    return (data as List? ?? const [])
        .whereType<Map>()
        .map((e) => SubmissionView.fromJson(Map<String, dynamic>.from(e)))
        .toList(growable: false);
  }

  Future<SubmissionView> submitImage({
    required String fileName,
    required List<int> bytes,
    required String title,
    int? categoryId,
    String notes = '',
  }) async {
    final fields = <String, String>{'title': title, 'notes': notes};
    if (categoryId != null) fields['categoryId'] = '$categoryId';
    final data = await client.upload(
      '/api/v1/submissions',
      fileField: 'file',
      fileName: fileName,
      bytes: bytes,
      fields: fields,
      auth: true,
    );
    return SubmissionView.fromJson(Map<String, dynamic>.from(data as Map));
  }

  Future<SubmissionView> revokeSubmission(int id) async {
    final data = await client.delete('/api/v1/submissions/$id', auth: true);
    return SubmissionView.fromJson(Map<String, dynamic>.from(data as Map));
  }
}
