import 'dart:io';
import 'dart:ui' show ImageFilter;

import 'package:material_ui/material_ui.dart';

import '../app/theme.dart';
import '../core/config/app_config.dart';
import '../core/models/models.dart';
import '../core/settings/app_settings.dart';

/// 网络图片：统一补全相对地址、占位底色、淡入与失败兜底。
class RemoteImage extends StatelessWidget {
  const RemoteImage({
    super.key,
    required this.url,
    this.fit = BoxFit.cover,
    this.cacheWidth,
    this.placeholderColor,
  });

  final String url;
  final BoxFit fit;
  final int? cacheWidth;
  final Color? placeholderColor;

  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    final base = SettingsScope.maybeOf(context)?.apiBaseUrl ?? AppConfig.apiBaseUrl;
    final resolved = resolveApiUrl(base, url);
    final color = placeholderColor ?? p.placeholder;
    return ColoredBox(
      color: color,
      child: Image.network(
        resolved,
        fit: fit,
        cacheWidth: cacheWidth,
        width: double.infinity,
        height: double.infinity,
        gaplessPlayback: true,
        frameBuilder: (context, child, frame, wasSynchronouslyLoaded) {
          if (wasSynchronouslyLoaded) return child;
          return AnimatedOpacity(
            opacity: frame == null ? 0 : 1,
            duration: const Duration(milliseconds: 240),
            curve: Curves.easeOut,
            child: child,
          );
        },
        errorBuilder: (context, error, stackTrace) => Center(
          child: Icon(Icons.broken_image_outlined, color: p.faintIcon, size: 28),
        ),
      ),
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
          filter: ImageFilter.blur(sigmaX: blur, sigmaY: blur),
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
                  url: image.imageUrl,
                  cacheWidth: 600,
                  placeholderColor: colorValue == null ? null : Color(colorValue),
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
