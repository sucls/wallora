import 'package:material_ui/material_ui.dart';

import '../../app/theme.dart';
import '../../core/models/models.dart';
import '../../core/network/api_exception.dart';
import '../../core/session.dart';
import '../../core/settings/app_settings.dart';
import '../../shared/widgets.dart';
import '../account/login_page.dart';
import '../detail/detail_page.dart';

/// 收藏页：游客引导登录；登录后展示收藏的图片，收藏变化时自动刷新。
class FavoritesPage extends StatefulWidget {
  const FavoritesPage({super.key, required this.session});

  final Session session;

  @override
  State<FavoritesPage> createState() => _FavoritesPageState();
}

class _FavoritesPageState extends State<FavoritesPage> {
  final ScrollController _scrollController = ScrollController();
  final List<ImageCard> _items = [];

  String? _cursor;
  bool _hasMore = true;
  bool _loading = false;
  bool _loadingMore = false;
  String? _error;
  late String _lastSignature;

  @override
  void initState() {
    super.initState();
    _lastSignature = _signature(widget.session);
    widget.session.addListener(_onSessionChanged);
    _scrollController.addListener(_onScroll);
    if (widget.session.isLoggedIn) {
      _reload();
    }
  }

  @override
  void dispose() {
    widget.session.removeListener(_onSessionChanged);
    _scrollController.removeListener(_onScroll);
    _scrollController.dispose();
    super.dispose();
  }

  String _signature(Session session) {
    if (!session.isLoggedIn) return 'guest';
    final ids = session.favoriteIds.toList()..sort();
    return ids.join(',');
  }

  void _onSessionChanged() {
    final signature = _signature(widget.session);
    if (signature == _lastSignature) return;
    _lastSignature = signature;
    if (!mounted) return;
    if (!widget.session.isLoggedIn) {
      setState(() {
        _items.clear();
        _cursor = null;
        _hasMore = false;
        _loading = false;
        _error = null;
      });
      return;
    }
    _reload();
  }

  void _onScroll() {
    if (!_scrollController.hasClients) return;
    if (_scrollController.position.pixels >= _scrollController.position.maxScrollExtent - 500) {
      _loadMore();
    }
  }

  Future<void> _reload() async {
    if (!widget.session.isLoggedIn) return;
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final page = await widget.session.api.favorites();
      if (!mounted) return;
      setState(() {
        _items
          ..clear()
          ..addAll(page.items);
        _cursor = page.nextCursor;
        _hasMore = page.hasMore;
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
        _error = '收藏加载失败，请稍后重试';
      });
    }
  }

  Future<void> _loadMore() async {
    if (_loading || _loadingMore || !_hasMore || !widget.session.isLoggedIn) return;
    setState(() => _loadingMore = true);
    try {
      final page = await widget.session.api.favorites(cursor: _cursor);
      if (!mounted) return;
      final known = _items.map((e) => e.id).toSet();
      setState(() {
        _items.addAll(page.items.where((item) => !known.contains(item.id)));
        _cursor = page.nextCursor;
        _hasMore = page.hasMore;
        _loadingMore = false;
      });
    } catch (_) {
      if (!mounted) return;
      setState(() => _loadingMore = false);
    }
  }

  void _openLogin() {
    Navigator.of(context).push(
      MaterialPageRoute<bool>(builder: (_) => LoginPage(session: widget.session)),
    );
  }

  void _openDetail(ImageCard image) {
    Navigator.of(context).push(
      MaterialPageRoute<void>(
        builder: (_) => DetailPage(session: widget.session, imageId: image.id, initial: image),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('收藏')),
      body: _buildBody(),
    );
  }

  Widget _buildBody() {
    final p = context.palette;
    if (!widget.session.isLoggedIn) {
      return Center(
        child: Padding(
          padding: const EdgeInsets.all(28),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Icon(Icons.favorite_border_rounded, size: 52, color: p.faintIcon),
              const SizedBox(height: 16),
              Text(
                '登录后收藏喜欢的壁纸',
                style: TextStyle(fontSize: 16, fontWeight: FontWeight.w600, color: p.textPrimary),
              ),
              const SizedBox(height: 8),
              Text(
                '收藏会在手机与网页端同步',
                style: TextStyle(color: p.textMuted, fontSize: 13),
              ),
              const SizedBox(height: 20),
              FilledButton.icon(
                onPressed: _openLogin,
                icon: const Icon(Icons.login_rounded, size: 18),
                label: const Text('登录 / 注册'),
              ),
            ],
          ),
        ),
      );
    }
    if (_loading && _items.isEmpty) {
      return const Center(child: CircularProgressIndicator());
    }
    if (_error != null && _items.isEmpty) {
      return CenteredError(message: _error!, onRetry: _reload);
    }
    return RefreshIndicator(
      onRefresh: _reload,
      child: CustomScrollView(
        controller: _scrollController,
        physics: const AlwaysScrollableScrollPhysics(parent: BouncingScrollPhysics()),
        slivers: [
          if (_items.isEmpty)
            const SliverFillRemaining(
              hasScrollBody: false,
              child: CenteredEmpty(message: '还没有收藏，去图片详情点个心吧', icon: Icons.favorite_border_rounded),
            )
          else
            SliverPadding(
              padding: const EdgeInsets.fromLTRB(12, 8, 12, 8),
              sliver: SliverToBoxAdapter(
                child: WaterfallGrid(items: _items, onTap: _openDetail),
              ),
            ),
          SliverToBoxAdapter(
            child: Padding(
              padding: EdgeInsets.fromLTRB(16, 4, 16, 26 + bottomDockInset(context)),
              child: Center(
                child: _loadingMore
                    ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
                    : (!_hasMore && _items.isNotEmpty)
                        ? Text(
                            '共 ${_items.length} 张收藏',
                            style: TextStyle(color: p.textFaint, fontSize: 12),
                          )
                        : const SizedBox.shrink(),
              ),
            ),
          ),
        ],
      ),
    );
  }
}
