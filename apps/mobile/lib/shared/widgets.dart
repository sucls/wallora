import 'dart:async' show unawaited;
import 'dart:convert' show base64Decode;
import 'dart:io';
import 'dart:typed_data';
import 'dart:ui' as ui;

import 'package:material_ui/material_ui.dart';

import '../app/theme.dart';
import '../core/config/app_config.dart';
import '../core/models/models.dart';
import '../core/network/image_disk_cache.dart';
import '../core/settings/app_settings.dart';

/// 模糊占位是小尺寸 JPEG 的 data URL，同一条数据只解码一次。
final Map<String, Uint8List?> _blurPlaceholderCache = <String, Uint8List?>{};

Uint8List? _decodeBlurPlaceholder(String? dataUrl) {
  if (dataUrl == null || dataUrl.isEmpty) {
    return null;
  }
  if (_blurPlaceholderCache.length > 256) {
    _blurPlaceholderCache.clear();
  }
  return _blurPlaceholderCache.putIfAbsent(dataUrl, () {
    final comma = dataUrl.indexOf(',');
    if (comma < 0) {
      return null;
    }
    try {
      return base64Decode(dataUrl.substring(comma + 1));
    } catch (_) {
      return null;
    }
  });
}

/// 网络图片：统一补全相对地址、磁盘缓存与模糊/纯色占位。
///
/// 三阶段加载：
/// 1. 立即显示接口内联的极小模糊占位图（`blurDataUrl`，缺失时用主色底）；
/// 2. 详情 / 全屏查看可传入 `placeholderUrl`（列表缩略图或预览图），命中磁盘缓存时先显示清晰小图；
/// 3. 主地址（列表为 `thumbUrl`，详情为原图 `imageUrl`）加载完成后淡入覆盖。
///
/// 字节下载与解码改用标准的 `Image.memory`，避免自定义 ImageProvider 在部分机型上不回调首帧的问题。
class RemoteImage extends StatefulWidget {
  const RemoteImage({
    super.key,
    required this.url,
    this.fallbackUrl,
    this.placeholderUrl,
    this.fit = BoxFit.cover,
    this.cacheWidth,
    this.placeholderColor,
    this.blurDataUrl,
  });

  final String url;

  /// 主地址加载失败时的回退地址（如缩略图加载失败回退原图 / 原图失败回退预览图）；为空时显示破图占位。
  final String? fallbackUrl;

  /// 主地址加载期间先行显示的清晰占位图（详情页用列表缩略图，通常已命中磁盘缓存）；为空时用模糊占位。
  final String? placeholderUrl;
  final BoxFit fit;
  final int? cacheWidth;
  final Color? placeholderColor;

  /// 极小模糊占位图（`data:image/jpeg;base64,...`）；为空时退化为纯色占位。
  final String? blurDataUrl;

  @override
  State<RemoteImage> createState() => _RemoteImageState();
}

class _RemoteImageState extends State<RemoteImage> {
  String? _activeUrl;
  Uint8List? _bytes;
  Uint8List? _placeholderBytes;
  bool _useFallback = false;
  bool _failed = false;

  bool get _hasFallback {
    final fallback = widget.fallbackUrl;
    return fallback != null && fallback.isNotEmpty && fallback != widget.url;
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _syncUrl();
  }

  @override
  void didUpdateWidget(covariant RemoteImage oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.url != widget.url || oldWidget.fallbackUrl != widget.fallbackUrl) {
      _useFallback = false;
      _activeUrl = null;
      _bytes = null;
      _failed = false;
    }
    if (oldWidget.placeholderUrl != widget.placeholderUrl) {
      _placeholderBytes = null;
    }
    _syncUrl();
  }

  void _syncUrl() {
    final base = SettingsScope.maybeOf(context)?.apiBaseUrl ?? AppConfig.apiBaseUrl;
    _syncPlaceholder(base);
    final target = (_useFallback && _hasFallback) ? widget.fallbackUrl! : widget.url;
    final resolved = resolveApiUrl(base, target);
    if (resolved == _activeUrl) return;
    _activeUrl = resolved;
    _bytes = null;
    _failed = false;
    unawaited(_load(resolved));
  }

  /// 先尝试从磁盘缓存读取占位图（清晰小图），失败静默忽略，不阻塞主图。
  void _syncPlaceholder(String base) {
    final placeholder = widget.placeholderUrl;
    if (placeholder == null || placeholder.isEmpty || _placeholderBytes != null) return;
    final resolved = resolveApiUrl(base, placeholder);
    if (resolved == widget.url) return;
    unawaited(() async {
      try {
        final bytes = await ImageDiskCache.instance.load(resolved);
        if (!mounted || widget.placeholderUrl != placeholder) return;
        setState(() => _placeholderBytes = bytes);
      } catch (_) {
        // 占位图加载失败不影响主图加载
      }
    }());
  }

  Future<void> _load(String url) async {
    try {
      final bytes = await ImageDiskCache.instance.load(url);
      if (!mounted || _activeUrl != url) return;
      setState(() => _bytes = bytes);
    } catch (_) {
      if (!mounted || _activeUrl != url) return;
      if (!_useFallback && _hasFallback) {
        setState(() {
          _useFallback = true;
          _syncUrl();
        });
      } else {
        setState(() => _failed = true);
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    final color = widget.placeholderColor ?? p.placeholder;
    final blurBytes = _decodeBlurPlaceholder(widget.blurDataUrl);
    final bytes = _bytes;
    final placeholderBytes = _placeholderBytes;
    return ColoredBox(
      color: color,
      child: Stack(
        fit: StackFit.expand,
        children: [
          if (bytes == null && placeholderBytes == null && blurBytes != null)
            ClipRect(
              child: ImageFiltered(
                imageFilter: ui.ImageFilter.blur(sigmaX: 18, sigmaY: 18, tileMode: ui.TileMode.clamp),
                child: Transform.scale(
                  scale: 1.16,
                  child: Image.memory(
                    blurBytes,
                    fit: BoxFit.cover,
                    gaplessPlayback: true,
                    filterQuality: FilterQuality.low,
                    excludeFromSemantics: true,
                  ),
                ),
              ),
            ),
          if (bytes == null && placeholderBytes != null)
            Image.memory(
              placeholderBytes,
              fit: widget.fit,
              width: double.infinity,
              height: double.infinity,
              gaplessPlayback: true,
              cacheWidth: widget.cacheWidth,
              filterQuality: FilterQuality.medium,
            ),
          if (bytes != null)
            Image.memory(
              bytes,
              fit: widget.fit,
              width: double.infinity,
              height: double.infinity,
              gaplessPlayback: true,
              cacheWidth: widget.cacheWidth,
              filterQuality: FilterQuality.medium,
              frameBuilder: (context, child, frame, wasSynchronouslyLoaded) {
                if (wasSynchronouslyLoaded) return child;
                return AnimatedOpacity(
                  opacity: frame == null ? 0 : 1,
                  duration: const Duration(milliseconds: 220),
                  curve: Curves.easeOut,
                  child: child,
                );
              },
              errorBuilder: (context, error, stackTrace) => _failedBox(color, p.faintIcon),
            )
          else if (_failed) _failedBox(color, p.faintIcon),
        ],
      ),
    );
  }

  Widget _failedBox(Color color, Color iconColor) {
    return ColoredBox(
      color: color,
      child: Center(child: Icon(Icons.broken_image_outlined, color: iconColor, size: 28)),
    );
  }
}

/// 用户头像：有本地头像文件时显示圆形图片，否则显示渐变底 + 首字。
class UserAvatar extends StatelessWidget {
  const UserAvatar({
    super.key,
    required this.radius,
    required this.fallbackText,
    this.path,
  });

  final double radius;
  final String fallbackText;
  final String? path;

  @override
  Widget build(BuildContext context) {
    final size = radius * 2;
    final rawPath = path;
    final file = (rawPath == null || rawPath.isEmpty) ? null : File(rawPath);
    final hasImage = file != null && file.existsSync();
    Widget fallback() => Center(
          child: Text(
            fallbackText,
            style: TextStyle(
              fontSize: radius * 0.78,
              fontWeight: FontWeight.w700,
              color: Colors.white,
              shadows: const [Shadow(color: Colors.black26, blurRadius: 6)],
            ),
          ),
        );
    return Container(
      width: size,
      height: size,
      decoration: BoxDecoration(
        shape: BoxShape.circle,
        gradient: hasImage
            ? null
            : const LinearGradient(
                begin: Alignment.topLeft,
                end: Alignment.bottomRight,
                colors: [Color(0xFF22B8E6), Color(0xFF6D5DF6)],
              ),
        border: Border.all(color: Colors.white.withValues(alpha: 0.72), width: 2),
        boxShadow: [
          BoxShadow(
            color: Colors.black.withValues(alpha: 0.18),
            blurRadius: 12,
            offset: const Offset(0, 4),
          ),
        ],
      ),
      child: ClipOval(
        child: hasImage
            ? Image.file(
                file,
                width: size,
                height: size,
                fit: BoxFit.cover,
                cacheWidth: (size * 3).round(),
                errorBuilder: (_, _, _) => fallback(),
              )
            : fallback(),
      ),
    );
  }
}

/// 磨砂玻璃浮层：对背后的图片做高斯模糊，叠半透明深色底与细亮边，
/// 用于图片标题条、全屏按钮等覆盖在画面上的信息。
class GlassOverlay extends StatelessWidget {
  const GlassOverlay({
    super.key,
    required this.child,
    this.padding = const EdgeInsets.symmetric(horizontal: 10, vertical: 7),
    this.borderRadius = const BorderRadius.all(Radius.circular(11)),
    this.blur = 16,
    this.tint = const Color(0x4D080D16),
    this.borderColor = const Color(0x2EFFFFFF),
    this.shadow = true,
  });

  final Widget child;
  final EdgeInsetsGeometry padding;
  final BorderRadius borderRadius;
  final double blur;
  final Color tint;
  final Color borderColor;
  final bool shadow;

  @override
  Widget build(BuildContext context) {
    return DecoratedBox(
      decoration: BoxDecoration(
        borderRadius: borderRadius,
        boxShadow: shadow
            ? [
                BoxShadow(
                  color: Colors.black.withValues(alpha: 0.16),
                  blurRadius: 12,
                  offset: const Offset(0, 4),
                ),
              ]
            : null,
      ),
      child: ClipRRect(
        borderRadius: borderRadius,
        child: BackdropFilter(
          filter: ui.ImageFilter.blur(sigmaX: blur, sigmaY: blur),
          child: Container(
            padding: padding,
            decoration: BoxDecoration(
              color: tint,
              borderRadius: borderRadius,
              border: Border.all(color: borderColor),
            ),
            child: child,
          ),
        ),
      ),
    );
  }
}

/// 瀑布流卡片：封面 + 底部磨砂玻璃标题条。
class ImageTile extends StatelessWidget {
  const ImageTile({super.key, required this.image, required this.onTap});

  final ImageCard image;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final ratio = image.aspectRatio.clamp(0.45, 1.6).toDouble();
    final colorValue = parseHexColor(image.dominantColor);
    return Semantics(
      button: true,
      label: image.title,
      child: ClipRRect(
        borderRadius: BorderRadius.circular(14),
        child: GestureDetector(
          onTap: onTap,
          child: AspectRatio(
            aspectRatio: ratio,
            child: Stack(
              fit: StackFit.expand,
              children: [
                RemoteImage(
                  url: image.listImageUrl,
                  fallbackUrl: image.imageUrl,
                  cacheWidth: 640,
                  placeholderColor: colorValue == null ? null : Color(colorValue),
                  blurDataUrl: image.blurDataUrl,
                ),
                Positioned(
                  left: 8,
                  right: 8,
                  bottom: 8,
                  child: GlassOverlay(
                    blur: 18,
                    child: Text(
                      image.title.isEmpty ? '未命名' : image.title,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(
                        color: Colors.white,
                        fontSize: 12.5,
                        fontWeight: FontWeight.w600,
                        shadows: [Shadow(color: Colors.black54, blurRadius: 6)],
                      ),
                    ),
                  ),
                ),
                Positioned.fill(
                  child: IgnorePointer(
                    child: DecoratedBox(
                      decoration: BoxDecoration(
                        borderRadius: BorderRadius.circular(14),
                        border: Border.all(color: Colors.white.withValues(alpha: 0.09)),
                      ),
                    ),
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// 双列瀑布流：按图片高宽比估算高度，依次放入当前较矮的一列，避免明显高低差。
class WaterfallGrid extends StatelessWidget {
  const WaterfallGrid({
    super.key,
    required this.items,
    required this.onTap,
    this.spacing = 10,
  });

  final List<ImageCard> items;
  final ValueChanged<ImageCard> onTap;
  final double spacing;

  @override
  Widget build(BuildContext context) {
    if (items.isEmpty) return const SizedBox.shrink();
    final left = <ImageCard>[];
    final right = <ImageCard>[];
    var leftHeight = 0.0;
    var rightHeight = 0.0;
    for (final item in items) {
      final weight = 1 / item.aspectRatio.clamp(0.45, 1.6);
      if (leftHeight <= rightHeight) {
        left.add(item);
        leftHeight += weight;
      } else {
        right.add(item);
        rightHeight += weight;
      }
    }

    Widget column(List<ImageCard> list) {
      return Column(
        children: [
          for (final image in list)
            Padding(
              padding: EdgeInsets.only(bottom: spacing),
              child: ImageTile(image: image, onTap: () => onTap(image)),
            ),
        ],
      );
    }

    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Expanded(child: column(left)),
        SizedBox(width: spacing),
        Expanded(child: column(right)),
      ],
    );
  }
}

class CenteredError extends StatelessWidget {
  const CenteredError({super.key, required this.message, this.onRetry});

  final String message;
  final VoidCallback? onRetry;

  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    return Center(
      child: Padding(
        padding: const EdgeInsets.all(28),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(Icons.cloud_off_rounded, size: 44, color: p.faintIcon),
            const SizedBox(height: 12),
            Text(
              message,
              textAlign: TextAlign.center,
              style: TextStyle(color: p.textSecondary, height: 1.5),
            ),
            if (onRetry != null) ...[
              const SizedBox(height: 16),
              OutlinedButton.icon(
                onPressed: onRetry,
                icon: const Icon(Icons.refresh, size: 18),
                label: const Text('重试'),
              ),
            ],
          ],
        ),
      ),
    );
  }
}

class CenteredEmpty extends StatelessWidget {
  const CenteredEmpty({super.key, required this.message, this.icon = Icons.image_search_rounded});

  final String message;
  final IconData icon;

  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    return Center(
      child: Padding(
        padding: const EdgeInsets.all(28),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(icon, size: 44, color: p.faintIcon),
            const SizedBox(height: 12),
            Text(message, style: TextStyle(color: p.textSecondary)),
          ],
        ),
      ),
    );
  }
}

void showAppMessage(BuildContext context, String message) {
  final messenger = ScaffoldMessenger.maybeOf(context);
  if (messenger == null) return;
  messenger
    ..hideCurrentSnackBar()
    ..showSnackBar(SnackBar(content: Text(message)));
}
