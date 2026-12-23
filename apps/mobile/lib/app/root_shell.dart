import 'dart:ui' show ImageFilter;

import 'package:material_ui/material_ui.dart';

import '../core/session.dart';
import '../core/settings/app_settings.dart';
import '../features/account/account_page.dart';
import '../features/categories/categories_page.dart';
import '../features/favorites/favorites_page.dart';
import '../features/home/home_page.dart';
import '../features/swipe/swipe_page.dart';
import 'theme.dart';

/// 主框架：底部导航（发现 / 翻看 / 分类 / 收藏 / 我的）。
/// 全屏悬浮模式（默认）：内容延伸到屏幕底部，导航胶囊以毛玻璃悬浮在内容之上。
class RootShell extends StatefulWidget {
  const RootShell({super.key, required this.session});

  final Session session;

  @override
  State<RootShell> createState() => _RootShellState();
}

class _RootShellState extends State<RootShell> {
  int _index = 0;

  late final List<Widget> _pages = [
    HomePage(session: widget.session),
    SwipePage(session: widget.session),
    CategoriesPage(session: widget.session),
    FavoritesPage(session: widget.session),
    AccountPage(session: widget.session),
  ];

  static const _tabs = [
    (icon: Icons.explore_outlined, selectedIcon: Icons.explore_rounded, label: '发现'),
    (icon: Icons.swipe_rounded, selectedIcon: Icons.favorite_rounded, label: '翻看'),
    (icon: Icons.grid_view_outlined, selectedIcon: Icons.grid_view_rounded, label: '分类'),
    (icon: Icons.favorite_border_rounded, selectedIcon: Icons.favorite_rounded, label: '收藏'),
    (icon: Icons.person_outline_rounded, selectedIcon: Icons.person_rounded, label: '我的'),
  ];

  void _select(int value) {
    if (_index == value) return;
    setState(() => _index = value);
  }

  @override
  Widget build(BuildContext context) {
    final settings = SettingsScope.of(context);
    final floating = settings.floatingNav;
    return Scaffold(
      backgroundColor: Colors.transparent,
      extendBody: floating,
      body: IndexedStack(index: _index, children: _pages),
      bottomNavigationBar: floating
          ? _FloatingDock(selectedIndex: _index, onSelected: _select)
          : NavigationBar(
              selectedIndex: _index,
              onDestinationSelected: _select,
              destinations: [
                for (final tab in _tabs)
                  NavigationDestination(
                    icon: Icon(tab.icon),
                    selectedIcon: Icon(tab.selectedIcon),
                    label: tab.label,
                  ),
              ],
            ),
    );
  }
}

/// 悬浮胶囊导航：毛玻璃背景 + 选中项高亮胶囊，悬浮于内容之上。
class _FloatingDock extends StatelessWidget {
  const _FloatingDock({required this.selectedIndex, required this.onSelected});

  final int selectedIndex;
  final ValueChanged<int> onSelected;

  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    return SafeArea(
      top: false,
      minimum: const EdgeInsets.fromLTRB(16, 0, 16, 10),
      child: Center(
        heightFactor: 1,
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 430),
          child: DecoratedBox(
            decoration: BoxDecoration(
              borderRadius: BorderRadius.circular(32),
              boxShadow: [
                BoxShadow(
                  color: Colors.black.withValues(alpha: 0.22),
                  blurRadius: 26,
                  offset: const Offset(0, 10),
                ),
              ],
            ),
            child: ClipRRect(
              borderRadius: BorderRadius.circular(32),
              child: BackdropFilter(
                filter: ImageFilter.blur(sigmaX: 30, sigmaY: 30),
                child: Container(
                  height: 62,
                  padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 6),
                  decoration: BoxDecoration(
                    // 半透明磨砂底 + 顶部高光，背景内容透过胶囊呈模糊可见。
                    gradient: LinearGradient(
                      begin: Alignment.topCenter,
                      end: Alignment.bottomCenter,
                      colors: [
                        Color.alphaBlend(Colors.white.withValues(alpha: 0.07), p.dockBackground),
                        p.dockBackground,
                      ],
                    ),
                    borderRadius: BorderRadius.circular(32),
                    border: Border.all(color: p.dockBorder),
                  ),
                  child: Row(
                    children: [
                      for (var i = 0; i < _RootShellState._tabs.length; i++)
                        Expanded(
                          child: _DockItem(
                            icon: _RootShellState._tabs[i].icon,
                            selectedIcon: _RootShellState._tabs[i].selectedIcon,
                            label: _RootShellState._tabs[i].label,
                            selected: i == selectedIndex,
                            onTap: () => onSelected(i),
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
    );
  }
}

class _DockItem extends StatelessWidget {
  const _DockItem({
    required this.icon,
    required this.selectedIcon,
    required this.label,
    required this.selected,
    required this.onTap,
  });

  final IconData icon;
  final IconData selectedIcon;
  final String label;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    final color = selected ? p.accent : p.textMuted;
    return Semantics(
      button: true,
      selected: selected,
      label: label,
      child: Material(
        color: Colors.transparent,
        child: InkWell(
          borderRadius: BorderRadius.circular(24),
          onTap: onTap,
          child: AnimatedContainer(
            duration: const Duration(milliseconds: 220),
            curve: Curves.easeOutCubic,
            decoration: BoxDecoration(
              color: selected ? p.accent.withValues(alpha: 0.18) : Colors.transparent,
              borderRadius: BorderRadius.circular(24),
              border: Border.all(
                color: selected ? p.accent.withValues(alpha: 0.36) : Colors.transparent,
              ),
            ),
            child: Column(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                Icon(selected ? selectedIcon : icon, size: 23, color: color),
                const SizedBox(height: 2),
                Text(
                  label,
                  style: TextStyle(
                    fontSize: 11,
                    fontWeight: selected ? FontWeight.w700 : FontWeight.w500,
                    color: color,
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
