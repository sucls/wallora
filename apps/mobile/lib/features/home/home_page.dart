import 'package:material_ui/material_ui.dart';

import '../../app/theme.dart';
import '../../core/models/models.dart';
import '../../core/network/api_exception.dart';
import '../../core/session.dart';
import '../../core/settings/app_settings.dart';
import '../../shared/widgets.dart';
import '../detail/detail_page.dart';
import '../search/search_page.dart';
import '../submission/submission_page.dart';

/// 首页：首页主视觉条 + 类目筛选 + 双列瀑布流无限滚动。
class HomePage extends StatefulWidget {
  const HomePage({super.key, required this.session});

  final Session session;

  @override
  State<HomePage> createState() => _HomePageState();
}

class _HomePageState extends State<HomePage> {
  final ScrollController _scrollController = ScrollController();
  final List<ImageCard> _items = [];

  List<ImageCard> _heroes = const [];
  List<CategoryNode> _categories = const [];
  String? _selectedCategory;
  String? _cursor;
  bool _hasMore = true;
  bool _loading = true;
  bool _loadingMore = false;
  String? _error;

  @override
  void initState() {
    super.initState();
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
    if (_scrollController.position.pixels >= _scrollController.position.maxScrollExtent - 600) {
      _loadMore();
    }
  }

  Future<List<T>> _safeList<T>(Future<List<T>> Function() loader) async {
    try {
      return await loader();
    } catch (_) {
      return <T>[];
    }
  }

  Future<void> _reload() async {
    setState(() {
      _loading = _items.isEmpty;
      _error = null;
    });
    final api = widget.session.api;
    try {
      final pageFuture = api.images(category: _selectedCategory);
      final heroFuture = _safeList(api.homeHero);
      final categoryFuture = _safeList(api.categories);
      final page = await pageFuture;
      if (!mounted) return;
      // 图片列表先到先渲染，不等精选条与分类接口
      setState(() {
        _items
          ..clear()
          ..addAll(page.items);
        _cursor = page.nextCursor;
        _hasMore = page.hasMore;
        _loading = false;
        _error = null;
      });
      final heroes = await heroFuture;
      final categories = await categoryFuture;
      if (!mounted) return;
      setState(() {
        _heroes = heroes;
        _categories = categories;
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
        _error = '加载失败，请检查网络后重试';
      });
    }
  }

  Future<void> _loadMore() async {
    if (_loading || _loadingMore || !_hasMore) return;
    setState(() => _loadingMore = true);
    try {
      final page = await widget.session.api.images(
        category: _selectedCategory,
        cursor: _cursor,
      );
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

  Future<void> _selectCategory(String? slug) async {
    if (_selectedCategory == slug) return;
    setState(() {
      _selectedCategory = slug;
      _items.clear();
      _cursor = null;
      _hasMore = true;
      _loading = true;
      _error = null;
    });
    try {
      final page = await widget.session.api.images(category: slug);
      if (!mounted) return;
      setState(() {
        _items.addAll(page.items);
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
        _error = '加载失败，请检查网络后重试';
      });
    }
  }

  void _openDetail(ImageCard image) {
    Navigator.of(context).push(
      MaterialPageRoute<void>(
        builder: (_) => DetailPage(session: widget.session, imageId: image.id, initial: image),
      ),
    );
  }

  void _openSearch() {
    Navigator.of(context).push(
      MaterialPageRoute<void>(builder: (_) => SearchPage(session: widget.session)),
    );
  }

  void _openSubmissions() {
    Navigator.of(context).push<void>(
      MaterialPageRoute<void>(builder: (_) => SubmissionPage(session: widget.session)),
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text('Wallora'),
        actions: [
          IconButton(
            tooltip: '上传共享',
            onPressed: _openSubmissions,
            icon: const Icon(Icons.add_photo_alternate_outlined, size: 24),
          ),
          IconButton(
            tooltip: '搜索',
            onPressed: _openSearch,
            icon: const Icon(Icons.search_rounded, size: 26),
          ),
          const SizedBox(width: 6),
        ],
      ),
      body: RefreshIndicator(
        onRefresh: _reload,
        child: _buildScrollView(),
      ),
    );
  }

  Widget _buildScrollView() {
    if (_loading && _items.isEmpty) {
      return ListView(
        physics: const AlwaysScrollableScrollPhysics(),
        children: const [
          SizedBox(height: 240),
          Center(child: CircularProgressIndicator()),
        ],
      );
    }
    if (_error != null && _items.isEmpty) {
      return ListView(
        physics: const AlwaysScrollableScrollPhysics(),
        children: [
          SizedBox(height: 120),
          CenteredError(message: _error!, onRetry: _reload),
        ],
      );
    }

    return CustomScrollView(
      controller: _scrollController,
      physics: const AlwaysScrollableScrollPhysics(parent: BouncingScrollPhysics()),
      slivers: [
        if (_heroes.isNotEmpty) SliverToBoxAdapter(child: _buildHeroStrip()),
        if (_categories.isNotEmpty) SliverToBoxAdapter(child: _buildCategoryChips()),
        if (_items.isEmpty)
          const SliverFillRemaining(
            hasScrollBody: false,
            child: CenteredEmpty(message: '这个分类下还没有图片'),
          )
        else
          SliverPadding(
            padding: const EdgeInsets.fromLTRB(12, 4, 12, 8),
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
                          '已经到底了 · 共 ${_items.length} 张',
                          style: TextStyle(color: context.palette.textFaint, fontSize: 12),
                        )
                      : const SizedBox.shrink(),
            ),
          ),
        ),
      ],
    );
  }

  Widget _buildHeroStrip() {
    return Padding(
      padding: const EdgeInsets.only(top: 6, bottom: 10),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 0, 16, 8),
            child: Text(
              '编辑精选',
              style: TextStyle(fontSize: 15, fontWeight: FontWeight.w600, color: context.palette.textPrimary),
            ),
          ),
          SizedBox(
            height: 164,
            child: ListView.separated(
              padding: const EdgeInsets.symmetric(horizontal: 14),
              scrollDirection: Axis.horizontal,
              itemCount: _heroes.length,
              separatorBuilder: (_, _) => const SizedBox(width: 10),
              itemBuilder: (context, index) {
                final image = _heroes[index];
                final colorValue = parseHexColor(image.dominantColor);
                return SizedBox(
                  width: 250,
                  child: ClipRRect(
                    borderRadius: BorderRadius.circular(16),
                    child: GestureDetector(
                      onTap: () => _openDetail(image),
                      child: Stack(
                        fit: StackFit.expand,
                        children: [
                          RemoteImage(
                            url: image.listImageUrl,
                            fallbackUrl: image.imageUrl,
                            cacheWidth: 768,
                            placeholderColor: colorValue == null ? null : Color(colorValue),
                            blurDataUrl: image.blurDataUrl,
                          ),
                          Positioned(
                            left: 10,
                            right: 10,
                            bottom: 10,
                            child: GlassOverlay(
                              blur: 18,
                              padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
                              child: Text(
                                image.title.isEmpty ? '未命名' : image.title,
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                                style: const TextStyle(
                                  color: Colors.white,
                                  fontSize: 13.5,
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
                                  borderRadius: BorderRadius.circular(16),
                                  border: Border.all(color: Colors.white.withValues(alpha: 0.10)),
                                ),
                              ),
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
                );
              },
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildCategoryChips() {
    return SizedBox(
      height: 46,
      child: ListView(
        padding: const EdgeInsets.symmetric(horizontal: 12),
        scrollDirection: Axis.horizontal,
        children: [
          Padding(
            padding: const EdgeInsets.only(right: 8),
            child: ChoiceChip(
              label: const Text('全部'),
              selected: _selectedCategory == null,
              onSelected: (_) => _selectCategory(null),
            ),
          ),
          for (final category in _categories)
            Padding(
              padding: const EdgeInsets.only(right: 8),
              child: ChoiceChip(
                label: Text(category.name),
                selected: _selectedCategory == category.slug,
                onSelected: (_) => _selectCategory(category.slug),
              ),
            ),
        ],
      ),
    );
  }
}
