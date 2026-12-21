import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

/// 画廊风调色板：深色为低干扰的深蓝黑 + 青色强调；浅色为雾白底 + 深海青。
/// 自定义背景（纯色 / 渐变 / 图片）时卡片与输入框变为半透明玻璃，透出背景层。
@immutable
class WalloraPalette extends ThemeExtension<WalloraPalette> {
  const WalloraPalette({
    required this.background,
    required this.surface,
    required this.surfaceHigh,
    required this.border,
    required this.textPrimary,
    required this.textSecondary,
    required this.textMuted,
    required this.textFaint,
    required this.accent,
    required this.onAccent,
    required this.placeholder,
    required this.faintIcon,
    required this.dockBackground,
    required this.dockBorder,
    required this.snackBackground,
    required this.danger,
  });

  final Color background;
  final Color surface;
  final Color surfaceHigh;
  final Color border;
  final Color textPrimary;
  final Color textSecondary;
  final Color textMuted;
  final Color textFaint;
  final Color accent;
  final Color onAccent;
  final Color placeholder;
  final Color faintIcon;
  final Color dockBackground;
  final Color dockBorder;
  final Color snackBackground;
  final Color danger;

  factory WalloraPalette.dark({required bool glass}) {
    return WalloraPalette(
      background: glass ? Colors.transparent : const Color(0xFF070A10),
      surface: glass ? const Color(0xCC10151F) : const Color(0xFF10151F),
      surfaceHigh: glass ? const Color(0xB8171E2C) : const Color(0xFF171E2C),
      border: glass ? const Color(0x24FFFFFF) : const Color(0xFF1D2737),
      textPrimary: const Color(0xFFF2F6FC),
      textSecondary: const Color(0xFFB4BFD2),
      textMuted: const Color(0xFF8A96AB),
      textFaint: const Color(0xFF6E7A90),
      accent: const Color(0xFF8CE8FF),
      onAccent: const Color(0xFF06212B),
      placeholder: const Color(0xFF141A24),
      faintIcon: const Color(0xFF55617A),
      dockBackground: const Color(0x8F0B111B),
      dockBorder: const Color(0x36FFFFFF),
      snackBackground: const Color(0xFF1C2534),
      danger: const Color(0xFFFF8A8A),
    );
  }

  factory WalloraPalette.light({required bool glass}) {
    return WalloraPalette(
      background: glass ? Colors.transparent : const Color(0xFFF4F6FA),
      surface: glass ? const Color(0xD9FFFFFF) : const Color(0xFFFFFFFF),
      surfaceHigh: glass ? const Color(0xCCE9EFF7) : const Color(0xFFE9EFF7),
      border: glass ? const Color(0x99FFFFFF) : const Color(0xFFDCE3EE),
      textPrimary: const Color(0xFF101624),
      textSecondary: const Color(0xFF465266),
      textMuted: const Color(0xFF6B7688),
      textFaint: const Color(0xFF8590A3),
      accent: const Color(0xFF0E86A8),
      onAccent: Colors.white,
      placeholder: const Color(0xFFE3E9F2),
      faintIcon: const Color(0xFFA3AEC0),
      dockBackground: const Color(0xB8FFFFFF),
      dockBorder: const Color(0xD9FFFFFF),
      snackBackground: const Color(0xFF1F2937),
      danger: const Color(0xFFD9534F),
    );
  }

  @override
  WalloraPalette copyWith({
    Color? background,
    Color? surface,
    Color? surfaceHigh,
    Color? border,
    Color? textPrimary,
    Color? textSecondary,
    Color? textMuted,
    Color? textFaint,
    Color? accent,
    Color? onAccent,
    Color? placeholder,
    Color? faintIcon,
    Color? dockBackground,
    Color? dockBorder,
    Color? snackBackground,
    Color? danger,
  }) {
    return WalloraPalette(
      background: background ?? this.background,
      surface: surface ?? this.surface,
      surfaceHigh: surfaceHigh ?? this.surfaceHigh,
      border: border ?? this.border,
      textPrimary: textPrimary ?? this.textPrimary,
      textSecondary: textSecondary ?? this.textSecondary,
      textMuted: textMuted ?? this.textMuted,
      textFaint: textFaint ?? this.textFaint,
      accent: accent ?? this.accent,
      onAccent: onAccent ?? this.onAccent,
      placeholder: placeholder ?? this.placeholder,
      faintIcon: faintIcon ?? this.faintIcon,
      dockBackground: dockBackground ?? this.dockBackground,
      dockBorder: dockBorder ?? this.dockBorder,
      snackBackground: snackBackground ?? this.snackBackground,
      danger: danger ?? this.danger,
    );
  }

  @override
  WalloraPalette lerp(ThemeExtension<WalloraPalette>? other, double t) {
    if (other is! WalloraPalette) return this;
    Color mix(Color a, Color b) => Color.lerp(a, b, t) ?? a;
    return WalloraPalette(
      background: mix(background, other.background),
      surface: mix(surface, other.surface),
      surfaceHigh: mix(surfaceHigh, other.surfaceHigh),
      border: mix(border, other.border),
      textPrimary: mix(textPrimary, other.textPrimary),
      textSecondary: mix(textSecondary, other.textSecondary),
      textMuted: mix(textMuted, other.textMuted),
      textFaint: mix(textFaint, other.textFaint),
      accent: mix(accent, other.accent),
      onAccent: mix(onAccent, other.onAccent),
      placeholder: mix(placeholder, other.placeholder),
      faintIcon: mix(faintIcon, other.faintIcon),
      dockBackground: mix(dockBackground, other.dockBackground),
      dockBorder: mix(dockBorder, other.dockBorder),
      snackBackground: mix(snackBackground, other.snackBackground),
      danger: mix(danger, other.danger),
    );
  }
}

extension WalloraPaletteContext on BuildContext {
  WalloraPalette get palette =>
      Theme.of(this).extension<WalloraPalette>() ?? WalloraPalette.dark(glass: false);
}

/// 根据明暗与是否自定义背景生成 [ThemeData]。
class WalloraTheme {
  const WalloraTheme._();

  static ThemeData build({required Brightness brightness, required bool customBackground}) {
    final dark = brightness == Brightness.dark;
    final p = dark
        ? WalloraPalette.dark(glass: customBackground)
        : WalloraPalette.light(glass: customBackground);
    final scheme = ColorScheme.fromSeed(
      seedColor: p.accent,
      brightness: brightness,
    ).copyWith(
      primary: p.accent,
      onPrimary: p.onAccent,
      secondary: p.accent,
      onSecondary: p.onAccent,
      surface: dark ? const Color(0xFF10151F) : Colors.white,
      onSurface: p.textPrimary,
      onSurfaceVariant: p.textSecondary,
      surfaceContainerHighest: p.surfaceHigh,
      outline: p.border,
      outlineVariant: p.border,
    );

    return ThemeData(
      useMaterial3: true,
      brightness: brightness,
      colorScheme: scheme,
      scaffoldBackgroundColor: p.background,
      extensions: [p],
      iconTheme: IconThemeData(color: p.textSecondary),
      appBarTheme: AppBarTheme(
        backgroundColor: customBackground ? Colors.transparent : p.background,
        systemOverlayStyle: dark ? SystemUiOverlayStyle.light : SystemUiOverlayStyle.dark,
        surfaceTintColor: Colors.transparent,
        elevation: 0,
        scrolledUnderElevation: 0,
        centerTitle: false,
        foregroundColor: p.textPrimary,
        iconTheme: IconThemeData(color: p.textPrimary),
        titleTextStyle: TextStyle(
          fontSize: 20,
          fontWeight: FontWeight.w700,
          letterSpacing: 1.2,
          color: p.textPrimary,
        ),
      ),
      cardTheme: CardThemeData(
        color: p.surface,
        elevation: 0,
        margin: EdgeInsets.zero,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
      ),
      chipTheme: ChipThemeData(
        backgroundColor: p.surfaceHigh,
        selectedColor: p.accent.withValues(alpha: dark ? 0.2 : 0.16),
        disabledColor: p.surfaceHigh,
        side: BorderSide(color: p.border),
        labelStyle: TextStyle(fontSize: 12.5, color: p.textPrimary),
        secondaryLabelStyle: TextStyle(fontSize: 12.5, color: p.textSecondary),
        checkmarkColor: p.accent,
        iconTheme: IconThemeData(color: p.textMuted, size: 18),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(20)),
      ),
      inputDecorationTheme: InputDecorationTheme(
        filled: true,
        fillColor: p.surfaceHigh,
        hintStyle: TextStyle(color: p.textMuted),
        labelStyle: TextStyle(color: p.textMuted),
        prefixIconColor: p.textMuted,
        suffixIconColor: p.textMuted,
        contentPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
        border: OutlineInputBorder(
          borderRadius: BorderRadius.circular(12),
          borderSide: BorderSide(color: p.border),
        ),
        enabledBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(12),
          borderSide: BorderSide(color: p.border),
        ),
        focusedBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(12),
          borderSide: BorderSide(color: p.accent, width: 1.4),
        ),
      ),
      filledButtonTheme: FilledButtonThemeData(
        style: FilledButton.styleFrom(
          backgroundColor: p.accent,
          foregroundColor: p.onAccent,
          disabledBackgroundColor: p.accent.withValues(alpha: 0.35),
          disabledForegroundColor: p.onAccent.withValues(alpha: 0.65),
          padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 13),
          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
          textStyle: const TextStyle(fontSize: 14.5, fontWeight: FontWeight.w600),
        ),
      ),
      outlinedButtonTheme: OutlinedButtonThemeData(
        style: OutlinedButton.styleFrom(
          foregroundColor: p.textPrimary,
          disabledForegroundColor: p.textMuted,
          padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 12),
          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
          side: BorderSide(color: p.border),
        ),
      ),
      textButtonTheme: TextButtonThemeData(
        style: TextButton.styleFrom(foregroundColor: p.accent),
      ),
      navigationBarTheme: NavigationBarThemeData(
        backgroundColor: dark ? const Color(0xFF0C111A) : Colors.white,
        elevation: 0,
        indicatorColor: p.accent.withValues(alpha: 0.16),
        surfaceTintColor: Colors.transparent,
        labelTextStyle: WidgetStateProperty.resolveWith((states) {
          final selected = states.contains(WidgetState.selected);
          return TextStyle(
            fontSize: 12,
            fontWeight: selected ? FontWeight.w600 : FontWeight.w400,
            color: selected ? p.accent : p.textMuted,
          );
        }),
        iconTheme: WidgetStateProperty.resolveWith((states) {
          final selected = states.contains(WidgetState.selected);
          return IconThemeData(color: selected ? p.accent : p.textMuted);
        }),
      ),
      snackBarTheme: SnackBarThemeData(
        backgroundColor: p.snackBackground,
        contentTextStyle: const TextStyle(color: Color(0xFFF2F6FC)),
        behavior: SnackBarBehavior.floating,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
      ),
      dialogTheme: DialogThemeData(
        backgroundColor: dark ? const Color(0xFF121925) : Colors.white,
        surfaceTintColor: Colors.transparent,
        titleTextStyle: TextStyle(fontSize: 18, fontWeight: FontWeight.w600, color: p.textPrimary),
        contentTextStyle: TextStyle(fontSize: 14, color: p.textSecondary, height: 1.5),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(20)),
      ),
      bottomSheetTheme: BottomSheetThemeData(
        backgroundColor: dark ? const Color(0xFF10151F) : Colors.white,
        modalBackgroundColor: dark ? const Color(0xFF10151F) : Colors.white,
        surfaceTintColor: Colors.transparent,
        shape: const RoundedRectangleBorder(
          borderRadius: BorderRadius.vertical(top: Radius.circular(22)),
        ),
      ),
      dividerColor: p.border,
      dividerTheme: DividerThemeData(color: p.border, thickness: 1, space: 1),
    );
  }
}
