import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:ui' show ImageFilter;

import 'package:flutter/services.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';

import '../../app/theme.dart';
import '../../core/config/app_config.dart';
import '../../core/config/update_config.dart';
import '../../core/models/app_update_info.dart';
import '../../core/models/models.dart';
import '../../core/platform/native_bridge.dart';
import '../../core/settings/app_settings.dart';
import '../../shared/formatters.dart';
import '../../shared/widgets.dart';

/// 设置页：主题模式（跟随系统 / 亮色 / 暗色）、背景主题（纯色 / 渐变 / 图片旋转模糊）、
/// 全屏悬浮导航、服务端地址与检查更新、缓存统计与清理。
class SettingsPage extends StatefulWidget {
  const SettingsPage({super.key});

  @override
  State<SettingsPage> createState() => _SettingsPageState();
}

class _SettingsPageState extends State<SettingsPage> {
  int _memoryCacheBytes = 0;
  int _diskCacheBytes = 0;
  bool _clearing = false;
  bool _picking = false;
  bool _checkingUpdate = false;
  AppPackageInfo? _appInfo;

  @override
  void initState() {
    super.initState();
    _refreshCache();
    _loadAppInfo();
  }

  Future<void> _loadAppInfo() async {
    try {
      final info = await NativeBridge.appInfo();
      if (!mounted) return;
      setState(() => _appInfo = info);
    } catch (_) {
      // 读取失败时回退到编译期版本号
    }
  }

  String _versionLabel() {
    final info = _appInfo;
    if (info == null || info.versionCode <= 0) return AppConfig.appVersion;
    final name = info.versionName.isNotEmpty ? info.versionName : AppConfig.appVersion;
    return '$name (${info.versionCode})';
  }

  Future<void> _editServerAddress(AppSettings settings) async {
    final saved = await showDialog<String>(
      context: context,
      builder: (_) => _ServerAddressDialog(initial: settings.apiBaseUrl),
    );
    if (saved == null || !mounted) return;
    await settings.setApiBaseUrl(saved);
    if (!mounted) return;
    showAppMessage(context, '服务端地址已更新');
  }

  Future<void> _checkUpdate(AppSettings settings) async {
    if (_checkingUpdate) return;
    setState(() => _checkingUpdate = true);
    try {
      var current = _appInfo;
      if (current == null) {
        current = await NativeBridge.appInfo();
        if (mounted) setState(() => _appInfo = current);
      }
      final manifestUri = updateManifestUri(settings.apiBaseUrl);
      final response = await http.get(manifestUri).timeout(const Duration(seconds: 8));
      if (!mounted) return;
      if (response.statusCode != 200) {
        showAppMessage(context, '检查更新失败（HTTP ${response.statusCode}），请确认服务端地址可达');
        return;
      }
      final decoded = jsonDecode(utf8.decode(response.bodyBytes));
      if (decoded is! Map) throw const FormatException('更新清单格式错误');
      final info = AppUpdateInfo.fromJson(Map<String, dynamic>.from(decoded));
      if (!info.isNewerThan(current.versionCode)) {
        showAppMessage(context, '当前已是最新版本（${current.versionName}）');
        return;
      }
      final origin = updateOriginUri(settings.apiBaseUrl).toString();
      final apkUrl = resolveApiUrl(origin, info.apkUrl);
      final confirmed = await showDialog<bool>(
        context: context,
        builder: (dialogContext) {
          final p = context.palette;
          return AlertDialog(
            title: Text('发现新版本 ${info.versionName}'),
            content: SingleChildScrollView(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                mainAxisSize: MainAxisSize.min,
                children: [
                  Text(
                    '当前版本 ${current!.versionName} (${current.versionCode}) → 新版本 ${info.versionName} (${info.versionCode})',
                    style: TextStyle(fontSize: 13, color: p.textSecondary, height: 1.5),
                  ),
                  if (info.size > 0) ...[
                    const SizedBox(height: 6),
                    Text(
                      '安装包大小 ${formatBytes(info.size)}',
                      style: TextStyle(fontSize: 12, color: p.textMuted),
                    ),
                  ],
                  if (info.sha256 != null && info.sha256!.isNotEmpty) ...[
                    const SizedBox(height: 4),
                    Text(
                      'SHA-256：${info.sha256!.substring(0, info.sha256!.length.clamp(0, 16))}…',
                      style: TextStyle(fontSize: 11.5, color: p.textFaint),
                    ),
                  ],
                  if (info.notes.isNotEmpty) ...[
                    const SizedBox(height: 12),
                    Text(
                      '更新内容',
                      style: TextStyle(fontSize: 13, fontWeight: FontWeight.w600, color: p.textPrimary),
                    ),
                    const SizedBox(height: 4),
                    Text(
                      info.notes,
                      style: TextStyle(fontSize: 13, color: p.textSecondary, height: 1.5),
                    ),
                  ],
                ],
              ),
            ),
            actions: [
              TextButton(onPressed: () => Navigator.of(dialogContext).pop(false), child: const Text('稍后')),
              FilledButton(onPressed: () => Navigator.of(dialogContext).pop(true), child: const Text('下载并安装')),
            ],
          );
        },
      );
      if (confirmed != true || !mounted) return;
      final result = await NativeBridge.downloadAndInstallApk(
        url: apkUrl,
        fileName: 'wallora-${info.versionName}.apk',
      );
      if (!mounted) return;
      if (result == 'need_permission') {
        showAppMessage(context, '请先允许 Wallora 安装未知应用，返回后再次点击「下载并安装」');
      } else {
        showAppMessage(context, '已开始下载新版本，完成后将自动调起安装');
      }
    } on FormatException catch (e) {
      if (!mounted) return;
      showAppMessage(context, '检查更新失败：${e.message}');
    } on TimeoutException {
      if (!mounted) return;
      showAppMessage(context, '检查更新超时，请确认服务端地址可达');
    } on PlatformException catch (e) {
      if (!mounted) return;
      showAppMessage(context, e.message ?? '安装更新失败');
    } catch (_) {
      if (!mounted) return;
      showAppMessage(context, '检查更新失败，请确认服务端地址可访问');
    } finally {
      if (mounted) setState(() => _checkingUpdate = false);
    }
  }

  Future<void> _refreshCache() async {
    final memory = PaintingBinding.instance.imageCache.currentSizeBytes;
    var disk = 0;
    try {
      disk = await NativeBridge.cacheSize();
    } catch (_) {
      disk = 0;
    }
    if (!mounted) return;
    setState(() {
      _memoryCacheBytes = memory;
      _diskCacheBytes = disk;
    });
  }

  Future<void> _clearCache() async {
    if (_clearing) return;
    setState(() => _clearing = true);
    try {
      PaintingBinding.instance.imageCache
        ..clear()
        ..clearLiveImages();
      await NativeBridge.clearCache();
      if (!mounted) return;
      await _refreshCache();
      if (!mounted) return;
      showAppMessage(context, '缓存已清除');
    } catch (_) {
      if (!mounted) return;
      showAppMessage(context, '清除缓存失败，请稍后重试');
    } finally {
      if (mounted) setState(() => _clearing = false);
    }
  }

  Future<void> _pickBackground(AppSettings settings) async {
    if (_picking) return;
    setState(() => _picking = true);
    try {
      final path = await NativeBridge.pickImage(maxSize: 2560);
      if (!mounted || path == null) return;
      final old = settings.backgroundImagePath;
      await settings.setBackgroundImage(path);
      if (old != null && old != path) {
        try {
          await NativeBridge.deleteStoredFile(old);
        } catch (_) {
          // 旧文件清理失败不影响当前背景
        }
      }
      if (!mounted) return;
      showAppMessage(context, '背景图片已应用');
    } on PlatformException catch (e) {
      if (!mounted) return;
      showAppMessage(context, e.message ?? '选择图片失败');
    } catch (_) {
      if (!mounted) return;
      showAppMessage(context, '选择图片失败，请重试');
    } finally {
      if (mounted) setState(() => _picking = false);
    }
  }

  Future<void> _removeBackground(AppSettings settings) async {
    final old = settings.backgroundImagePath;
    await settings.clearBackgroundImage();
    if (old != null && old.isNotEmpty) {
      try {
        await NativeBridge.deleteStoredFile(old);
      } catch (_) {
        // 忽略清理失败
      }
    }
    if (!mounted) return;
    showAppMessage(context, '已恢复默认背景');
  }

  @override
  Widget build(BuildContext context) {
    final settings = SettingsScope.of(context);
    final p = context.palette;
    return Scaffold(
      appBar: AppBar(title: const Text('设置')),
      body: ListView(
        padding: const EdgeInsets.fromLTRB(16, 6, 16, 40),
        children: [
          _sectionLabel(context, '外观'),
          _card(
            context,
            children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(14, 14, 14, 14),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    _rowTitle(context, '主题模式'),
                    const SizedBox(height: 10),
                    _ThemeModeSelector(
                      value: settings.themeMode,
                      onChanged: settings.setThemeMode,
                    ),
                    const SizedBox(height: 10),
                    Text(
                      '支持跟随系统、亮色与暗色；纯色 / 渐变背景会按背景明暗自动匹配界面深浅。',
                      style: TextStyle(fontSize: 12, color: p.textMuted, height: 1.5),
                    ),
                  ],
                ),
              ),
            ],
          ),
          const SizedBox(height: 20),
          _sectionLabel(context, '背景主题'),
          _card(
            context,
            children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(14, 14, 14, 14),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    Row(
                      children: [
                        Expanded(
                          child: _StyleTile(
                            label: '默认',
                            selected: settings.backgroundStyle == BackgroundStyle.none,
                            onTap: () => settings.setBackgroundStyle(BackgroundStyle.none),
                            preview: DecoratedBox(
                              decoration: BoxDecoration(
                                gradient: LinearGradient(
                                  begin: Alignment.topLeft,
                                  end: Alignment.bottomRight,
                                  colors: [p.surfaceHigh, p.surface],
                                ),
                              ),
                              child: Center(
                                child: Icon(Icons.auto_awesome_rounded, size: 20, color: p.textMuted),
                              ),
                            ),
                          ),
                        ),
                        const SizedBox(width: 10),
                        Expanded(
                          child: _StyleTile(
                            label: '纯色',
                            selected: settings.backgroundStyle == BackgroundStyle.solid,
                            onTap: () => settings.setBackgroundStyle(BackgroundStyle.solid),
                            preview: ColoredBox(color: settings.solidColor),
                          ),
                        ),
                        const SizedBox(width: 10),
                        Expanded(
                          child: _StyleTile(
                            label: '渐变',
                            selected: settings.backgroundStyle == BackgroundStyle.gradient,
                            onTap: () => settings.setBackgroundStyle(BackgroundStyle.gradient),
                            preview: DecoratedBox(
                              decoration: BoxDecoration(
                                gradient: LinearGradient(
                                  begin: Alignment.topLeft,
                                  end: Alignment.bottomRight,
                                  colors: settings.gradientColors,
                                ),
                              ),
                            ),
                          ),
                        ),
                        const SizedBox(width: 10),
                        Expanded(
                          child: _StyleTile(
                            label: '图片',
                            selected: settings.backgroundStyle == BackgroundStyle.image,
                            onTap: () => settings.setBackgroundStyle(BackgroundStyle.image),
                            preview: _buildImageThumb(settings),
                          ),
                        ),
                      ],
                    ),
                    if (settings.backgroundStyle == BackgroundStyle.solid) ...[
                      const SizedBox(height: 16),
                      _subTitle(context, '选择纯色'),
                      const SizedBox(height: 10),
                      _buildSolidGrid(context, settings),
                    ],
                    if (settings.backgroundStyle == BackgroundStyle.gradient) ...[
                      const SizedBox(height: 16),
                      _subTitle(context, '选择渐变'),
                      const SizedBox(height: 10),
                      _buildGradientGrid(context, settings),
                    ],
                    if (settings.backgroundStyle == BackgroundStyle.image) ...[
                      const SizedBox(height: 16),
                      _subTitle(context, '自定义背景图'),
                      const SizedBox(height: 10),
                      _buildImagePanel(context, settings),
                    ],
                  ],
                ),
              ),
            ],
          ),
          const SizedBox(height: 20),
          _sectionLabel(context, '导航与全屏'),
          _card(
            context,
            children: [
              SwitchListTile(
                contentPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 2),
                secondary: Icon(Icons.layers_rounded, color: p.accent),
                title: Text(
                  '全屏悬浮导航',
                  style: TextStyle(fontSize: 14.5, fontWeight: FontWeight.w600, color: p.textPrimary),
                ),
                subtitle: Text(
                  '内容延伸到屏幕底部，「发现 / 分类 / 收藏 / 我的」以毛玻璃胶囊悬浮显示',
                  style: TextStyle(fontSize: 12, color: p.textMuted, height: 1.5),
                ),
                value: settings.floatingNav,
                onChanged: settings.setFloatingNav,
              ),
            ],
          ),
          const SizedBox(height: 20),
          _sectionLabel(context, '服务端与更新'),
          _card(
            context,
            children: [
              ListTile(
                contentPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 2),
                leading: Icon(Icons.dns_outlined, color: p.accent),
                title: Text(
                  '服务端地址',
                  style: TextStyle(fontSize: 14.5, fontWeight: FontWeight.w600, color: p.textPrimary),
                ),
                subtitle: Text(
                  settings.apiBaseUrl,
                  style: TextStyle(fontSize: 12, color: p.textMuted),
                ),
                trailing: Icon(Icons.edit_outlined, size: 19, color: p.textMuted),
                onTap: () => _editServerAddress(settings),
              ),
              const Divider(height: 1),
              Padding(
                padding: const EdgeInsets.fromLTRB(14, 12, 10, 12),
                child: Row(
                  children: [
                    Icon(Icons.system_update_rounded, color: p.accent, size: 22),
                    const SizedBox(width: 12),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            '检查更新',
                            style: TextStyle(fontSize: 14.5, fontWeight: FontWeight.w600, color: p.textPrimary),
                          ),
                          const SizedBox(height: 3),
                          Text(
                            '当前版本 ${_versionLabel()} · 从服务端获取最新安装包',
                            style: TextStyle(fontSize: 12, color: p.textMuted),
                          ),
                        ],
                      ),
                    ),
                    TextButton(
                      onPressed: _checkingUpdate ? null : () => _checkUpdate(settings),
                      child: _checkingUpdate
                          ? const SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2))
                          : const Text('检查'),
                    ),
                  ],
                ),
              ),
              const Divider(height: 1),
              Padding(
                padding: const EdgeInsets.fromLTRB(14, 10, 14, 12),
                child: Text(
                  '新版本通过服务端下载并自动调起系统安装器；覆盖安装会保留账号、设置与收藏，首次需允许本应用安装未知应用。',
                  style: TextStyle(fontSize: 11.5, color: p.textFaint, height: 1.5),
                ),
              ),
            ],
          ),
          const SizedBox(height: 20),
          _sectionLabel(context, '存储与缓存'),
          _card(
            context,
            children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(14, 12, 10, 12),
                child: Row(
                  children: [
                    Container(
                      width: 38,
                      height: 38,
                      decoration: BoxDecoration(
                        color: p.accent.withValues(alpha: 0.14),
                        borderRadius: BorderRadius.circular(12),
                      ),
                      child: Icon(Icons.cleaning_services_rounded, color: p.accent, size: 20),
                    ),
                    const SizedBox(width: 12),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            '图片缓存',
                            style: TextStyle(fontSize: 14.5, fontWeight: FontWeight.w600, color: p.textPrimary),
                          ),
                          const SizedBox(height: 3),
                          Text(
                            '内存 ${formatBytes(_memoryCacheBytes)} · 临时目录 ${formatBytes(_diskCacheBytes)}',
                            style: TextStyle(fontSize: 12, color: p.textMuted),
                          ),
                        ],
                      ),
                    ),
                    TextButton(
                      onPressed: _clearing ? null : _clearCache,
                      child: _clearing
                          ? const SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2))
                          : const Text('清除'),
                    ),
                  ],
                ),
              ),
              const Divider(height: 1),
              Padding(
                padding: const EdgeInsets.fromLTRB(14, 10, 14, 12),
                child: Text(
                  '清除缓存不会删除登录状态、头像、背景图与已保存到相册的图片。',
                  style: TextStyle(fontSize: 11.5, color: p.textFaint, height: 1.5),
                ),
              ),
            ],
          ),
          const SizedBox(height: 24),
          Center(
            child: Text(
              'Wallora ${_versionLabel()}',
              style: TextStyle(fontSize: 12, color: p.textFaint),
            ),
          ),
        ],
      ),
    );
  }

  Widget _sectionLabel(BuildContext context, String text) {
    final p = context.palette;
    return Padding(
      padding: const EdgeInsets.fromLTRB(4, 0, 4, 8),
      child: Text(
        text,
        style: TextStyle(fontSize: 13, fontWeight: FontWeight.w600, color: p.textSecondary),
      ),
    );
  }

  Widget _rowTitle(BuildContext context, String text) {
    return Text(
      text,
      style: TextStyle(fontSize: 14.5, fontWeight: FontWeight.w600, color: context.palette.textPrimary),
    );
  }

  Widget _subTitle(BuildContext context, String text) {
    return Text(
      text,
      style: TextStyle(fontSize: 12.5, color: context.palette.textMuted),
    );
  }

  Widget _card(BuildContext context, {required List<Widget> children}) {
    final p = context.palette;
    return Container(
      decoration: BoxDecoration(
        color: p.surface,
        borderRadius: BorderRadius.circular(18),
        border: Border.all(color: p.border),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: children,
      ),
    );
  }

  Widget _buildSolidGrid(BuildContext context, AppSettings settings) {
    final p = context.palette;
    final selected = settings.solidColorValue;
    final selectedInSolid = settings.backgroundStyle == BackgroundStyle.solid;
    return GridView.builder(
      shrinkWrap: true,
      padding: EdgeInsets.zero,
      physics: const NeverScrollableScrollPhysics(),
      itemCount: WalloraPresets.solidColors.length,
      gridDelegate: const SliverGridDelegateWithFixedCrossAxisCount(
        crossAxisCount: 5,
        mainAxisSpacing: 12,
        crossAxisSpacing: 8,
        childAspectRatio: 0.92,
      ),
      itemBuilder: (context, index) {
        final color = WalloraPresets.solidColors[index];
        final value = color.toARGB32();
        final isSelected = selectedInSolid && selected == value;
        final checkColor = color.computeLuminance() > 0.5 ? const Color(0xFF101624) : Colors.white;
        return InkWell(
          borderRadius: BorderRadius.circular(14),
          onTap: () => settings.setSolidColor(value),
          child: Column(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              AnimatedContainer(
                duration: const Duration(milliseconds: 180),
                width: 40,
                height: 40,
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  color: color,
                  border: Border.all(
                    color: isSelected ? p.accent : p.border,
                    width: isSelected ? 2.6 : 1,
                  ),
                ),
                child: isSelected ? Icon(Icons.check_rounded, size: 18, color: checkColor) : null,
              ),
              const SizedBox(height: 6),
              Text(
                WalloraPresets.solidNames[index],
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: TextStyle(
                  fontSize: 10.5,
                  fontWeight: isSelected ? FontWeight.w600 : FontWeight.w400,
                  color: isSelected ? p.accent : p.textMuted,
                ),
              ),
            ],
          ),
        );
      },
    );
  }

  Widget _buildGradientGrid(BuildContext context, AppSettings settings) {
    final p = context.palette;
    final selectedInGradient = settings.backgroundStyle == BackgroundStyle.gradient;
    return GridView.builder(
      shrinkWrap: true,
      padding: EdgeInsets.zero,
      physics: const NeverScrollableScrollPhysics(),
      itemCount: WalloraPresets.gradients.length,
      gridDelegate: const SliverGridDelegateWithFixedCrossAxisCount(
        crossAxisCount: 3,
        mainAxisSpacing: 10,
        crossAxisSpacing: 10,
        childAspectRatio: 1.06,
      ),
      itemBuilder: (context, index) {
        final isSelected = selectedInGradient && settings.gradientIndex == index;
        return InkWell(
          borderRadius: BorderRadius.circular(14),
          onTap: () => settings.setGradientIndex(index),
          child: Column(
            children: [
              Expanded(
                child: Stack(
                  fit: StackFit.expand,
                  children: [
                    DecoratedBox(
                      decoration: BoxDecoration(
                        borderRadius: BorderRadius.circular(12),
                        gradient: LinearGradient(
                          begin: Alignment.topLeft,
                          end: Alignment.bottomRight,
                          colors: WalloraPresets.gradients[index],
                        ),
                        border: Border.all(
                          color: isSelected ? p.accent : p.border,
                          width: isSelected ? 2.4 : 1,
                        ),
                      ),
                    ),
                    if (isSelected)
                      const Positioned(
                        right: 6,
                        top: 6,
                        child: Icon(Icons.check_circle_rounded, size: 18, color: Colors.white),
                      ),
                  ],
                ),
              ),
              const SizedBox(height: 5),
              Text(
                WalloraPresets.gradientNames[index],
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: TextStyle(
                  fontSize: 11,
                  fontWeight: isSelected ? FontWeight.w600 : FontWeight.w400,
                  color: isSelected ? p.accent : p.textMuted,
                ),
              ),
            ],
          ),
        );
      },
    );
  }

  Widget _buildImageThumb(AppSettings settings) {
    final path = settings.backgroundImagePath;
    final file = (path == null || path.isEmpty) ? null : File(path);
    if (file == null || !file.existsSync()) {
      return Center(
        child: Icon(Icons.add_photo_alternate_outlined, size: 20, color: context.palette.textMuted),
      );
    }
    return Image.file(
      file,
      fit: BoxFit.cover,
      width: double.infinity,
      height: double.infinity,
      cacheWidth: 300,
      gaplessPlayback: true,
      errorBuilder: (_, _, _) => Center(
        child: Icon(Icons.broken_image_outlined, size: 18, color: context.palette.faintIcon),
      ),
    );
  }

  Widget _buildImagePanel(BuildContext context, AppSettings settings) {
    final p = context.palette;
    final path = settings.backgroundImagePath;
    final file = (path == null || path.isEmpty) ? null : File(path);
    final hasFile = file != null && file.existsSync();
    if (!hasFile) {
      return Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          OutlinedButton.icon(
            onPressed: _picking ? null : () => _pickBackground(settings),
            icon: _picking
                ? const SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2))
                : const Icon(Icons.photo_library_outlined, size: 18),
            label: Text(_picking ? '正在打开相册…' : '从相册选择背景图'),
          ),
          const SizedBox(height: 8),
          Text(
            '可以旋转 90°、调整模糊度与遮罩浓度；图片仅保存在本机应用私有目录。',
            style: TextStyle(fontSize: 11.5, color: p.textFaint, height: 1.5),
          ),
        ],
      );
    }
    final dark = Theme.of(context).brightness == Brightness.dark;
    final baseColor = dark ? const Color(0xFF070A10) : const Color(0xFFF4F6FA);
    Widget image = RotatedBox(
      quarterTurns: settings.backgroundQuarterTurns,
      child: Image.file(
        file,
        fit: BoxFit.cover,
        width: double.infinity,
        height: double.infinity,
        cacheWidth: 600,
        gaplessPlayback: true,
      ),
    );
    if (settings.backgroundBlur > 0.1) {
      image = ImageFiltered(
        imageFilter: ImageFilter.blur(
          sigmaX: settings.backgroundBlur * 0.6,
          sigmaY: settings.backgroundBlur * 0.6,
          tileMode: TileMode.clamp,
        ),
        child: Transform.scale(scale: 1.12, child: image),
      );
    }
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        ClipRRect(
          borderRadius: BorderRadius.circular(14),
          child: SizedBox(
            height: 156,
            child: ClipRect(
              child: Stack(
                fit: StackFit.expand,
                children: [
                  image,
                  ColoredBox(color: baseColor.withValues(alpha: settings.backgroundDim)),
                ],
              ),
            ),
          ),
        ),
        const SizedBox(height: 12),
        Row(
          children: [
            Expanded(
              child: OutlinedButton.icon(
                onPressed: settings.rotateBackground,
                icon: const Icon(Icons.rotate_right_rounded, size: 18),
                label: Text('旋转 90° · ${settings.backgroundQuarterTurns * 90}°'),
              ),
            ),
            const SizedBox(width: 8),
            Expanded(
              child: OutlinedButton.icon(
                onPressed: _picking ? null : () => _pickBackground(settings),
                icon: const Icon(Icons.photo_library_outlined, size: 18),
                label: const Text('更换图片'),
              ),
            ),
          ],
        ),
        Align(
          alignment: Alignment.centerRight,
          child: TextButton.icon(
            onPressed: () => _removeBackground(settings),
            icon: const Icon(Icons.delete_outline_rounded, size: 17),
            label: const Text('移除背景图'),
          ),
        ),
        _sliderRow(
          context,
          label: '模糊',
          valueText: '${settings.backgroundBlur.round()}',
          slider: Slider(
            value: settings.backgroundBlur.clamp(0, WalloraPresets.maxBlur).toDouble(),
            min: 0,
            max: WalloraPresets.maxBlur,
            divisions: 24,
            label: '${settings.backgroundBlur.round()}',
            onChanged: settings.setBackgroundBlur,
          ),
        ),
        _sliderRow(
          context,
          label: '遮罩',
          valueText: '${(settings.backgroundDim * 100).round()}%',
          slider: Slider(
            value: settings.backgroundDim.clamp(0, WalloraPresets.maxDim).toDouble(),
            min: 0,
            max: WalloraPresets.maxDim,
            divisions: 17,
            label: '${(settings.backgroundDim * 100).round()}%',
            onChanged: settings.setBackgroundDim,
          ),
        ),
      ],
    );
  }

  Widget _sliderRow(
    BuildContext context, {
    required String label,
    required String valueText,
    required Widget slider,
  }) {
    final p = context.palette;
    return Row(
      children: [
        SizedBox(
          width: 38,
          child: Text(label, style: TextStyle(fontSize: 12.5, color: p.textSecondary)),
        ),
        Expanded(child: slider),
        SizedBox(
          width: 40,
          child: Text(
            valueText,
            textAlign: TextAlign.right,
            style: TextStyle(fontSize: 12, color: p.textMuted),
          ),
        ),
      ],
    );
  }
}

/// 主题模式三选一：跟随系统 / 亮色 / 暗色。
class _ThemeModeSelector extends StatelessWidget {
  const _ThemeModeSelector({required this.value, required this.onChanged});

  final ThemeMode value;
  final ValueChanged<ThemeMode> onChanged;

  static const _options = [
    (mode: ThemeMode.system, label: '跟随系统', icon: Icons.brightness_auto_rounded),
    (mode: ThemeMode.light, label: '亮色', icon: Icons.light_mode_rounded),
    (mode: ThemeMode.dark, label: '暗色', icon: Icons.dark_mode_rounded),
  ];

  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    return Container(
      padding: const EdgeInsets.all(3),
      decoration: BoxDecoration(
        color: p.surfaceHigh,
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: p.border),
      ),
      child: Row(
        children: [
          for (final option in _options)
            Expanded(
              child: Semantics(
                button: true,
                selected: value == option.mode,
                child: Material(
                  color: Colors.transparent,
                  child: InkWell(
                    borderRadius: BorderRadius.circular(11),
                    onTap: () => onChanged(option.mode),
                    child: AnimatedContainer(
                      duration: const Duration(milliseconds: 180),
                      height: 38,
                      decoration: BoxDecoration(
                        color: value == option.mode ? p.accent : Colors.transparent,
                        borderRadius: BorderRadius.circular(11),
                      ),
                      child: Row(
                        mainAxisAlignment: MainAxisAlignment.center,
                        children: [
                          Icon(
                            option.icon,
                            size: 15,
                            color: value == option.mode ? p.onAccent : p.textMuted,
                          ),
                          const SizedBox(width: 4),
                          Flexible(
                            child: Text(
                              option.label,
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: TextStyle(
                                fontSize: 12.5,
                                fontWeight: value == option.mode ? FontWeight.w700 : FontWeight.w500,
                                color: value == option.mode ? p.onAccent : p.textSecondary,
                              ),
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
                ),
              ),
            ),
        ],
      ),
    );
  }
}

class _StyleTile extends StatelessWidget {
  const _StyleTile({
    required this.label,
    required this.selected,
    required this.preview,
    required this.onTap,
  });

  final String label;
  final bool selected;
  final Widget preview;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    return Semantics(
      button: true,
      selected: selected,
      label: label,
      child: Material(
        color: Colors.transparent,
        child: InkWell(
          borderRadius: BorderRadius.circular(14),
          onTap: onTap,
          child: Column(
            children: [
              AnimatedContainer(
                duration: const Duration(milliseconds: 180),
                height: 62,
                decoration: BoxDecoration(
                  borderRadius: BorderRadius.circular(14),
                  border: Border.all(
                    color: selected ? p.accent : p.border,
                    width: selected ? 2.2 : 1,
                  ),
                ),
                child: ClipRRect(
                  borderRadius: BorderRadius.circular(12),
                  child: Stack(
                    fit: StackFit.expand,
                    children: [
                      preview,
                      if (selected)
                        Positioned(
                          right: 4,
                          top: 4,
                          child: Container(
                            width: 18,
                            height: 18,
                            decoration: BoxDecoration(
                              color: p.accent,
                              shape: BoxShape.circle,
                            ),
                            child: Icon(Icons.check_rounded, size: 13, color: p.onAccent),
                          ),
                        ),
                    ],
                  ),
                ),
              ),
              const SizedBox(height: 6),
              Text(
                label,
                style: TextStyle(
                  fontSize: 12,
                  fontWeight: selected ? FontWeight.w700 : FontWeight.w500,
                  color: selected ? p.accent : p.textSecondary,
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// 修改服务端地址的对话框：校验 http/https 与主机名，保存后由调用方持久化。
class _ServerAddressDialog extends StatefulWidget {
  const _ServerAddressDialog({required this.initial});

  final String initial;

  @override
  State<_ServerAddressDialog> createState() => _ServerAddressDialogState();
}

class _ServerAddressDialogState extends State<_ServerAddressDialog> {
  late final TextEditingController _controller = TextEditingController(text: widget.initial);
  String? _error;

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  void _submit() {
    final raw = _controller.text.trim();
    final uri = Uri.tryParse(raw);
    if (uri == null ||
        (uri.scheme != 'http' && uri.scheme != 'https') ||
        uri.host.isEmpty) {
      setState(() => _error = '请输入 http:// 或 https:// 开头的完整地址');
      return;
    }
    Navigator.of(context).pop(AppSettings.normalizeApiBaseUrl(raw));
  }

  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    return AlertDialog(
      title: const Text('服务端地址'),
      content: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          TextField(
            controller: _controller,
            autofocus: true,
            keyboardType: TextInputType.url,
            textInputAction: TextInputAction.done,
            onSubmitted: (_) => _submit(),
            decoration: InputDecoration(
              hintText: 'http://192.168.0.100/wallora',
              errorText: _error,
              prefixIcon: const Icon(Icons.link_rounded),
            ),
          ),
          const SizedBox(height: 10),
          Text(
            '局域网（推荐）：http://电脑IP/wallora；USB 调试：http://127.0.0.1:17080（需 adb reverse）。保存后立即生效，无需重启。',
            style: TextStyle(fontSize: 12, color: p.textMuted, height: 1.5),
          ),
        ],
      ),
      actions: [
        TextButton(onPressed: () => Navigator.of(context).pop(), child: const Text('取消')),
        FilledButton(onPressed: _submit, child: const Text('保存')),
      ],
    );
  }
}
