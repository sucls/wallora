import 'package:material_ui/material_ui.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../app/theme.dart';
import '../../core/models/models.dart';
import '../../core/session.dart';
import '../../shared/widgets.dart';
import '../browse/image_list_page.dart';

/// 搜索页：关键词搜索（保留最近记录）+ 热门标签入口。
class SearchPage extends StatefulWidget {
  const SearchPage({super.key, required this.session});

  final Session session;

  @override
  State<SearchPage> createState() => _SearchPageState();
}

class _SearchPageState extends State<SearchPage> {
  static const _kHistoryKey = 'wallora.search_history';
  static const _maxHistory = 10;

  final TextEditingController _controller = TextEditingController();
  final FocusNode _focusNode = FocusNode();
  List<String> _history = const [];
  List<TagItem> _tags = const [];

  @override
  void initState() {
    super.initState();
    _loadHistory();
    _loadTags();
  }

  @override
  void dispose() {
    _controller.dispose();
    _focusNode.dispose();
    super.dispose();
  }

  Future<void> _loadHistory() async {
    final prefs = await SharedPreferences.getInstance();
    final saved = prefs.getStringList(_kHistoryKey) ?? const <String>[];
    if (!mounted) return;
    setState(() => _history = saved);
  }

  Future<void> _remember(String keyword) async {
    final next = <String>[
      keyword,
      ..._history.where((item) => item != keyword),
    ].take(_maxHistory).toList();
    final prefs = await SharedPreferences.getInstance();
    await prefs.setStringList(_kHistoryKey, next);
    if (!mounted) return;
    setState(() => _history = next);
  }

  Future<void> _removeHistory(String keyword) async {
    final next = _history.where((item) => item != keyword).toList();
    final prefs = await SharedPreferences.getInstance();
    await prefs.setStringList(_kHistoryKey, next);
    if (!mounted) return;
    setState(() => _history = next);
  }

  Future<void> _loadTags() async {
    try {
      final tags = await widget.session.api.tags();
      tags.sort((a, b) => b.imageCount.compareTo(a.imageCount));
      if (!mounted) return;
      setState(() => _tags = tags.take(14).toList());
    } catch (_) {
      // 标签加载失败不阻塞搜索
    }
  }

  Future<void> _submit(String raw) async {
    final keyword = raw.trim();
    if (keyword.isEmpty) return;
    _controller.text = keyword;
    _focusNode.unfocus();
    await _remember(keyword);
    if (!mounted) return;
    Navigator.of(context).push(
      MaterialPageRoute<void>(
        builder: (_) => ImageListPage(session: widget.session, title: '搜索 · $keyword', query: keyword),
      ),
    );
  }

  void _openTag(TagItem tag) {
    Navigator.of(context).push(
      MaterialPageRoute<void>(
        builder: (_) => ImageListPage(session: widget.session, title: '标签 · ${tag.name}', tag: tag.name),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    return Scaffold(
      appBar: AppBar(
        titleSpacing: 0,
        title: Padding(
          padding: const EdgeInsets.only(right: 12),
          child: TextField(
            controller: _controller,
            focusNode: _focusNode,
            autofocus: true,
            textInputAction: TextInputAction.search,
            onSubmitted: _submit,
            decoration: InputDecoration(
              hintText: '搜索标题或作者',
              prefixIcon: const Icon(Icons.search_rounded),
              suffixIcon: IconButton(
                tooltip: '搜索',
                onPressed: () => _submit(_controller.text),
                icon: const Icon(Icons.arrow_forward_rounded),
              ),
              isDense: true,
            ),
          ),
        ),
      ),
      body: ListView(
        padding: const EdgeInsets.fromLTRB(16, 12, 16, 28),
        children: [
          if (_history.isNotEmpty) ...[
            Text('最近搜索', style: TextStyle(fontSize: 13, color: p.textSecondary)),
            const SizedBox(height: 10),
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: [
                for (final keyword in _history)
                  InputChip(
                    label: Text(keyword),
                    onPressed: () => _submit(keyword),
                    onDeleted: () => _removeHistory(keyword),
                  ),
              ],
            ),
            const SizedBox(height: 22),
          ],
          if (_tags.isNotEmpty) ...[
            Text('热门标签', style: TextStyle(fontSize: 13, color: p.textSecondary)),
            const SizedBox(height: 10),
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: [
                for (final tag in _tags)
                  ActionChip(
                    label: Text('${tag.name} ${tag.imageCount}'),
                    onPressed: () => _openTag(tag),
                  ),
              ],
            ),
          ],
          if (_history.isEmpty && _tags.isEmpty) ...[
            const SizedBox(height: 80),
            const CenteredEmpty(message: '输入标题或作者关键词开始搜索', icon: Icons.search_rounded),
          ],
        ],
      ),
    );
  }
}
