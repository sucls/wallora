import 'dart:async' show unawaited;
import 'dart:io';

import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import '../../app/theme.dart';
import '../../core/models/models.dart';
import '../../core/network/api_exception.dart';
import '../../core/platform/native_bridge.dart';
import '../../core/session.dart';
import '../../shared/widgets.dart';
import '../account/login_page.dart';

/// 用户上传共享：登录用户选图投稿（先审后发）、查看审核状态与撤回待审核投稿。
class SubmissionPage extends StatefulWidget {
  const SubmissionPage({super.key, required this.session});

  final Session session;

  @override
  State<SubmissionPage> createState() => _SubmissionPageState();
}

class _SubmissionPageState extends State<SubmissionPage> {
  List<SubmissionView> _items = [];
  List<CategoryNode> _leafCategories = [];
  bool _loading = true;
  bool _submitting = false;
  String? _error;

  static const _statusLabels = {
    'PENDING': '待审核',
    'APPROVED': '已通过',
    'REJECTED': '已驳回',
    'REVOKED': '已撤回/下架',
  };

  @override
  void initState() {
    super.initState();
    if (widget.session.isLoggedIn) {
      _load();
    } else {
      _loading = false;
    }
  }

  @override
  void didUpdateWidget(covariant SubmissionPage oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (!oldWidget.session.isLoggedIn && widget.session.isLoggedIn) {
      _load();
    }
  }

  Future<void> _load() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final results = await Future.wait([
        widget.session.api.mySubmissions(),
        widget.session.api.categories(),
      ]);
      if (!mounted) return;
      final items = results[0] as List<SubmissionView>;
      final categories = results[1] as List<CategoryNode>;
      final leaves = <CategoryNode>[];
      void collect(List<CategoryNode> nodes) {
        for (final node in nodes) {
          if (node.children.isEmpty) {
            leaves.add(node);
          } else {
            collect(node.children);
          }
        }
      }
      collect(categories);
      setState(() {
        _items = items;
        _leafCategories = leaves;
        _loading = false;
      });
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() {
        _error = e.message;
        _loading = false;
      });
    }
  }

  Future<void> _openLogin() async {
    final changed = await Navigator.of(context).push<bool>(
      MaterialPageRoute<bool>(builder: (_) => LoginPage(session: widget.session)),
    );
    if (changed == true && mounted && widget.session.isLoggedIn) {
      await _load();
    }
  }

  Future<void> _pickAndSubmit() async {
    if (_submitting) return;
    setState(() => _submitting = true);
    String? path;
    try {
      path = await NativeBridge.pickImage(maxSize: 4096);
      if (path == null || !mounted) return;
      final bytes = await File(path).readAsBytes();
      if (bytes.length > 20 * 1024 * 1024) {
        if (!mounted) return;
        showAppMessage(context, '图片不能超过 20 MB');
        return;
      }
      final confirmed = await _showSubmitSheet(bytes.length);
      if (confirmed == null || !mounted) return;
      final created = await widget.session.api.submitImage(
        fileName: 'ugc_${DateTime.now().millisecondsSinceEpoch}.jpg',
        bytes: bytes,
        title: confirmed.$1,
        categoryId: confirmed.$2,
        notes: confirmed.$3,
      );
      if (!mounted) return;
      showAppMessage(context, '投稿 #${created.id} 已提交，等待审核');
      await _load();
    } on PlatformException catch (e) {
      if (mounted) showAppMessage(context, e.message ?? '选择图片失败');
    } on ApiException catch (e) {
      if (mounted) showAppMessage(context, e.message);
    } catch (_) {
      if (mounted) showAppMessage(context, '上传失败，请重试');
    } finally {
      if (path != null) {
        try {
          await NativeBridge.deleteStoredFile(path);
        } catch (_) {
          // 临时图片清理失败不影响投稿结果
        }
      }
      if (mounted) setState(() => _submitting = false);
    }
  }

  Future<(String, int?, String)?> _showSubmitSheet(int byteLength) async {
    final titleController = TextEditingController();
    final notesController = TextEditingController();
    int? categoryId;
    var authorized = false;
    final p = context.palette;
    return showModalBottomSheet<(String, int?, String)?>(
      context: context,
      isScrollControlled: true,
      builder: (sheetContext) => StatefulBuilder(
        builder: (sheetContext, setSheetState) => Padding(
          padding: EdgeInsets.only(
            left: 20,
            right: 20,
            top: 20,
            bottom: MediaQuery.of(sheetContext).viewInsets.bottom + 20,
          ),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('投稿共享', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w700, color: p.textPrimary)),
              const SizedBox(height: 6),
              Text(
                '已选图片 ${(byteLength / 1024).toStringAsFixed(0)} KB · 最长边需 ≥ 600px，每日最多 5 张',
                style: TextStyle(fontSize: 12, color: p.textMuted),
              ),
              const SizedBox(height: 14),
              TextField(
                controller: titleController,
                maxLength: 200,
                decoration: const InputDecoration(labelText: '标题', border: OutlineInputBorder()),
              ),
              const SizedBox(height: 10),
              DropdownButtonFormField<int?>(
                initialValue: null,
                decoration: const InputDecoration(labelText: '期望分类（可选）', border: OutlineInputBorder()),
                items: [
                  const DropdownMenuItem<int?>(value: null, child: Text('不指定，由审核人员归类')),
                  for (final c in _leafCategories)
                    DropdownMenuItem<int?>(value: c.id, child: Text(c.name)),
                ],
                onChanged: (value) => setSheetState(() => categoryId = value),
              ),
              const SizedBox(height: 10),
              TextField(
                controller: notesController,
                maxLength: 500,
                maxLines: 2,
                decoration: const InputDecoration(labelText: '投稿说明（可选）', border: OutlineInputBorder()),
              ),
              const SizedBox(height: 8),
              CheckboxListTile(
                contentPadding: EdgeInsets.zero,
                value: authorized,
                onChanged: (value) => setSheetState(() => authorized = value == true),
                title: const Text('我确认拥有该图片著作权或已获合法授权，同意在 Wallora 公开展示', style: TextStyle(fontSize: 12)),
              ),
              const SizedBox(height: 8),
              SizedBox(
                width: double.infinity,
                child: FilledButton(
                  onPressed: () {
                    final title = titleController.text.trim();
                    if (title.isEmpty || !authorized) {
                      showAppMessage(sheetContext, '请填写标题并确认授权声明');
                      return;
                    }
                    Navigator.of(sheetContext).pop((title, categoryId, notesController.text.trim()));
                  },
                  child: const Text('提交审核'),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Future<void> _revoke(SubmissionView item) async {
    try {
      await widget.session.api.revokeSubmission(item.id);
      if (!mounted) return;
      showAppMessage(context, '投稿已撤回');
      await _load();
    } on ApiException catch (e) {
      if (mounted) showAppMessage(context, e.message);
    }
  }

  Color _statusColor(String status, WalloraPalette p) {
    return switch (status) {
      'APPROVED' => const Color(0xFF3FB950),
      'REJECTED' => p.danger,
      'PENDING' => const Color(0xFFE3B341),
      _ => p.textMuted,
    };
  }

  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    return Scaffold(
      appBar: AppBar(
        title: const Text('上传共享'),
        actions: [
          if (widget.session.isLoggedIn)
            IconButton(
              tooltip: '刷新',
              onPressed: () => unawaited(_load()),
              icon: const Icon(Icons.refresh_rounded),
            ),
        ],
      ),
      floatingActionButton: widget.session.isLoggedIn
          ? FloatingActionButton.extended(
              onPressed: _submitting ? null : () => unawaited(_pickAndSubmit()),
              icon: _submitting
                  ? const SizedBox(
                      width: 16,
                      height: 16,
                      child: CircularProgressIndicator(strokeWidth: 2),
                    )
                  : const Icon(Icons.add_photo_alternate_outlined),
              label: Text(_submitting ? '上传中…' : '选择图片投稿'),
            )
          : null,
      body: !widget.session.isLoggedIn
          ? Center(
              child: Padding(
                padding: const EdgeInsets.all(32),
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Icon(Icons.cloud_upload_outlined, size: 52, color: p.accent),
                    const SizedBox(height: 14),
                    Text('登录后上传共享', style: TextStyle(fontSize: 19, fontWeight: FontWeight.w700, color: p.textPrimary)),
                    const SizedBox(height: 8),
                    Text(
                      '投稿先审后发，审核通过后会在图片库中公开展示；不公开的 EXIF/GPS 信息不会入库。',
                      textAlign: TextAlign.center,
                      style: TextStyle(fontSize: 13, color: p.textMuted),
                    ),
                    const SizedBox(height: 20),
                    FilledButton(onPressed: () => unawaited(_openLogin()), child: const Text('登录 / 注册')),
                  ],
                ),
              ),
            )
          : _loading
              ? const Center(child: CircularProgressIndicator())
              : _error != null
                  ? Center(
                      child: Column(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Text(_error!, style: TextStyle(color: p.textSecondary)),
                          const SizedBox(height: 12),
                          FilledButton(onPressed: () => unawaited(_load()), child: const Text('重试')),
                        ],
                      ),
                    )
                  : _items.isEmpty
                      ? Center(
                          child: Column(
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              Icon(Icons.photo_library_outlined, size: 48, color: p.textMuted),
                              const SizedBox(height: 12),
                              Text('还没有投稿记录', style: TextStyle(fontSize: 16, color: p.textSecondary)),
                              const SizedBox(height: 6),
                              Text('点击右下角选择图片投稿', style: TextStyle(fontSize: 12, color: p.textMuted)),
                            ],
                          ),
                        )
                      : RefreshIndicator(
                          onRefresh: _load,
                          child: ListView.separated(
                            padding: const EdgeInsets.fromLTRB(16, 8, 16, 110),
                            itemCount: _items.length,
                            separatorBuilder: (_, _) => const SizedBox(height: 10),
                            itemBuilder: (_, index) => _buildItem(_items[index], p),
                          ),
                        ),
    );
  }

  Widget _buildItem(SubmissionView item, WalloraPalette p) {
    final statusColor = _statusColor(item.status, p);
    return Container(
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: p.surface,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: p.border),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          ClipRRect(
            borderRadius: BorderRadius.circular(10),
            child: SizedBox(
              width: 68,
              height: 68,
              child: item.previewUrl != null
                  ? RemoteImage(
                      url: item.previewUrl!,
                      fit: BoxFit.cover,
                      placeholderColor: p.placeholder,
                    )
                  : Container(color: p.placeholder, child: Icon(Icons.image_outlined, color: p.faintIcon)),
            ),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(item.title, maxLines: 1, overflow: TextOverflow.ellipsis,
                    style: TextStyle(fontSize: 14, fontWeight: FontWeight.w600, color: p.textPrimary)),
                const SizedBox(height: 4),
                Row(
                  children: [
                    Container(
                      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 2),
                      decoration: BoxDecoration(
                        color: statusColor.withValues(alpha: 0.16),
                        borderRadius: BorderRadius.circular(8),
                      ),
                      child: Text(
                        _statusLabels[item.status] ?? item.status,
                        style: TextStyle(fontSize: 11, fontWeight: FontWeight.w600, color: statusColor),
                      ),
                    ),
                    const SizedBox(width: 8),
                    Text('${item.width}×${item.height}', style: TextStyle(fontSize: 11, color: p.textMuted)),
                  ],
                ),
                if (item.reviewReason != null && item.reviewReason!.isNotEmpty) ...[
                  const SizedBox(height: 4),
                  Text('备注：${item.reviewReason}', style: TextStyle(fontSize: 11, color: p.textSecondary)),
                ],
                if (item.isPending) ...[
                  const SizedBox(height: 4),
                  Align(
                    alignment: Alignment.centerRight,
                    child: TextButton(
                      onPressed: () => unawaited(_revoke(item)),
                      child: Text('撤回', style: TextStyle(color: p.danger, fontSize: 12)),
                    ),
                  ),
                ],
              ],
            ),
          ),
        ],
      ),
    );
  }
}
