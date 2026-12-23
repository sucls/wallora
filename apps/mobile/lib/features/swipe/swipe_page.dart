import 'dart:async' show unawaited;
import 'dart:math' as math;
import 'dart:ui' show ImageFilter;

import 'package:material_ui/material_ui.dart';

import '../../app/theme.dart';
import '../../core/models/models.dart';
import '../../core/network/api_exception.dart';
import '../../core/session.dart';
import '../../shared/widgets.dart';
import '../detail/detail_page.dart';

/// 移动端多样化看图 · 探探式「翻看」：
/// 右滑喜欢（登录用户自动收藏）、左滑不喜欢、撤回最近一次反馈；偏好权重仅作用于翻看队列。
class SwipePage extends StatefulWidget {
  const SwipePage({super.key, required this.session});

  final Session session;

  @override
  State<SwipePage> createState() => _SwipePageState();
}

class _SwipePageState extends State<SwipePage> {
  final List<SwipeCard> _queue = [];
  final List<_SwipeHistory> _history = [];
  String? _cursor;
  bool _loading = true;
  bool _loadingMore = false;
  bool _busy = false;
  String? _error;
  Offset _offset = Offset.zero;
  bool _dragging = false;
  int _feedRequestSeq = 0;

  static const double _commitDistance = 100;

  /// 队列低于该阈值时提前续接，保证背后始终有 3 层卡片可露出。
  static const int _prefetchThreshold = 4;

  @override
  void initState() {
    super.initState();
    unawaited(_loadInitial());
  }

  Future<void> _loadInitial() async {
    setState(() {
      _loading = true;
      _loadingMore = false;
      _error = null;
      _cursor = null;
    });
    await _appendFeed(reset: true);
  }

  /// 续接队列：翻完游标后自动回卷第一页，循环浏览全部图片，不出现「这一批看完」。
  Future<void> _ensureQueue() async {
    if (_loadingMore || _busy || _loading || _queue.length > _prefetchThreshold) return;
    await _appendFeed(reset: false);
  }

  Future<void> _appendFeed({required bool reset}) async {
    if (_loadingMore && !reset) return;
    final seq = ++_feedRequestSeq;
    setState(() => _loadingMore = true);
    var needMore = false;
    try {
      final feed = _cursor == null
          ? await widget.session.api.swipeFeed()
          : await widget.session.api.swipeFeed(cursor: _cursor);
      if (!mounted || seq != _feedRequestSeq) return;
      final existing = _queue.map((card) => card.id).toSet();
      final fresh = feed.items.where((card) => !existing.contains(card.id)).toList();
      setState(() {
        if (reset) _queue.clear();
        _queue.addAll(fresh);
        _cursor = feed.nextCursor;
        _loading = false;
        _error = null;
      });
      needMore = _queue.length <= _prefetchThreshold && _cursor != null;
    } on ApiException catch (e) {
      if (!mounted || seq != _feedRequestSeq) return;
      if (reset) {
        setState(() {
          _error = e.message;
          _loading = false;
        });
      } else {
        showAppMessage(context, e.message);
      }
    } finally {
      if (mounted && seq == _feedRequestSeq) setState(() => _loadingMore = false);
    }
    if (needMore && mounted) unawaited(_ensureQueue());
  }

  SwipeCard? get _top => _queue.isEmpty ? null : _queue.last;

  void _onDragStart(DragStartDetails details) {
    if (_busy) return;
    setState(() {
      _dragging = true;
      _offset = Offset.zero;
    });
  }

  void _onDragUpdate(DragUpdateDetails details) {
    if (!_dragging) return;
    setState(() => _offset += details.delta);
  }

  Future<void> _onDragEnd(DragEndDetails details) async {
    if (!_dragging) return;
    final dx = _offset.dx;
    final velocity = details.velocity.pixelsPerSecond.dx;
    setState(() => _dragging = false);
    if (dx > _commitDistance || (dx > 40 && velocity > 600)) {
      await _commit('like');
    } else if (dx < -_commitDistance || (dx < -40 && velocity < -600)) {
      await _commit('dislike');
    } else {
      setState(() => _offset = Offset.zero);
    }
  }

  Future<void> _commit(String action) async {
    final card = _top;
    if (card == null || _busy) return;
    final wasFavorited = widget.session.favoriteIds.contains(card.id);
    setState(() {
      _busy = true;
      _offset = Offset(
        action == 'like' ? 420 : -420,
        _offset.dy,
      );
    });
    try {
      final favorited = await widget.session.api.swipeFeedback(card.id, action);
      if (!mounted) return;
      if (widget.session.isLoggedIn && favorited != wasFavorited) {
        widget.session.syncFavorite(card.id, favorited);
      }
      _history.add(_SwipeHistory(
        card: card,
        action: action,
        autoFavorite: widget.session.isLoggedIn && action == 'like' && !wasFavorited && favorited,
      ));
      setState(() {
        _queue.removeLast();
        _offset = Offset.zero;
      });
      if (_queue.length <= _prefetchThreshold) {
        unawaited(_ensureQueue());
      }
    } on ApiException catch (e) {
      if (!mounted) return;
      showAppMessage(context, e.message);
      setState(() => _offset = Offset.zero);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _undo() async {
    if (_history.isEmpty || _busy) return;
    final last = _history.removeLast();
    setState(() => _busy = true);
    try {
      await widget.session.api.swipeUndo(last.card.id);
      if (!mounted) return;
      if (last.autoFavorite) widget.session.syncFavorite(last.card.id, false);
      setState(() => _queue.add(last.card));
      unawaited(_ensureQueue());
      showAppMessage(context, '已撤回对「${last.card.title}」的反馈');
    } on ApiException catch (e) {
      if (!mounted) return;
      _history.add(last);
      showAppMessage(context, e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  void _openDetail(SwipeCard card) {
    final initial = ImageCard(
      id: card.id,
      title: card.title,
      author: card.author,
      width: card.width,
      height: card.height,
      ratio: card.ratio,
      dominantColor: card.dominantColor,
      categoryId: card.categoryId,
      imageUrl: card.imageUrl,
      thumbUrl: card.thumbUrl,
      blurDataUrl: card.blurDataUrl,
    );
    Navigator.of(context).push<void>(
      MaterialPageRoute<void>(
        builder: (_) => DetailPage(session: widget.session, imageId: card.id, initial: initial),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    final card = _top;
    final progress = _offset.dx.abs() / _commitDistance;
    return Scaffold(
      appBar: AppBar(
        title: const Text('翻看'),
        actions: [
          IconButton(
            tooltip: '重新加载',
            onPressed: () => unawaited(_loadInitial()),
            icon: const Icon(Icons.refresh_rounded),
          ),
        ],
      ),
      body: SafeArea(
        child: Padding(
          padding: const EdgeInsets.fromLTRB(16, 8, 16, 116),
          child: _loading || (card == null && _loadingMore)
              ? const Center(child: CircularProgressIndicator())
              : _error != null
                  ? Center(
                      child: Column(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Icon(Icons.wifi_off_rounded, size: 44, color: p.textMuted),
                          const SizedBox(height: 12),
                          Text(_error!, style: TextStyle(color: p.textSecondary)),
                          const SizedBox(height: 16),
                          FilledButton(onPressed: () => unawaited(_loadInitial()), child: const Text('重试')),
                        ],
                      ),
                    )
                  : card == null
                      ? Center(
                          child: Column(
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              Icon(Icons.photo_library_outlined, size: 48, color: p.textMuted),
                              const SizedBox(height: 12),
                              Text('暂无可翻看的图片', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w600, color: p.textPrimary)),
                              const SizedBox(height: 6),
                              Text('图片库上架后会自动出现在这里', style: TextStyle(fontSize: 13, color: p.textMuted)),
                              const SizedBox(height: 18),
                              FilledButton(
                                onPressed: () => unawaited(_loadInitial()),
                                child: const Text('刷新'),
                              ),
                            ],
                          ),
                        )
                      : Column(
                          children: [
                            Expanded(
                              child: Padding(
                                padding: const EdgeInsets.only(top: 22),
                                child: Stack(
                                  alignment: Alignment.center,
                                  children: [
                                    for (var i = math.min(3, _queue.length - 1); i >= 1; i--)
                                      _buildBackCard(_queue[_queue.length - 1 - i], i, p),
                                    _buildFrontCard(card, progress, p),
                                  ],
                                ),
                              ),
                            ),
                            const SizedBox(height: 18),
                            Row(
                              mainAxisAlignment: MainAxisAlignment.center,
                              children: [
                                _ActionButton(
                                  icon: Icons.undo_rounded,
                                  label: '撤回',
                                  color: p.textMuted,
                                  enabled: _history.isNotEmpty && !_busy,
                                  small: true,
                                  onTap: () => unawaited(_undo()),
                                ),
                                const SizedBox(width: 20),
                                _ActionButton(
                                  icon: Icons.close_rounded,
                                  label: '不喜欢',
                                  color: p.danger,
                                  enabled: !_busy,
                                  onTap: () => unawaited(_commit('dislike')),
                                ),
                                const SizedBox(width: 20),
                                _ActionButton(
                                  icon: Icons.favorite_rounded,
                                  label: widget.session.isLoggedIn ? '喜欢 · 收藏' : '喜欢',
                                  color: p.accent,
                                  enabled: !_busy,
                                  onTap: () => unawaited(_commit('like')),
                                ),
                              ],
                            ),
                            const SizedBox(height: 10),
                            Text(
                              widget.session.isLoggedIn
                                  ? '右滑喜欢会自动加入收藏 · 可随时撤回'
                                  : '游客偏好按本机设备记录，登录后可同步收藏',
                              textAlign: TextAlign.center,
                              style: TextStyle(fontSize: 11, color: p.textMuted),
                            ),
                          ],
                        ),
        ),
      ),
    );
  }

  /// 每张卡片按 ID 生成稳定的基础倾角（约 ±2.2°～4°），让照片像叠放的卡片自然倾斜。
  static double _baseTilt(int cardId) {
    final seed = ((cardId * 37) % 100) / 100.0;
    return (cardId.isOdd ? -1.0 : 1.0) * (0.038 + seed * 0.032);
  }

  /// 后排卡片：向上错落露出顶部边缘，缩放 + 倾斜 + 逐层压暗，形成探探式纵深。
  Widget _buildBackCard(SwipeCard card, int depth, WalloraPalette p) {
    final scale = 1 - depth * 0.055;
    final shiftY = -depth * 20.0;
    final tilt = _baseTilt(card.id) + (depth.isOdd ? -1.0 : 1.0) * depth * 0.022;
    return Transform(
      transform: Matrix4.identity()
        ..translateByDouble(0.0, shiftY, 0.0, 1.0)
        ..rotateZ(tilt)
        ..scaleByDouble(scale, scale, 1.0, 1.0),
      alignment: Alignment.center,
      child: Container(
        decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(26),
          color: p.surface,
          border: Border.all(color: p.border),
          boxShadow: [
            BoxShadow(
              color: Colors.black.withValues(alpha: 0.12 + depth * 0.025),
              blurRadius: 14 + depth * 4,
              offset: const Offset(0, -2),
            ),
          ],
        ),
        clipBehavior: Clip.antiAlias,
        child: Stack(
          fit: StackFit.expand,
          children: [
            RemoteImage(
              url: card.listImageUrl,
              fallbackUrl: card.imageUrl,
              fit: BoxFit.cover,
              blurDataUrl: card.blurDataUrl,
              placeholderColor: _placeholderColor(card, p),
            ),
            ColoredBox(color: Colors.black.withValues(alpha: math.min(depth * 0.08, 0.28))),
          ],
        ),
      ),
    );
  }

  Widget _buildFrontCard(SwipeCard card, double progress, WalloraPalette p) {
    // 静止时保留自然倾角，拖拽时在该基础上顺/逆时针继续偏转
    final rotation = _baseTilt(card.id) + _offset.dx / 950;
    return GestureDetector(
      onHorizontalDragStart: _onDragStart,
      onHorizontalDragUpdate: _onDragUpdate,
      onHorizontalDragEnd: (details) => unawaited(_onDragEnd(details)),
      onTap: () => _openDetail(card),
      child: AnimatedContainer(
        duration: _dragging ? Duration.zero : const Duration(milliseconds: 220),
        curve: Curves.easeOutCubic,
        transform: Matrix4.identity()
          ..translateByDouble(_offset.dx, _offset.dy * 0.25, 0.0, 1.0)
          ..rotateZ(rotation),
        decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(26),
          color: p.surface,
          border: Border.all(color: p.border),
          boxShadow: [
            BoxShadow(color: Colors.black.withValues(alpha: 0.30), blurRadius: 28, offset: const Offset(0, 12)),
          ],
        ),
        clipBehavior: Clip.antiAlias,
        child: Stack(
          fit: StackFit.expand,
          children: [
            // 模糊放大衬底铺满整张卡，主图完整 contain 不裁切，画面更有层次
            ImageFiltered(
              imageFilter: ImageFilter.blur(sigmaX: 24, sigmaY: 24),
              child: Transform.scale(
                scale: 1.18,
                child: RemoteImage(
                  url: card.listImageUrl,
                  fallbackUrl: card.imageUrl,
                  fit: BoxFit.cover,
                  blurDataUrl: card.blurDataUrl,
                  placeholderColor: _placeholderColor(card, p),
                ),
              ),
            ),
            ColoredBox(color: Colors.black.withValues(alpha: 0.16)),
            RemoteImage(
              url: card.listImageUrl,
              fallbackUrl: card.imageUrl,
              fit: BoxFit.contain,
              blurDataUrl: card.blurDataUrl,
              placeholderColor: _placeholderColor(card, p),
            ),
            if (progress > 0.05)
              _StampOverlay(
                label: '喜欢',
                icon: Icons.favorite_rounded,
                color: p.accent,
                opacity: progress.clamp(0, 1).toDouble(),
                alignment: Alignment.topLeft,
                angle: -0.18,
              ),
            if (progress > 0.05 && _offset.dx < 0)
              _StampOverlay(
                label: '不喜欢',
                icon: Icons.close_rounded,
                color: p.danger,
                opacity: progress.clamp(0, 1).toDouble(),
                alignment: Alignment.topRight,
                angle: 0.18,
              ),
            // 独立信息栏：与图片分层，避免黑渐变压住画面
            Positioned(
              left: 10,
              right: 10,
              bottom: 10,
              child: Container(
                padding: const EdgeInsets.fromLTRB(14, 10, 12, 10),
                decoration: BoxDecoration(
                  color: p.surface.withValues(alpha: 0.96),
                  borderRadius: BorderRadius.circular(18),
                  border: Border.all(color: p.border),
                  boxShadow: [
                    BoxShadow(color: Colors.black.withValues(alpha: 0.10), blurRadius: 10, offset: const Offset(0, 3)),
                  ],
                ),
                child: Row(
                  children: [
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Text(
                            card.title.isEmpty ? '未命名' : card.title,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: TextStyle(fontSize: 15.5, fontWeight: FontWeight.w700, color: p.textPrimary),
                          ),
                          const SizedBox(height: 3),
                          Text(
                            '${card.width}×${card.height}${card.author == null ? '' : ' · ${card.author}'}',
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: TextStyle(fontSize: 11.5, color: p.textMuted),
                          ),
                        ],
                      ),
                    ),
                    const SizedBox(width: 8),
                    Icon(Icons.touch_app_rounded, size: 17, color: p.textFaint),
                  ],
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

Color _placeholderColor(SwipeCard card, WalloraPalette p) {
  final value = parseHexColor(card.dominantColor);
  return value == null ? p.placeholder : Color(value);
}

class _SwipeHistory {
  const _SwipeHistory({required this.card, required this.action, required this.autoFavorite});

  final SwipeCard card;
  final String action;
  final bool autoFavorite;
}

class _StampOverlay extends StatelessWidget {
  const _StampOverlay({
    required this.label,
    required this.icon,
    required this.color,
    required this.opacity,
    required this.alignment,
    required this.angle,
  });

  final String label;
  final IconData icon;
  final Color color;
  final double opacity;
  final Alignment alignment;
  final double angle;

  @override
  Widget build(BuildContext context) {
    return Align(
      alignment: alignment,
      child: Padding(
        padding: const EdgeInsets.all(18),
        child: Transform.rotate(
          angle: angle,
          child: Opacity(
            opacity: opacity,
            child: Container(
              padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
              decoration: BoxDecoration(
                borderRadius: BorderRadius.circular(12),
                border: Border.all(color: color, width: 3),
              ),
              child: Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  Icon(icon, color: color, size: 24),
                  const SizedBox(width: 6),
                  Text(label, style: TextStyle(color: color, fontSize: 20, fontWeight: FontWeight.w800)),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class _ActionButton extends StatelessWidget {
  const _ActionButton({
    required this.icon,
    required this.label,
    required this.color,
    required this.enabled,
    required this.onTap,
    this.small = false,
  });

  final IconData icon;
  final String label;
  final Color color;
  final bool enabled;
  final VoidCallback onTap;
  final bool small;

  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    final size = small ? 46.0 : 62.0;
    return Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        Material(
          color: Colors.transparent,
          child: InkWell(
            borderRadius: BorderRadius.circular(size / 2),
            onTap: enabled ? onTap : null,
            child: Container(
              width: size,
              height: size,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                color: p.surfaceHigh,
                border: Border.all(color: enabled ? color.withValues(alpha: 0.55) : p.border, width: 2),
                boxShadow: [
                  BoxShadow(color: Colors.black.withValues(alpha: 0.18), blurRadius: 12, offset: const Offset(0, 4)),
                ],
              ),
              child: Icon(icon, color: enabled ? color : p.faintIcon, size: small ? 22 : 28),
            ),
          ),
        ),
        const SizedBox(height: 6),
        Text(label, style: TextStyle(fontSize: 11, color: enabled ? p.textSecondary : p.textFaint)),
      ],
    );
  }
}
