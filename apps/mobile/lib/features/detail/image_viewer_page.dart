import 'package:material_ui/material_ui.dart';
import 'package:flutter/services.dart';

import '../../core/models/models.dart';
import '../../shared/widgets.dart';

/// 详情页 → 全屏查看模式使用的 Hero 标签。
String detailImageHeroTag(int imageId) => 'wallora-detail-image-$imageId';

/// 全屏图片查看器：沉浸式黑底、Hero 转场、双指缩放、点按显隐顶栏。
class ImageViewerPage extends StatefulWidget {
  const ImageViewerPage({super.key, required this.detail});

  final ImageDetail detail;

  @override
  State<ImageViewerPage> createState() => _ImageViewerPageState();
}

class _ImageViewerPageState extends State<ImageViewerPage> {
  bool _showChrome = true;

  @override
  void initState() {
    super.initState();
    SystemChrome.setEnabledSystemUIMode(SystemUiMode.immersiveSticky);
  }

  @override
  void dispose() {
    SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
    super.dispose();
  }

  void _toggleChrome() {
    setState(() => _showChrome = !_showChrome);
  }

  @override
  Widget build(BuildContext context) {
    final detail = widget.detail;
    final colorValue = parseHexColor(detail.dominantColor);
    final aspect = detail.aspectRatio.clamp(0.35, 2.2).toDouble();
    return Scaffold(
      backgroundColor: Colors.black,
      body: Stack(
        fit: StackFit.expand,
        children: [
          GestureDetector(
            behavior: HitTestBehavior.opaque,
            onTap: _toggleChrome,
            child: InteractiveViewer(
              minScale: 1,
              maxScale: 5,
              boundaryMargin: const EdgeInsets.all(64),
              child: Center(
                child: AspectRatio(
                  aspectRatio: aspect,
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
            top: 0,
            left: 0,
            right: 0,
            child: IgnorePointer(
              ignoring: !_showChrome,
              child: AnimatedOpacity(
                opacity: _showChrome ? 1 : 0,
                duration: const Duration(milliseconds: 180),
                child: DecoratedBox(
                  decoration: const BoxDecoration(
                    gradient: LinearGradient(
                      begin: Alignment.topCenter,
                      end: Alignment.bottomCenter,
                      colors: [Color(0x99000000), Color(0x00000000)],
                    ),
                  ),
                  child: SafeArea(
                    bottom: false,
                    child: Padding(
                      padding: const EdgeInsets.fromLTRB(8, 6, 12, 10),
                      child: Row(
                        children: [
                          IconButton(
                            tooltip: '退出全屏',
                            onPressed: () => Navigator.of(context).maybePop(),
                            icon: const Icon(Icons.close_rounded, color: Colors.white, size: 26),
                          ),
                          Expanded(
                            child: Text(
                              detail.title.isEmpty ? '查看图片' : detail.title,
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: const TextStyle(
                                color: Colors.white,
                                fontSize: 15,
                                fontWeight: FontWeight.w600,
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
          ),
          Positioned(
            left: 0,
            right: 0,
            bottom: 0,
            child: IgnorePointer(
              child: AnimatedOpacity(
                opacity: _showChrome ? 1 : 0,
                duration: const Duration(milliseconds: 180),
                child: DecoratedBox(
                  decoration: const BoxDecoration(
                    gradient: LinearGradient(
                      begin: Alignment.bottomCenter,
                      end: Alignment.topCenter,
                      colors: [Color(0x99000000), Color(0x00000000)],
                    ),
                  ),
                  child: SafeArea(
                    top: false,
                    child: Padding(
                      padding: const EdgeInsets.fromLTRB(16, 10, 16, 12),
                      child: Row(
                        mainAxisAlignment: MainAxisAlignment.center,
                        children: [
                          const Icon(Icons.pinch_rounded, color: Colors.white70, size: 17),
                          const SizedBox(width: 6),
                          Text(
                            '${detail.width} × ${detail.height} · 双指缩放 · 点按隐藏操作栏',
                            style: const TextStyle(color: Colors.white70, fontSize: 12),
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
    );
  }
}
