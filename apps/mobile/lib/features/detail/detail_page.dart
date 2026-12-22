import 'dart:async';
import 'dart:ui' show ImageFilter;
import 'package:material_ui/material_ui.dart';
import 'package:flutter/services.dart';
import 'package:http/http.dart' as http;

import '../../app/theme.dart';
import '../../core/config/app_config.dart';
import '../../core/models/models.dart';
import '../../core/network/api_exception.dart';
import '../../core/platform/native_bridge.dart';
import '../../core/settings/app_settings.dart';
import '../../core/session.dart';
import '../../shared/widgets.dart';
import '../account/login_page.dart';
import '../browse/image_list_page.dart';
import 'image_viewer_page.dart';

/// 图片详情：大图预览、元信息、收藏、保存到相册、设为壁纸。
class DetailPage extends StatefulWidget {
  const DetailPage({super.key, required this.session, required this.imageId, this.initial});

  final Session session;
  final int imageId;
  final ImageCard? initial;

  @override
  State<DetailPage> createState() => _DetailPageState();
}

class _DetailPageState extends State<DetailPage> {
  ImageDetail? _detail;
  bool _loading = true;
  String? _error;
  bool _busy = false;
  String? _busyLabel;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final detail = await widget.session.api.imageDetail(widget.imageId);
      if (!mounted) return;
      setState(() {
        _detail = detail;
        _loading = false;
      });
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() {
        _loading = false;
        _error = e.message;
      });
    } catch (_) {
      if (!mounted) return;
      setState(() {
        _loading = false;
        _error = '加载失败，请稍后重试';
      });
    }
  }

  Future<void> _onFavoriteTap() async {
    final session = widget.session;
    if (!session.isLoggedIn) {
      final loggedIn = await Navigator.of(context).push<bool>(
        MaterialPageRoute(builder: (_) => LoginPage(session: session)),
      );
      if (loggedIn != true || !mounted) return;
    }
    try {
      final favorited = await session.toggleFavorite(widget.imageId);
      if (!mounted) return;
      showAppMessage(context, favorited ? '已加入收藏' : '已取消收藏');
    } on AuthRequiredException {
      if (!mounted) return;
      showAppMessage(context, '请先登录后再收藏');
    } catch (e) {
      if (!mounted) return;
      showAppMessage(context, friendlyErrorMessage(e));
    }
  }

  Future<Uint8List> _fetchBytes(String rawUrl) async {
    final base = SettingsScope.maybeOf(context)?.apiBaseUrl ?? AppConfig.apiBaseUrl;
    final uri = Uri.parse(resolveApiUrl(base, rawUrl));
    try {
      final response = await http.get(uri).timeout(const Duration(seconds: 40));
      if (response.statusCode != 200) {
        throw ApiException('下载失败（HTTP ${response.statusCode}）');
      }
      if (response.bodyBytes.isEmpty) {
        throw const ApiException('下载内容为空');
      }
      return response.bodyBytes;
    } on ApiException {
      rethrow;
    } on TimeoutException {
      throw const ApiException('下载超时，请检查网络后重试');
    } catch (_) {
      throw const ApiException('图片下载失败，请检查网络');
    }
  }

  String _extensionOf(ImageDetail detail) {
    final path = Uri.tryParse(detail.downloadUrl)?.path ?? '';
    final dot = path.lastIndexOf('.');
    if (dot >= 0 && dot < path.length - 1) {
      final ext = path.substring(dot + 1).toLowerCase();
      if (ext == 'png' || ext == 'jpg' || ext == 'jpeg' || ext == 'webp') return ext;
    }
    return 'jpg';
  }

  String _mimeOf(String ext) {
    switch (ext) {
      case 'png':
        return 'image/png';
      case 'webp':
        return 'image/webp';
      case 'jpeg':
      case 'jpg':
      default:
        return 'image/jpeg';
    }
  }

  Future<void> _saveToGallery() async {
    final detail = _detail;
    if (detail == null || _busy) return;
    setState(() {
      _busy = true;
      _busyLabel = '正在下载…';
    });
    try {
      final bytes = await _fetchBytes(detail.downloadUrl);
      if (!mounted) return;
      setState(() => _busyLabel = '正在保存…');
      final ext = _extensionOf(detail);
      await NativeBridge.saveImageToGallery(
        bytes,
        fileName: 'wallora_${detail.id}.$ext',
        mimeType: _mimeOf(ext),
      );
      if (!mounted) return;
      showAppMessage(context, '已保存到相册（Pictures/Wallora）');
    } on PlatformException catch (e) {
      if (!mounted) return;
      showAppMessage(context, e.message ?? '保存失败，请检查存储权限');
    } catch (e) {
      if (!mounted) return;
      showAppMessage(context, friendlyErrorMessage(e));
    } finally {
      if (mounted) {
        setState(() {
          _busy = false;
          _busyLabel = null;
        });
      }
    }
  }

  Future<void> _chooseWallpaperTarget() async {
    if (_busy) return;
    final sheetColor = Theme.of(context).colorScheme.surface;
    final target = await showModalBottomSheet<String>(
      context: context,
      backgroundColor: sheetColor,
      shape: const RoundedRectangleBorder(
        borderRadius: BorderRadius.vertical(top: Radius.circular(20)),
      ),
      builder: (sheetContext) => SafeArea(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            const Padding(
              padding: EdgeInsets.fromLTRB(20, 18, 20, 6),
              child: Align(
                alignment: Alignment.centerLeft,
                child: Text('设为壁纸', style: TextStyle(fontSize: 16, fontWeight: FontWeight.w600)),
              ),
            ),
            ListTile(
              leading: const Icon(Icons.home_outlined),
              title: const Text('仅设为桌面'),
              onTap: () => Navigator.of(sheetContext).pop('home'),
            ),
            ListTile(
              leading: const Icon(Icons.lock_outline),
              title: const Text('仅设为锁屏'),
              subtitle: const Text('部分机型不支持单独设置锁屏'),
              onTap: () => Navigator.of(sheetContext).pop('lock'),
            ),
            ListTile(
              leading: const Icon(Icons.wallpaper_rounded),
              title: const Text('桌面和锁屏'),
              onTap: () => Navigator.of(sheetContext).pop('both'),
            ),
            const SizedBox(height: 6),
          ],
        ),
      ),
    );
    if (target == null || !mounted) return;
    await _applyWallpaper(target);
  }

  Future<void> _applyWallpaper(String target) async {
    final detail = _detail;
    if (detail == null || _busy) return;
    setState(() {
      _busy = true;
      _busyLabel = '正在下载…';
    });
    try {
      final bytes = await _fetchBytes(detail.downloadUrl);
      if (!mounted) return;
      setState(() => _busyLabel = '正在设置壁纸…');
      await NativeBridge.setWallpaper(bytes, target: target);
      if (!mounted) return;
      showAppMessage(context, '壁纸设置成功');
    } on PlatformException catch (e) {
      if (!mounted) return;
      showAppMessage(context, e.message ?? '设置壁纸失败，可能是系统限制或权限被拒绝');
    } catch (e) {
      if (!mounted) return;
      showAppMessage(context, friendlyErrorMessage(e));
    } finally {
      if (mounted) {
        setState(() {
          _busy = false;
          _busyLabel = null;
        });
      }
    }
  }

  void _openTag(ImageTagRef tag) {
    Navigator.of(context).push(
      MaterialPageRoute<void>(
        builder: (_) => ImageListPage(
          session: widget.session,
          title: '标签 · ${tag.name}',
          tag: tag.name,
        ),
      ),
    );
  }

  void _openCategory(ImageDetail detail) {
    final slug = detail.categorySlug;
    if (slug == null || slug.isEmpty) return;
    Navigator.of(context).push(
      MaterialPageRoute<void>(
        builder: (_) => ImageListPage(
          session: widget.session,
          title: detail.categoryName ?? '分类',
          categorySlug: slug,
        ),
      ),
    );
  }

  void _openViewer(ImageDetail detail) {
    Navigator.of(context).push(
      MaterialPageRoute<void>(
        builder: (_) => ImageViewerPage(detail: detail),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    final detail = _detail;
    final initial = widget.initial;
    return Scaffold(
      backgroundColor: p.background,
      extendBodyBehindAppBar: true,
      appBar: AppBar(
        backgroundColor: Colors.transparent,
        foregroundColor: Colors.white,
        systemOverlayStyle: SystemUiOverlayStyle.light,
        title: Text(
          detail?.title ?? initial?.title ?? '',
          maxLines: 1,
          overflow: TextOverflow.ellipsis,
          style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600, color: Colors.white),
        ),
        actions: [
          ListenableBuilder(
            listenable: widget.session,
            builder: (context, _) {
              final favorited = widget.session.favoriteIds.contains(widget.imageId);
              return IconButton(
                tooltip: favorited ? '取消收藏' : '收藏',
                onPressed: _onFavoriteTap,
                icon: Icon(
                  favorited ? Icons.favorite : Icons.favorite_border,
                  color: favorited ? const Color(0xFFFF5C8A) : Colors.white,
                ),
              );
            },
          ),
        ],
      ),
      body: _buildBody(),
      bottomNavigationBar: detail == null ? null : _buildActionBar(),
    );
  }

  Widget _buildBody() {
    final p = context.palette;
    if (_loading) {
      return const Center(child: CircularProgressIndicator());
    }
    final detail = _detail;
    if (detail == null) {
      return CenteredError(message: _error ?? '图片加载失败', onRetry: _load);
    }
    final colorValue = parseHexColor(detail.dominantColor);
    final maxHeight = MediaQuery.sizeOf(context).height * 0.6;
    return ListView(
      padding: EdgeInsets.zero,
      children: [
        Container(
          width: double.infinity,
          constraints: BoxConstraints(minHeight: maxHeight * 0.6, maxHeight: maxHeight),
          color: Colors.black,
          child: Stack(
            fit: StackFit.expand,
            children: [
              GestureDetector(
                behavior: HitTestBehavior.opaque,
                onTap: () => _openViewer(detail),
                child: InteractiveViewer(
                  minScale: 1,
                  maxScale: 4,
                  child: Center(
                    child: AspectRatio(
                      aspectRatio: detail.aspectRatio.clamp(0.4, 1.8).toDouble(),
                      child: Hero(
                        tag: detailImageHeroTag(detail.id),
                        child: RemoteImage(
                          url: detail.imageUrl,
                          fallbackUrl: detail.thumbUrl,
                          placeholderUrl: detail.thumbUrl,
                          fit: BoxFit.contain,
                          placeholderColor: colorValue == null ? null : Color(colorValue),
                          blurDataUrl: detail.blurDataUrl,
                        ),
                      ),
                    ),
                  ),
                ),
              ),
              Positioned(
                right: 12,
                bottom: 12,
                child: ClipRRect(
                  borderRadius: BorderRadius.circular(22),
                  child: BackdropFilter(
                    filter: ImageFilter.blur(sigmaX: 14, sigmaY: 14),
                    child: Material(
                      color: Colors.black.withValues(alpha: 0.30),
                      shape: const StadiumBorder(
                        side: BorderSide(color: Color(0x33FFFFFF)),
                      ),
                      child: InkWell(
                        customBorder: const StadiumBorder(),
                        onTap: () => _openViewer(detail),
                        child: const Padding(
                          padding: EdgeInsets.symmetric(horizontal: 11, vertical: 7),
                          child: Row(
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              Icon(Icons.fullscreen_rounded, size: 17, color: Colors.white),
                              SizedBox(width: 4),
                              Text(
                                '全屏',
                                style: TextStyle(color: Colors.white, fontSize: 12, fontWeight: FontWeight.w600),
                              ),
                            ],
                          ),
                        ),
                      ),
                    ),
                  ),
                ),
              ),
            ],
          ),
        ),
        Padding(
          padding: const EdgeInsets.fromLTRB(18, 18, 18, 28),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                detail.title.isEmpty ? '未命名' : detail.title,
                style: TextStyle(fontSize: 20, fontWeight: FontWeight.w700, color: p.textPrimary),
              ),
              const SizedBox(height: 8),
              Row(
                children: [
                  Icon(Icons.brush_outlined, size: 15, color: p.textMuted),
                  const SizedBox(width: 6),
                  Expanded(
                    child: Text(
                      detail.author?.trim().isNotEmpty == true ? detail.author!.trim() : 'Wallora 编辑',
                      style: TextStyle(color: p.textSecondary, fontSize: 13.5),
                    ),
                  ),
                  Text(
                    '${detail.width} × ${detail.height}',
                    style: TextStyle(color: p.textMuted, fontSize: 12.5),
                  ),
                ],
              ),
              const SizedBox(height: 14),
              Wrap(
                spacing: 8,
                runSpacing: 8,
                children: [
                  if (detail.categoryName != null && detail.categoryName!.isNotEmpty)
                    ActionChip(
                      avatar: const Icon(Icons.folder_outlined, size: 16),
                      label: Text(detail.categoryName!),
                      onPressed: () => _openCategory(detail),
                    ),
                  if (detail.license != null && detail.license!.isNotEmpty)
                    Chip(
                      avatar: const Icon(Icons.verified_outlined, size: 16),
                      label: Text(detail.license!),
                    ),
                ],
              ),
              if (detail.tags.isNotEmpty) ...[
                const SizedBox(height: 18),
                Text('标签', style: TextStyle(fontSize: 13, color: p.textMuted)),
                const SizedBox(height: 8),
                Wrap(
                  spacing: 8,
                  runSpacing: 8,
                  children: [
                    for (final tag in detail.tags)
                      ActionChip(
                        label: Text(tag.name),
                        onPressed: () => _openTag(tag),
                      ),
                  ],
                ),
              ],
              const SizedBox(height: 18),
              Container(
                padding: const EdgeInsets.all(14),
                decoration: BoxDecoration(
                  color: p.surface,
                  borderRadius: BorderRadius.circular(14),
                  border: Border.all(color: p.border),
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    if (detail.attributionRequired)
                      Padding(
                        padding: const EdgeInsets.only(bottom: 8),
                        child: Row(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Icon(Icons.info_outline, size: 15, color: p.accent),
                            const SizedBox(width: 6),
                            Expanded(
                              child: Text(
                                '该图片要求署名，转发或使用时请保留作者与来源信息。',
                                style: TextStyle(color: p.textSecondary, fontSize: 12.5, height: 1.5),
                              ),
                            ),
                          ],
                        ),
                      ),
                    Text(
                      '来源：${detail.source?.isNotEmpty == true ? detail.source : '未标注'}'
                      '${detail.license != null && detail.license!.isNotEmpty ? ' · 许可：${detail.license}' : ''}',
                      style: TextStyle(color: p.textSecondary, fontSize: 12.5, height: 1.5),
                    ),
                    const SizedBox(height: 6),
                    Text(
                      '首版仅开放 1080p 规格下载；保存到相册会保留图片原始清晰度。',
                      style: TextStyle(color: p.textMuted, fontSize: 12, height: 1.5),
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }

  Widget _buildActionBar() {
    final p = context.palette;
    return SafeArea(
      top: false,
      child: Container(
        padding: const EdgeInsets.fromLTRB(16, 10, 16, 10),
        decoration: BoxDecoration(
          color: p.surface,
          border: Border(top: BorderSide(color: p.border)),
        ),
        child: Row(
          children: [
            Expanded(
              child: OutlinedButton.icon(
                onPressed: _busy ? null : _saveToGallery,
                icon: const Icon(Icons.download_rounded, size: 19),
                label: Text(_busy && _busyLabel != null ? _busyLabel! : '保存到相册'),
              ),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: FilledButton.icon(
                onPressed: _busy ? null : _chooseWallpaperTarget,
                icon: const Icon(Icons.wallpaper_rounded, size: 19),
                label: const Text('设为壁纸'),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
