import 'dart:io';
import 'dart:ui' show ImageFilter;

import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import '../core/settings/app_settings.dart';

/// 全局背景层：默认主题底色 / 纯色 / 渐变 / 自选图片（可旋转、模糊、叠加柔化遮罩）。
/// 同时负责状态栏与导航栏图标的明暗配色。
class AppBackground extends StatelessWidget {
  const AppBackground({super.key, required this.settings, required this.child});

  final AppSettings settings;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    final dark = Theme.of(context).brightness == Brightness.dark;
    final overlay = SystemUiOverlayStyle(
      statusBarColor: Colors.transparent,
      statusBarIconBrightness: dark ? Brightness.light : Brightness.dark,
      statusBarBrightness: dark ? Brightness.dark : Brightness.light,
      systemNavigationBarColor: Colors.transparent,
      systemNavigationBarDividerColor: Colors.transparent,
      systemNavigationBarIconBrightness: dark ? Brightness.light : Brightness.dark,
    );
    return AnnotatedRegion<SystemUiOverlayStyle>(
      value: overlay,
      child: Stack(
        fit: StackFit.expand,
        children: [
          RepaintBoundary(child: _buildBackground(context)),
          child,
        ],
      ),
    );
  }

  Widget _buildBackground(BuildContext context) {
    final dark = Theme.of(context).brightness == Brightness.dark;
    final baseColor = dark ? const Color(0xFF070A10) : const Color(0xFFF4F6FA);
    switch (settings.backgroundStyle) {
      case BackgroundStyle.none:
        return ColoredBox(color: dark ? const Color(0xFF070A10) : const Color(0xFFF4F6FA));
      case BackgroundStyle.solid:
        return ColoredBox(color: settings.solidColor);
      case BackgroundStyle.gradient:
        return DecoratedBox(
          decoration: BoxDecoration(
            gradient: LinearGradient(
              begin: Alignment.topLeft,
              end: Alignment.bottomRight,
              colors: settings.gradientColors,
            ),
          ),
        );
      case BackgroundStyle.image:
        final path = settings.backgroundImagePath;
        final file = (path == null || path.isEmpty) ? null : File(path);
        if (file == null || !file.existsSync()) {
          return ColoredBox(color: baseColor);
        }
        Widget image = RotatedBox(
          quarterTurns: settings.backgroundQuarterTurns,
          child: Image.file(
            file,
            fit: BoxFit.cover,
            width: double.infinity,
            height: double.infinity,
            cacheWidth: 1200,
            gaplessPlayback: true,
            errorBuilder: (_, _, _) => ColoredBox(color: baseColor),
          ),
        );
        if (settings.backgroundBlur > 0.1) {
          image = ImageFiltered(
            imageFilter: ImageFilter.blur(
              sigmaX: settings.backgroundBlur,
              sigmaY: settings.backgroundBlur,
              tileMode: TileMode.clamp,
            ),
            child: Transform.scale(scale: 1.12, child: image),
          );
        }
        return ClipRect(
          child: Stack(
            fit: StackFit.expand,
            children: [
              image,
              // 随界面明暗变化的柔化遮罩：暗色主题压暗、亮色主题提亮，保证前景文字可读。
              ColoredBox(color: baseColor.withValues(alpha: settings.backgroundDim)),
            ],
          ),
        );
    }
  }
}
