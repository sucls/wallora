import 'package:material_ui/material_ui.dart';

import '../../app/theme.dart';
import '../../core/models/models.dart';
import '../../core/network/api_exception.dart';
import '../../core/session.dart';
import '../../shared/widgets.dart';
import '../detail/detail_page.dart';

/// 按条件（分类 / 标签 / 关键词）浏览图片的分页列表页。
/// 传入 [subCategories] 时（如浏览一级大类），顶部展示小类筛选条，可在大类内进一步过滤。
class ImageListPage extends StatefulWidget {
  const ImageListPage({
    super.key,
    required this.session,
    required this.title,
    this.categorySlug,
    this.subCategories = const [],
    this.tag,
    this.query,
  });

  final Session session;
  final String title;
  final String? categorySlug;

  /// 当前大类下的小类（二级分类）；为空时不显示筛选条。
  final List<CategoryNode> subCategories;
  final String? tag;
  final String? query;

  @override
  State<ImageListPage> createState() => _ImageListPageState();
}

class _ImageListPageState extends State<ImageListPage> {
  final ScrollController _scrollController = ScrollController();
  final List<ImageCard> _items = [];

  String? _selectedSubSlug;
  String? _activeCategorySlug;
  String? _cursor;
  bool _hasMore = true;
  bool _loading = true;
  bool _loadingMore = false;
  String? _error;

  /// 请求序号：切换小类 / 下拉刷新后丢弃过期响应，避免旧数据覆盖新筛选结果。
  int _seq = 0;

  @override
  void initState() {
    super.initState();
    _activeCategorySlug = widget.categorySlug;
    _scrollController.addListener(_onScroll);
    _reload();
  }

  @override
  void dispose() {
    _scrollController.removeListener(_onScroll);
    _scrollController.dispose();
    super.dispose();
  }

  void _onScroll() {
    if (!_scrollController.hasClients) return;
    if (_scrollController.position.pixels >= _scrollController.position.maxScrollExtent - 500) {
      _loadMore();
    }
  }

  void _selectSub(String? slug) {
    if (_selectedSubSlug == slug) return;
    setState(() {
      _selectedSubSlug = slug;
      _activeCategorySlug = slug ?? widget.categorySlug;
      _items.clear();
      _cursor = null;
      _hasMore = true;
      _loadingMore = false;
      _error = null;
    });
    if (_scrollController.hasClients) {
      _scrollController.jumpTo(0);
    }
    _reload();
  }

  Future<void> _reload() async {
    final seq = ++_seq;
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final page = await widget.session.api.images(
        category: _activeCategorySlug,
        tag: widget.tag,
        query: widget.query,
      );
      if (!mounted || seq != _seq) return;
      setState(() {
        _items
          ..clear()
          ..addAll(page.items);
        _cursor = page.nextCursor;
        _hasMore = page.hasMore;
        _loading = false;
      });
    } on ApiException catch (e) {
      if (!mounted || seq != _seq) return;
      setState(() {
        _loading = false;
        _error = e.message;
      });
    } catch (_) {
      if (!mounted || seq != _seq) return;
      setState(() {
        _loading = false;
        _error = '加载失败，请稍后重试';
      });
    }
  }

  Future<void> _loadMore() async {
    if (_loading || _loadingMore || !_hasMore) return;
    final seq = _seq;
    setState(() => _loadingMore = true);
    try {
      final page = await widget.session.api.images(
        category: _activeCategorySlug,
        tag: widget.tag,
        query: widget.query,
        cursor: _cursor,
      );
      if (!mounted || seq != _seq) return;
      final known = _items.map((e) => e.id).toSet();
      setState(() {
        _items.addAll(page.items.where((item) => !known.contains(item.id)));
        _cursor = page.nextCursor;
        _hasMore = page.hasMore;
        _loadingMore = false;
      });
    } catch (_) {
      if (!mounted || seq != _seq) return;
      setState(() => _loadingMore = false);
    }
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
      appBar: AppBar(
        title: Text(widget.title, maxLines: 1, overflow: TextOverflow.ellipsis),
      ),
      body: _buildBody(),
    );
  }

  Widget _buildBody() {
    final hasSubs = widget.subCategories.isNotEmpty;
    if (!hasSubs) {
      if (_loading && _items.isEmpty) {
        return const Center(child: CircularProgressIndicator());
      }
      if (_error != null && _items.isEmpty) {
        return CenteredError(message: _error!, onRetry: _reload);
      }
    }
    return RefreshIndicator(
      onRefresh: _reload,
      child: CustomScrollView(
        controller: _scrollController,
        physics: const AlwaysScrollableScrollPhysics(parent: BouncingScrollPhysics()),
        slivers: [
          if (hasSubs) SliverToBoxAdapter(child: _buildSubCategoryBar()),
          if (_loading && _items.isEmpty)
            const SliverFillRemaining(
              hasScrollBody: false,
              child: Center(child: CircularProgressIndicator()),
            )
          else if (_error != null && _items.isEmpty)
            SliverFillRemaining(
              hasScrollBody: false,
              child: CenteredError(message: _error!, onRetry: _reload),
            )
          else if (_items.isEmpty)
            SliverFillRemaining(
              hasScrollBody: false,
              child: CenteredEmpty(
                message: _selectedSubSlug != null ? '这个小类下还没有图片' : '这里还没有图片',
              ),
            )
          else
            SliverPadding(
              padding: const EdgeInsets.fromLTRB(12, 8, 12, 8),
              sliver: SliverToBoxAdapter(
                child: WaterfallGrid(items: _items, onTap: _openDetail),
              ),
            ),
          if (_items.isNotEmpty)
            SliverToBoxAdapter(
              child: Padding(
                padding: const EdgeInsets.fromLTRB(16, 4, 16, 28),
                child: Center(
                  child: _loadingMore
                      ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
                      : (!_hasMore && _items.isNotEmpty)
                          ? Text(
                              '已经到底了 · 共 ${_items.length} 张',
                              style: TextStyle(color: context.palette.textFaint, fontSize: 12),
                            )
                          : const SizedBox.shrink(),
                ),
              ),
            ),
        ],
      ),
    );
  }

  /// 大类内的小类筛选条：全部 + 各小类（附图片数），横向滚动。
  Widget _buildSubCategoryBar() {
    return SizedBox(
      height: 52,
      child: ListView(
        scrollDirection: Axis.horizontal,
        padding: const EdgeInsets.fromLTRB(12, 8, 12, 4),
        children: [
          Padding(
            padding: const EdgeInsets.only(right: 8),
            child: ChoiceChip(
              label: const Text('全部'),
              selected: _selectedSubSlug == null,
              onSelected: (_) => _selectSub(null),
            ),
          ),
          for (final child in widget.subCategories)
            Padding(
              padding: const EdgeInsets.only(right: 8),
              child: ChoiceChip(
                label: Text('${child.name} ${child.imageCount}'),
                selected: _selectedSubSlug == child.slug,
                onSelected: (_) => _selectSub(child.slug),
              ),
            ),
        ],
      ),
    );
  }
}
