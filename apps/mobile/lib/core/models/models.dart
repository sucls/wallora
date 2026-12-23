import 'dart:convert';
import 'dart:typed_data';

int _asInt(Object? value, [int fallback = 0]) {
  if (value is int) return value;
  if (value is num) return value.toInt();
  if (value is String) return int.tryParse(value) ?? fallback;
  return fallback;
}

int? _asNullableInt(Object? value) {
  if (value == null) return null;
  if (value is int) return value;
  if (value is num) return value.toInt();
  if (value is String) return int.tryParse(value);
  return null;
}

double _asDouble(Object? value, [double fallback = 0]) {
  if (value is num) return value.toDouble();
  if (value is String) return double.tryParse(value) ?? fallback;
  return fallback;
}

bool _asBool(Object? value) => value == true || value == 'true';

List<Map<String, dynamic>> _asMapList(Object? value) {
  if (value is! List) return const [];
  return value.whereType<Map>().map((e) => Map<String, dynamic>.from(e)).toList();
}

/// 图片卡片（列表 / 收藏 / 首页主视觉共用）。
class ImageCard {
  const ImageCard({
    required this.id,
    required this.title,
    required this.author,
    required this.width,
    required this.height,
    required this.ratio,
    required this.dominantColor,
    required this.categoryId,
    required this.imageUrl,
    this.thumbUrl,
    this.blurDataUrl,
  });

  final int id;
  final String title;
  final String? author;
  final int width;
  final int height;
  final double ratio;
  final String? dominantColor;
  final int? categoryId;

  /// 原图地址（仅兼容旧接口 / 兜底）。
  final String imageUrl;

  /// 缩略图（最长边 960）；未生成时为空。
  final String? thumbUrl;

  /// 模糊占位（极小 JPEG 的 data URL）；为空时用主色占位。
  final String? blurDataUrl;

  /// 宽高比（width / height），用于瀑布流占位高度。
  double get aspectRatio => width > 0 && height > 0 ? width / height : 0.7;

  /// 列表 / 瀑布流 / 首页精选条实际加载的地址：优先缩略图，缺失时回退原图。
  String get listImageUrl {
    final thumb = thumbUrl;
    return (thumb != null && thumb.isNotEmpty) ? thumb : imageUrl;
  }

  factory ImageCard.fromJson(Map<String, dynamic> json) => ImageCard(
        id: _asInt(json['id']),
        title: json['title'] as String? ?? '',
        author: json['author'] as String?,
        width: _asInt(json['width']),
        height: _asInt(json['height']),
        ratio: _asDouble(json['ratio']),
        dominantColor: json['dominantColor'] as String?,
        categoryId: _asNullableInt(json['categoryId']),
        imageUrl: json['imageUrl'] as String? ?? '',
        thumbUrl: json['thumbUrl'] as String?,
        blurDataUrl: json['blurDataUrl'] as String?,
      );
}

class ImageTagRef {
  const ImageTagRef({required this.id, required this.name, required this.type});

  final int id;
  final String name;
  final String type;

  factory ImageTagRef.fromJson(Map<String, dynamic> json) => ImageTagRef(
        id: _asInt(json['id']),
        name: json['name'] as String? ?? '',
        type: json['type'] as String? ?? '',
      );
}

/// 图片详情。
class ImageDetail {
  const ImageDetail({
    required this.id,
    required this.title,
    required this.author,
    required this.authorUrl,
    required this.categoryId,
    required this.categoryName,
    required this.categorySlug,
    required this.width,
    required this.height,
    required this.ratio,
    required this.dominantColor,
    required this.license,
    required this.licenseUrl,
    required this.source,
    required this.sourcePage,
    required this.attributionRequired,
    required this.imageUrl,
    required this.downloadUrl,
    required this.tags,
    this.thumbUrl,
    this.blurDataUrl,
  });

  final int id;
  final String title;
  final String? author;
  final String? authorUrl;
  final int? categoryId;
  final String? categoryName;
  final String? categorySlug;
  final int width;
  final int height;
  final double ratio;
  final String? dominantColor;
  final String? license;
  final String? licenseUrl;
  final String? source;
  final String? sourcePage;
  final bool attributionRequired;
  /// 原图地址（保存到相册 / 设为壁纸使用）。
  final String imageUrl;
  final String downloadUrl;
  final List<ImageTagRef> tags;

  /// 缩略图（最长边 960）；未生成时为空。
  final String? thumbUrl;

  /// 模糊占位（极小 JPEG 的 data URL）。
  final String? blurDataUrl;

  double get aspectRatio => width > 0 && height > 0 ? width / height : 0.7;

  factory ImageDetail.fromJson(Map<String, dynamic> json) => ImageDetail(
        id: _asInt(json['id']),
        title: json['title'] as String? ?? '',
        author: json['author'] as String?,
        authorUrl: json['authorUrl'] as String?,
        categoryId: _asNullableInt(json['categoryId']),
        categoryName: json['categoryName'] as String?,
        categorySlug: json['categorySlug'] as String?,
        width: _asInt(json['width']),
        height: _asInt(json['height']),
        ratio: _asDouble(json['ratio']),
        dominantColor: json['dominantColor'] as String?,
        license: json['license'] as String?,
        licenseUrl: json['licenseUrl'] as String?,
        source: json['source'] as String?,
        sourcePage: json['sourcePage'] as String?,
        attributionRequired: _asBool(json['attributionRequired']),
        imageUrl: json['imageUrl'] as String? ?? '',
        downloadUrl: json['downloadUrl'] as String? ?? '',
        tags: _asMapList(json['tags']).map(ImageTagRef.fromJson).toList(),
        thumbUrl: json['thumbUrl'] as String?,
        blurDataUrl: json['blurDataUrl'] as String?,
      );
}

/// 图片 / 收藏分页。
class ImagePage {
  const ImagePage({required this.items, required this.nextCursor, required this.hasMore});

  final List<ImageCard> items;
  final String? nextCursor;
  final bool hasMore;

  factory ImagePage.fromJson(Map<String, dynamic> json) => ImagePage(
        items: _asMapList(json['items']).map(ImageCard.fromJson).toList(),
        nextCursor: json['nextCursor'] as String?,
        hasMore: _asBool(json['hasMore']),
      );
}

/// 翻看卡片（探探式左右滑动）：ratio 为 height / width。
class SwipeCard {
  const SwipeCard({
    required this.id,
    required this.title,
    required this.author,
    required this.width,
    required this.height,
    required this.ratio,
    required this.dominantColor,
    required this.categoryId,
    required this.imageUrl,
    this.thumbUrl,
    this.blurDataUrl,
  });

  final int id;
  final String title;
  final String? author;
  final int width;
  final int height;
  final double ratio;
  final String? dominantColor;
  final int? categoryId;
  final String imageUrl;
  final String? thumbUrl;
  final String? blurDataUrl;

  /// 卡片优先展示缩略图（最长边 960），缺失时回退原图；点开详情再加载高清原图。
  String get listImageUrl {
    final thumb = thumbUrl;
    return (thumb != null && thumb.isNotEmpty) ? thumb : imageUrl;
  }

  factory SwipeCard.fromJson(Map<String, dynamic> json) => SwipeCard(
        id: _asInt(json['id']),
        title: json['title'] as String? ?? '',
        author: json['author'] as String?,
        width: _asInt(json['width']),
        height: _asInt(json['height']),
        ratio: _asDouble(json['ratio']),
        dominantColor: json['dominantColor'] as String?,
        categoryId: _asNullableInt(json['categoryId']),
        imageUrl: json['imageUrl'] as String? ?? '',
        thumbUrl: json['thumbUrl'] as String?,
        blurDataUrl: json['blurDataUrl'] as String?,
      );
}

class SwipeFeed {
  const SwipeFeed({required this.items, this.nextCursor});

  final List<SwipeCard> items;
  final String? nextCursor;

  factory SwipeFeed.fromJson(Map<String, dynamic> json) => SwipeFeed(
        items: _asMapList(json['items']).map(SwipeCard.fromJson).toList(),
        nextCursor: json['nextCursor'] as String?,
      );
}

/// 用户投稿状态：PENDING / APPROVED / REJECTED / REVOKED。
class SubmissionView {
  const SubmissionView({
    required this.id,
    required this.userId,
    required this.title,
    required this.fileSize,
    required this.contentType,
    required this.sha256,
    required this.width,
    required this.height,
    required this.status,
    this.categoryId,
    this.notes,
    this.imageId,
    this.reviewReason,
    this.previewUrl,
    this.createdAt,
    this.reviewedAt,
  });

  final int id;
  final int userId;
  final String title;
  final int? categoryId;
  final String? notes;
  final int fileSize;
  final String contentType;
  final String sha256;
  final int width;
  final int height;
  final String status;
  final int? imageId;
  final String? reviewReason;
  final String? previewUrl;
  final String? createdAt;
  final String? reviewedAt;

  bool get isPending => status == 'PENDING';

  factory SubmissionView.fromJson(Map<String, dynamic> json) => SubmissionView(
        id: _asInt(json['id']),
        userId: _asInt(json['userId']),
        title: json['title'] as String? ?? '',
        categoryId: _asNullableInt(json['categoryId']),
        notes: json['notes'] as String?,
        fileSize: _asInt(json['fileSize']),
        contentType: json['contentType'] as String? ?? '',
        sha256: json['sha256'] as String? ?? '',
        width: _asInt(json['width']),
        height: _asInt(json['height']),
        status: json['status'] as String? ?? '',
        imageId: _asNullableInt(json['imageId']),
        reviewReason: json['reviewReason'] as String?,
        previewUrl: json['previewUrl'] as String?,
        createdAt: json['createdAt'] as String?,
        reviewedAt: json['reviewedAt'] as String?,
      );
}

class CategoryNode {
  const CategoryNode({
    required this.id,
    required this.name,
    required this.slug,
    required this.imageCount,
    required this.parentId,
    required this.children,
  });

  final int id;
  final String name;
  final String slug;
  final int imageCount;
  final int? parentId;
  final List<CategoryNode> children;

  factory CategoryNode.fromJson(Map<String, dynamic> json) => CategoryNode(
        id: _asInt(json['id']),
        name: json['name'] as String? ?? '',
        slug: json['slug'] as String? ?? '',
        imageCount: _asInt(json['imageCount']),
        parentId: _asNullableInt(json['parentId']),
        children: _asMapList(json['children']).map(CategoryNode.fromJson).toList(),
      );
}

class TagItem {
  const TagItem({required this.id, required this.name, required this.type, required this.imageCount});

  final int id;
  final String name;
  final String type;
  final int imageCount;

  factory TagItem.fromJson(Map<String, dynamic> json) => TagItem(
        id: _asInt(json['id']),
        name: json['name'] as String? ?? '',
        type: json['type'] as String? ?? '',
        imageCount: _asInt(json['imageCount']),
      );
}

class AuthTokens {
  const AuthTokens({
    required this.accessToken,
    required this.refreshToken,
    required this.tokenType,
    required this.expiresIn,
    required this.role,
    required this.userId,
    required this.deviceFp,
  });

  final String accessToken;
  final String? refreshToken;
  final String tokenType;
  final int expiresIn;
  final String role;
  final int? userId;
  final String? deviceFp;

  factory AuthTokens.fromJson(Map<String, dynamic> json) => AuthTokens(
        accessToken: json['accessToken'] as String? ?? '',
        refreshToken: json['refreshToken'] as String?,
        tokenType: json['tokenType'] as String? ?? 'Bearer',
        expiresIn: _asInt(json['expiresIn']),
        role: json['role'] as String? ?? 'guest',
        userId: _asNullableInt(json['userId']),
        deviceFp: json['deviceFp'] as String?,
      );
}

class MeView {
  const MeView({
    required this.role,
    required this.userId,
    required this.deviceFp,
    required this.email,
    required this.phone,
    required this.nickname,
    required this.permissions,
  });

  final String role;
  final int? userId;
  final String? deviceFp;
  final String? email;
  final String? phone;
  final String? nickname;
  final List<String> permissions;

  /// 游客没有 userId；注册用户为 `user` 或 `admin`。
  bool get isGuest => userId == null;

  String get displayName {
    final nick = nickname?.trim();
    if (nick != null && nick.isNotEmpty) return nick;
    final mail = email?.trim();
    if (mail != null && mail.isNotEmpty) return mail.split('@').first;
    final tel = phone?.trim();
    if (tel != null && tel.isNotEmpty) return tel;
    return '游客';
  }

  factory MeView.fromJson(Map<String, dynamic> json) => MeView(
        role: json['role'] as String? ?? 'guest',
        userId: _asNullableInt(json['userId']),
        deviceFp: json['deviceFp'] as String?,
        email: json['email'] as String?,
        phone: json['phone'] as String?,
        nickname: json['nickname'] as String?,
        permissions: (json['permissions'] as List?)
                ?.map((e) => e.toString())
                .toList(growable: false) ??
            const [],
      );
}

/// 把服务器返回的相对文件地址（如 `/files/...`）拼成可访问的绝对地址。
String resolveApiUrl(String baseUrl, String url) {
  if (url.isEmpty) return url;
  final uri = Uri.tryParse(url);
  if (uri != null && uri.hasScheme) return url;
  final trimmed = baseUrl.endsWith('/') ? baseUrl.substring(0, baseUrl.length - 1) : baseUrl;
  return '$trimmed${url.startsWith('/') ? '' : '/'}$url';
}

/// 把 `#RRGGBB` / `RRGGBB` 解析成 ARGB 颜色；解析失败返回 null。
int? parseHexColor(String? raw) {
  if (raw == null) return null;
  var hex = raw.trim();
  if (hex.startsWith('#')) hex = hex.substring(1);
  if (hex.length == 3) {
    hex = hex.split('').map((c) => '$c$c').join();
  }
  if (hex.length != 6) return null;
  final value = int.tryParse(hex, radix: 16);
  if (value == null) return null;
  return 0xFF000000 | value;
}

Uint8List bytesFromString(String text) => Uint8List.fromList(utf8.encode(text));
