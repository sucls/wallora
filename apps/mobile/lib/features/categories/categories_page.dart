import 'package:material_ui/material_ui.dart';

import '../../app/theme.dart';
import '../../core/models/models.dart';
import '../../core/network/api_exception.dart';
import '../../core/session.dart';
import '../../core/settings/app_settings.dart';
import '../../shared/widgets.dart';
import '../browse/image_list_page.dart';
import '../search/search_page.dart';

/// 分类页：顶部搜索入口 + 双列彩色大类卡片 + 双列「风格随选」细分类卡片。
class CategoriesPage extends StatefulWidget {
  const CategoriesPage({super.key, required this.session});

  final Session session;

  @override
  State<CategoriesPage> createState() => _CategoriesPageState();
}

class _CategoriesPageState extends State<CategoriesPage> {
  List<CategoryNode> _categories = const [];
  bool _loading = true;
  String? _error;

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
      final list = await widget.session.api.categories();
      if (!mounted) return;
      setState(() {
        _categories = list;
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
        _error = '分类加载失败，请稍后重试';
      });
    }
  }

  void _openSearch() {
    Navigator.of(context).push(
      MaterialPageRoute<void>(builder: (_) => SearchPage(session: widget.session)),
    );
  }

  void _openCategory(String title, String slug, {List<CategoryNode> subCategories = const []}) {
    Navigator.of(context).push(
      MaterialPageRoute<void>(
        builder: (_) => ImageListPage(
          session: widget.session,
          title: title,
          categorySlug: slug,
          subCategories: subCategories,
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('分类')),
      body: _buildBody(),
    );
  }

  Widget _buildBody() {
    if (_loading && _categories.isEmpty) {
      return const Center(child: CircularProgressIndicator());
    }
    if (_error != null && _categories.isEmpty) {
      return CenteredError(message: _error!, onRetry: _load);
    }
    final children = <({CategoryNode parent, CategoryNode child})>[];
    for (final parent in _categories) {
      for (final child in parent.children) {
        children.add((parent: parent, child: child));
      }
    }
    return RefreshIndicator(
      onRefresh: _load,
      child: CustomScrollView(
        physics: const AlwaysScrollableScrollPhysics(parent: BouncingScrollPhysics()),
        slivers: [
          SliverPadding(
            padding: const EdgeInsets.fromLTRB(16, 4, 16, 0),
            sliver: SliverToBoxAdapter(child: _buildSearchEntry()),
          ),
          _sectionHeader('浏览大类', '${_categories.length} 个类目 · ${children.length} 个细分类'),
          SliverPadding(
            padding: const EdgeInsets.symmetric(horizontal: 16),
            sliver: SliverGrid(
              gridDelegate: const SliverGridDelegateWithFixedCrossAxisCount(
                crossAxisCount: 2,
                mainAxisSpacing: 12,
                crossAxisSpacing: 12,
                childAspectRatio: 1.42,
              ),
              delegate: SliverChildBuilderDelegate(
                (context, index) => _buildTopCard(_categories[index]),
                childCount: _categories.length,
              ),
            ),
          ),
          if (children.isNotEmpty) ...[
            _sectionHeader('风格随选', '${children.length} 个细分类'),
            SliverPadding(
              padding: const EdgeInsets.symmetric(horizontal: 16),
              sliver: SliverGrid(
                gridDelegate: const SliverGridDelegateWithFixedCrossAxisCount(
                  crossAxisCount: 2,
                  mainAxisSpacing: 10,
                  crossAxisSpacing: 10,
                  childAspectRatio: 1.78,
                ),
                delegate: SliverChildBuilderDelegate(
                  (context, index) => _buildChildCard(children[index].parent, children[index].child),
                  childCount: children.length,
                ),
              ),
            ),
          ],
          SliverToBoxAdapter(child: SizedBox(height: 26 + bottomDockInset(context))),
        ],
      ),
    );
  }

  Widget _buildSearchEntry() {
    final p = context.palette;
    return Semantics(
      button: true,
      label: '搜索壁纸',
      child: Material(
        color: p.surface,
        borderRadius: BorderRadius.circular(24),
        child: InkWell(
          borderRadius: BorderRadius.circular(24),
          onTap: _openSearch,
          child: Container(
            height: 46,
            padding: const EdgeInsets.symmetric(horizontal: 16),
            decoration: BoxDecoration(
              borderRadius: BorderRadius.circular(24),
              border: Border.all(color: p.border),
            ),
            child: Row(
              children: [
                Icon(Icons.search_rounded, size: 20, color: p.textMuted),
                const SizedBox(width: 8),
                Expanded(
                  child: Text(
                    '搜索壁纸、风格、主题',
                    style: TextStyle(color: p.textMuted, fontSize: 14),
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }

  Widget _sectionHeader(String title, String trailing) {
    return SliverPadding(
      padding: const EdgeInsets.fromLTRB(16, 20, 16, 10),
      sliver: SliverToBoxAdapter(
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.baseline,
          textBaseline: TextBaseline.alphabetic,
          children: [
            Text(
              title,
              style: TextStyle(fontSize: 17, fontWeight: FontWeight.w700, color: context.palette.textPrimary),
            ),
            const Spacer(),
            Text(trailing, style: TextStyle(fontSize: 12, color: context.palette.textMuted)),
          ],
        ),
      ),
    );
  }

  Widget _buildTopCard(CategoryNode category) {
    final visual = _visualFor(category.slug);
    return _GradientCard(
      colors: visual.colors,
      icon: visual.icon,
      iconSize: 86,
      title: category.name,
      subtitle: '${category.imageCount} 张 · ${category.children.length} 个分类',
      onTap: () => _openCategory(category.name, category.slug, subCategories: category.children),
    );
  }

  Widget _buildChildCard(CategoryNode parent, CategoryNode child) {
    final parentVisual = _visualFor(parent.slug);
    final colors = [
      Color.lerp(parentVisual.colors.first, const Color(0xFF0B111C), 0.46)!,
      Color.lerp(parentVisual.colors.last, const Color(0xFF0B111C), 0.72)!,
    ];
    return _GradientCard(
      colors: colors,
      icon: _childIcon(child.slug) ?? parentVisual.icon,
      iconSize: 54,
      title: child.name,
      subtitle: '${child.imageCount} 张 · ${parent.name}',
      border: Colors.white.withValues(alpha: 0.08),
      onTap: () => _openCategory('${parent.name} · ${child.name}', child.slug),
    );
  }
}

/// 彩色渐变卡片：大号水印图标 + 底部标题与说明。
class _GradientCard extends StatelessWidget {
  const _GradientCard({
    required this.colors,
    required this.icon,
    required this.iconSize,
    required this.title,
    required this.subtitle,
    required this.onTap,
    this.border,
  });

  final List<Color> colors;
  final IconData icon;
  final double iconSize;
  final String title;
  final String subtitle;
  final VoidCallback onTap;
  final Color? border;

  @override
  Widget build(BuildContext context) {
    return ClipRRect(
      borderRadius: BorderRadius.circular(18),
      child: Stack(
        fit: StackFit.expand,
        children: [
          DecoratedBox(
            decoration: BoxDecoration(
              gradient: LinearGradient(
                begin: Alignment.topLeft,
                end: Alignment.bottomRight,
                colors: colors,
              ),
              border: border == null ? null : Border.all(color: border!),
              borderRadius: BorderRadius.circular(18),
            ),
          ),
          Positioned(
            right: -8,
            bottom: -8,
            child: Icon(icon, size: iconSize, color: Colors.white.withValues(alpha: 0.2)),
          ),
          Positioned(
            right: 12,
            top: 10,
            child: Icon(
              Icons.north_east_rounded,
              size: 15,
              color: Colors.white.withValues(alpha: 0.65),
            ),
          ),
          Positioned(
            left: 13,
            right: 12,
            bottom: 11,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              mainAxisSize: MainAxisSize.min,
              children: [
                Text(
                  title,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(
                    fontSize: 16,
                    fontWeight: FontWeight.w800,
                    color: Colors.white,
                    shadows: [Shadow(color: Colors.black38, blurRadius: 8, offset: Offset(0, 1))],
                  ),
                ),
                const SizedBox(height: 3),
                Text(
                  subtitle,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(fontSize: 11, color: Colors.white.withValues(alpha: 0.84)),
                ),
              ],
            ),
          ),
          Material(
            color: Colors.transparent,
            child: InkWell(onTap: onTap, splashColor: Colors.white24, highlightColor: Colors.white10),
          ),
        ],
      ),
    );
  }
}

class _CategoryVisual {
  const _CategoryVisual(this.colors, this.icon);

  final List<Color> colors;
  final IconData icon;
}

const Map<String, _CategoryVisual> _visuals = {
  'anime-culture': _CategoryVisual([Color(0xFFFF5FA2), Color(0xFF7C3AED)], Icons.auto_awesome_rounded),
  'illustration-anime': _CategoryVisual([Color(0xFFFF8A65), Color(0xFFEC4899)], Icons.brush_rounded),
  '3d-concept': _CategoryVisual([Color(0xFF22D3EE), Color(0xFF2563EB)], Icons.view_in_ar_rounded),
  'modern-featured': _CategoryVisual([Color(0xFFFB923C), Color(0xFFF43F5E)], Icons.workspace_premium_rounded),
  'nature-landscape': _CategoryVisual([Color(0xFF34D399), Color(0xFF0D9488)], Icons.landscape_rounded),
  'lifestyle': _CategoryVisual([Color(0xFFFBBF24), Color(0xFFEC4899)], Icons.local_cafe_rounded),
  'art-fantasy': _CategoryVisual([Color(0xFFA78BFA), Color(0xFF6D28D9)], Icons.palette_rounded),
  'minimal-abstract': _CategoryVisual([Color(0xFF94A3B8), Color(0xFF475569)], Icons.blur_on_rounded),
  'people': _CategoryVisual([Color(0xFFFB7185), Color(0xFFC026D3)], Icons.person_rounded),
  'tech-game': _CategoryVisual([Color(0xFF38BDF8), Color(0xFF0F766E)], Icons.sports_esports_rounded),
};

const Map<String, IconData> _childIcons = {
  'anime': Icons.auto_awesome_rounded,
  'cosplay': Icons.theater_comedy_rounded,
  'lolita': Icons.checkroom_rounded,
  'bishoujo': Icons.face_retouching_natural_rounded,
  'jk-uniform': Icons.school_rounded,
  'hanfu': Icons.dry_cleaning_rounded,
  'game-cg': Icons.sports_esports_rounded,
  'cute': Icons.emoji_emotions_rounded,
  'pixel': Icons.grid_view_rounded,
  'chinese-style': Icons.brush_rounded,
  'illustration': Icons.color_lens_rounded,
  '3d': Icons.view_in_ar_rounded,
  'cg': Icons.computer_rounded,
  'low-poly': Icons.change_history_rounded,
  'mecha': Icons.precision_manufacturing_rounded,
  'modern': Icons.apartment_rounded,
  'featured': Icons.workspace_premium_rounded,
  'typography': Icons.title_rounded,
  'minimal': Icons.crop_square_rounded,
  'seasons': Icons.eco_rounded,
  'flowers': Icons.local_florist_rounded,
  'mountain': Icons.terrain_rounded,
  'ocean': Icons.waves_rounded,
  'starry': Icons.nights_stay_rounded,
  'landscape': Icons.landscape_rounded,
  'cars': Icons.directions_car_filled_rounded,
  'sports': Icons.sports_soccer_rounded,
  'travel': Icons.flight_takeoff_rounded,
  'food': Icons.ramen_dining_rounded,
  'pets': Icons.pets_rounded,
  'abstract': Icons.blur_on_rounded,
  'oil-painting': Icons.palette_rounded,
  'watercolor': Icons.water_drop_rounded,
  'ink': Icons.gesture_rounded,
  'sci-fi': Icons.rocket_launch_rounded,
  'fantasy': Icons.auto_fix_high_rounded,
  'line-art': Icons.timeline_rounded,
  'gradient': Icons.gradient_rounded,
  'geometry': Icons.hexagon_outlined,
  'couple': Icons.favorite_rounded,
  'boy': Icons.face_rounded,
  'beauty': Icons.face_retouching_natural_rounded,
  'portrait': Icons.person_rounded,
  'mechanical': Icons.settings_rounded,
  'cyberpunk': Icons.bolt_rounded,
  'game': Icons.sports_esports_rounded,
  'tech': Icons.memory_rounded,
};

_CategoryVisual _visualFor(String slug) {
  final known = _visuals[slug];
  if (known != null) return known;
  final palette = _paletteFor(slug);
  return _CategoryVisual(palette, _childIcons[slug] ?? Icons.collections_bookmark_rounded);
}

List<Color> _paletteFor(String slug) {
  const palettes = [
    [Color(0xFF22D3EE), Color(0xFF2563EB)],
    [Color(0xFFFF7EB6), Color(0xFF7C3AED)],
    [Color(0xFF34D399), Color(0xFF0D9488)],
    [Color(0xFFFB923C), Color(0xFFF43F5E)],
    [Color(0xFFA78BFA), Color(0xFF6D28D9)],
  ];
  var hash = 0;
  for (final code in slug.codeUnits) {
    hash = (hash * 31 + code) & 0x7fffffff;
  }
  return palettes[hash % palettes.length];
}

IconData? _childIcon(String slug) => _childIcons[slug];
