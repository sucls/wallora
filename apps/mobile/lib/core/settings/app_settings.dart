import 'package:material_ui/material_ui.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../config/app_config.dart';

/// 应用背景类型：默认主题底色 / 纯色 / 渐变 / 自选图片。
enum BackgroundStyle { none, solid, gradient, image }

/// 预设色板与渐变色（浅色背景会自动匹配浅色界面，深色背景匹配深色界面）。
class WalloraPresets {
  const WalloraPresets._();

  static const List<Color> solidColors = [
    Color(0xFF070A10),
    Color(0xFF0E1B2E),
    Color(0xFF0B2420),
    Color(0xFF1B1430),
    Color(0xFF2A1612),
    Color(0xFFF4F6FA),
    Color(0xFFF7EFE6),
    Color(0xFFEAF5EF),
    Color(0xFFE8F0FA),
    Color(0xFFFBEFF4),
  ];

  static const List<String> solidNames = [
    '深夜黑',
    '午夜蓝',
    '墨绿',
    '暗夜紫',
    '暖棕',
    '雾白',
    '米杏',
    '薄荷白',
    '湖蓝',
    '樱粉',
  ];

  static const List<List<Color>> gradients = [
    [Color(0xFF060B16), Color(0xFF0E2A47), Color(0xFF0E5A6B)],
    [Color(0xFF120A24), Color(0xFF3A1C68), Color(0xFF8E3B7A)],
    [Color(0xFF050B18), Color(0xFF102A4C), Color(0xFF1E4E7A)],
    [Color(0xFF1A0B12), Color(0xFF5A1E2E), Color(0xFFB4552E)],
    [Color(0xFF07130F), Color(0xFF103A2C), Color(0xFF2B6B52)],
    [Color(0xFF0A0A1A), Color(0xFF241A52), Color(0xFF4A3BA8)],
    [Color(0xFFF7F2EA), Color(0xFFF6D9C8), Color(0xFFCFE3F7)],
    [Color(0xFFF1FAF6), Color(0xFFD0EFE2), Color(0xFFDCEBF7)],
    [Color(0xFFFDF2F7), Color(0xFFF6D6E5), Color(0xFFE4DCF7)],
  ];

  static const List<String> gradientNames = [
    '极夜青',
    '暮光紫',
    '深海蓝',
    '落日橙',
    '森屿绿',
    '星河紫',
    '晨曦',
    '薄荷',
    '樱霞',
  ];

  static const double maxBlur = 24;
  static const double maxDim = 0.85;

  static bool isLightGradient(int index) {
    final colors = gradients[index.clamp(0, gradients.length - 1)];
    final avg = colors.map((c) => c.computeLuminance()).reduce((a, b) => a + b) / colors.length;
    return avg > 0.5;
  }
}

/// 全局外观与本地偏好：主题模式、背景主题、头像、悬浮导航。持久化到 SharedPreferences。
class AppSettings extends ChangeNotifier {
  static const _kThemeMode = 'wallora.settings.theme_mode';
  static const _kBgStyle = 'wallora.settings.bg_style';
  static const _kBgSolid = 'wallora.settings.bg_solid';
  static const _kBgGradient = 'wallora.settings.bg_gradient';
  static const _kBgImage = 'wallora.settings.bg_image';
  static const _kBgBlur = 'wallora.settings.bg_blur';
  static const _kBgDim = 'wallora.settings.bg_dim';
  static const _kBgTurns = 'wallora.settings.bg_turns';
  static const _kAvatar = 'wallora.settings.avatar';
  static const _kFloatingNav = 'wallora.settings.floating_nav';
  static const _kApiBaseUrl = 'wallora.settings.api_base_url';

  ThemeMode _themeMode = ThemeMode.dark;
  BackgroundStyle _backgroundStyle = BackgroundStyle.none;
  int _solidColorValue = WalloraPresets.solidColors.first.toARGB32();
  int _gradientIndex = 0;
  String? _backgroundImagePath;
  double _backgroundBlur = 6;
  double _backgroundDim = 0.45;
  int _backgroundQuarterTurns = 0;
  String? _avatarPath;
  bool _floatingNav = true;
  String _apiBaseUrl = AppConfig.apiBaseUrl;

  ThemeMode get themeMode => _themeMode;
  BackgroundStyle get backgroundStyle => _backgroundStyle;
  int get solidColorValue => _solidColorValue;
  Color get solidColor => Color(_solidColorValue);
  int get gradientIndex => _gradientIndex;
  List<Color> get gradientColors => WalloraPresets.gradients[_gradientIndex.clamp(0, WalloraPresets.gradients.length - 1)];
  String? get backgroundImagePath => _backgroundImagePath;
  double get backgroundBlur => _backgroundBlur;
  double get backgroundDim => _backgroundDim;
  int get backgroundQuarterTurns => _backgroundQuarterTurns;
  String? get avatarPath => _avatarPath;
  bool get floatingNav => _floatingNav;
  String get apiBaseUrl => _apiBaseUrl;

  bool get hasBackgroundImage =>
      _backgroundStyle == BackgroundStyle.image &&
      _backgroundImagePath != null &&
      _backgroundImagePath!.isNotEmpty;

  bool get hasCustomBackground =>
      _backgroundStyle == BackgroundStyle.solid ||
      _backgroundStyle == BackgroundStyle.gradient ||
      hasBackgroundImage;

  Future<void> load() async {
    final prefs = await SharedPreferences.getInstance();
    _themeMode = _parseThemeMode(prefs.getString(_kThemeMode));
    _backgroundStyle = _parseBackgroundStyle(prefs.getString(_kBgStyle));
    _solidColorValue = prefs.getInt(_kBgSolid) ?? WalloraPresets.solidColors.first.toARGB32();
    _gradientIndex = (prefs.getInt(_kBgGradient) ?? 0).clamp(0, WalloraPresets.gradients.length - 1);
    _backgroundImagePath = prefs.getString(_kBgImage);
    _backgroundBlur = (prefs.getDouble(_kBgBlur) ?? 6).clamp(0, WalloraPresets.maxBlur).toDouble();
    _backgroundDim = (prefs.getDouble(_kBgDim) ?? 0.45).clamp(0, WalloraPresets.maxDim).toDouble();
    _backgroundQuarterTurns = (prefs.getInt(_kBgTurns) ?? 0) % 4;
    _avatarPath = prefs.getString(_kAvatar);
    _floatingNav = prefs.getBool(_kFloatingNav) ?? true;
    final savedBase = prefs.getString(_kApiBaseUrl);
    if (savedBase != null && savedBase.trim().isNotEmpty) {
      _apiBaseUrl = normalizeApiBaseUrl(savedBase);
    }
    notifyListeners();
  }

  Future<void> setThemeMode(ThemeMode mode) async {
    if (_themeMode == mode) return;
    _themeMode = mode;
    notifyListeners();
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString(_kThemeMode, _encodeThemeMode(mode));
  }

  Future<void> setBackgroundStyle(BackgroundStyle style) async {
    if (_backgroundStyle == style) return;
    _backgroundStyle = style;
    notifyListeners();
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString(_kBgStyle, style.name);
  }

  Future<void> setSolidColor(int value) async {
    if (_solidColorValue == value) return;
    _solidColorValue = value;
    _backgroundStyle = BackgroundStyle.solid;
    notifyListeners();
    final prefs = await SharedPreferences.getInstance();
    await prefs.setInt(_kBgSolid, value);
    await prefs.setString(_kBgStyle, _backgroundStyle.name);
  }

  Future<void> setGradientIndex(int index) async {
    final next = index.clamp(0, WalloraPresets.gradients.length - 1);
    if (_gradientIndex == next && _backgroundStyle == BackgroundStyle.gradient) return;
    _gradientIndex = next;
    _backgroundStyle = BackgroundStyle.gradient;
    notifyListeners();
    final prefs = await SharedPreferences.getInstance();
    await prefs.setInt(_kBgGradient, next);
    await prefs.setString(_kBgStyle, _backgroundStyle.name);
  }

  Future<void> setBackgroundImage(String path) async {
    _backgroundImagePath = path;
    _backgroundStyle = BackgroundStyle.image;
    notifyListeners();
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString(_kBgImage, path);
    await prefs.setString(_kBgStyle, _backgroundStyle.name);
  }

  Future<void> clearBackgroundImage() async {
    _backgroundImagePath = null;
    _backgroundStyle = BackgroundStyle.none;
    notifyListeners();
    final prefs = await SharedPreferences.getInstance();
    await prefs.remove(_kBgImage);
    await prefs.setString(_kBgStyle, _backgroundStyle.name);
  }

  Future<void> setBackgroundBlur(double value) async {
    final next = value.clamp(0, WalloraPresets.maxBlur).toDouble();
    if (_backgroundBlur == next) return;
    _backgroundBlur = next;
    notifyListeners();
    final prefs = await SharedPreferences.getInstance();
    await prefs.setDouble(_kBgBlur, next);
  }

  Future<void> setBackgroundDim(double value) async {
    final next = value.clamp(0, WalloraPresets.maxDim).toDouble();
    if (_backgroundDim == next) return;
    _backgroundDim = next;
    notifyListeners();
    final prefs = await SharedPreferences.getInstance();
    await prefs.setDouble(_kBgDim, next);
  }

  Future<void> setBackgroundQuarterTurns(int turns) async {
    final next = turns % 4;
    if (_backgroundQuarterTurns == next) return;
    _backgroundQuarterTurns = next;
    notifyListeners();
    final prefs = await SharedPreferences.getInstance();
    await prefs.setInt(_kBgTurns, next);
  }

  Future<void> rotateBackground() => setBackgroundQuarterTurns(_backgroundQuarterTurns + 1);

  Future<void> setAvatarPath(String? path) async {
    if (_avatarPath == path) return;
    _avatarPath = path;
    notifyListeners();
    final prefs = await SharedPreferences.getInstance();
    if (path == null || path.isEmpty) {
      await prefs.remove(_kAvatar);
    } else {
      await prefs.setString(_kAvatar, path);
    }
  }

  Future<void> setFloatingNav(bool value) async {
    if (_floatingNav == value) return;
    _floatingNav = value;
    notifyListeners();
    final prefs = await SharedPreferences.getInstance();
    await prefs.setBool(_kFloatingNav, value);
  }

  Future<void> setApiBaseUrl(String value) async {
    final normalized = normalizeApiBaseUrl(value);
    if (_apiBaseUrl == normalized) return;
    _apiBaseUrl = normalized;
    notifyListeners();
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString(_kApiBaseUrl, normalized);
  }

  /// 去掉首尾空白与末尾斜杠，统一服务端地址格式。
  static String normalizeApiBaseUrl(String raw) {
    var value = raw.trim();
    while (value.endsWith('/')) {
      value = value.substring(0, value.length - 1);
    }
    return value;
  }

  static ThemeMode _parseThemeMode(String? raw) {
    return switch (raw) {
      'light' => ThemeMode.light,
      'system' => ThemeMode.system,
      _ => ThemeMode.dark,
    };
  }

  static String _encodeThemeMode(ThemeMode mode) {
    return switch (mode) {
      ThemeMode.light => 'light',
      ThemeMode.system => 'system',
      ThemeMode.dark => 'dark',
    };
  }

  static BackgroundStyle _parseBackgroundStyle(String? raw) {
    return BackgroundStyle.values.firstWhere(
      (style) => style.name == raw,
      orElse: () => BackgroundStyle.none,
    );
  }
}

/// 解析主题模式为明暗亮度（未考虑自定义背景的自动适配）。
Brightness resolveThemeBrightness(AppSettings settings, Brightness platformBrightness) {
  return switch (settings.themeMode) {
    ThemeMode.dark => Brightness.dark,
    ThemeMode.light => Brightness.light,
    ThemeMode.system => platformBrightness,
  };
}

/// 最终生效的界面明暗：纯色 / 渐变背景按背景本身的明暗自动匹配界面；
/// 图片与默认背景沿用主题模式（图片背景会叠一层随界面明暗变化的柔化遮罩）。
Brightness effectiveBrightness(AppSettings settings, Brightness platformBrightness) {
  switch (settings.backgroundStyle) {
    case BackgroundStyle.solid:
      return settings.solidColor.computeLuminance() > 0.5 ? Brightness.light : Brightness.dark;
    case BackgroundStyle.gradient:
      return WalloraPresets.isLightGradient(settings.gradientIndex) ? Brightness.light : Brightness.dark;
    case BackgroundStyle.image:
    case BackgroundStyle.none:
      return resolveThemeBrightness(settings, platformBrightness);
  }
}

/// 把 [AppSettings] 暴露给整棵组件树；设置变化时依赖组件自动重建。
class SettingsScope extends InheritedNotifier<AppSettings> {
  const SettingsScope({super.key, required AppSettings settings, required super.child})
      : super(notifier: settings);

  static AppSettings of(BuildContext context) {
    final scope = context.dependOnInheritedWidgetOfExactType<SettingsScope>();
    assert(scope != null, 'SettingsScope not found in widget tree');
    return scope!.notifier!;
  }

  static AppSettings? maybeOf(BuildContext context) =>
      context.dependOnInheritedWidgetOfExactType<SettingsScope>()?.notifier;
}

/// 悬浮导航栏底部为滚动内容预留的高度（不含系统手势区）。
const double kFloatingDockContentInset = 112;

/// 当前页面底部需要额外留出的空间：开启悬浮导航时给胶囊让位。
double bottomDockInset(BuildContext context) {
  final settings = SettingsScope.maybeOf(context);
  if (settings == null || !settings.floatingNav) return 0;
  return kFloatingDockContentInset + MediaQuery.paddingOf(context).bottom;
}
