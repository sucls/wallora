import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import '../../app/theme.dart';
import '../../core/config/app_config.dart';
import '../../core/platform/native_bridge.dart';
import '../../core/session.dart';
import '../../core/settings/app_settings.dart';
import '../../shared/widgets.dart';
import '../settings/settings_page.dart';
import '../submission/submission_page.dart';
import 'login_page.dart';

/// 个人中心：可更换的用户头像、登录态信息、设置入口、下载额度说明与关于信息。
class AccountPage extends StatefulWidget {
  const AccountPage({super.key, required this.session});

  final Session session;

  @override
  State<AccountPage> createState() => _AccountPageState();
}

class _AccountPageState extends State<AccountPage> {
  bool _avatarBusy = false;

  Future<void> _openLogin() async {
    await Navigator.of(context).push<bool>(
      MaterialPageRoute(builder: (_) => LoginPage(session: widget.session)),
    );
  }

  void _openSettings() {
    Navigator.of(context).push(
      MaterialPageRoute<void>(builder: (_) => const SettingsPage()),
    );
  }

  Future<void> _openSubmissions() async {
    await Navigator.of(context).push<void>(
      MaterialPageRoute<void>(builder: (_) => SubmissionPage(session: widget.session)),
    );
  }

  Future<void> _confirmLogout() async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('退出登录'),
        content: const Text('退出后将以游客身份继续浏览，收藏需要重新登录才能查看。'),
        actions: [
          TextButton(onPressed: () => Navigator.of(dialogContext).pop(false), child: const Text('取消')),
          FilledButton(onPressed: () => Navigator.of(dialogContext).pop(true), child: const Text('退出')),
        ],
      ),
    );
    if (confirmed == true) {
      await widget.session.logout();
    }
  }

  Future<void> _showAvatarSheet(AppSettings settings, String fallbackInitial) async {
    if (_avatarBusy) return;
    final p = context.palette;
    final hasAvatar = settings.avatarPath != null && settings.avatarPath!.isNotEmpty;
    final action = await showModalBottomSheet<String>(
      context: context,
      builder: (sheetContext) => SafeArea(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 18, 20, 8),
              child: Row(
                children: [
                  UserAvatar(radius: 22, path: settings.avatarPath, fallbackText: fallbackInitial),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          '用户头像',
                          style: TextStyle(
                            fontSize: 16,
                            fontWeight: FontWeight.w600,
                            color: p.textPrimary,
                          ),
                        ),
                        const SizedBox(height: 2),
                        Text(
                          '选择一张图片作为本机头像',
                          style: TextStyle(fontSize: 12, color: p.textMuted),
                        ),
                      ],
                    ),
                  ),
                ],
              ),
            ),
            ListTile(
              leading: Icon(Icons.photo_library_outlined, color: p.accent),
              title: const Text('从相册选择头像'),
              onTap: () => Navigator.of(sheetContext).pop('pick'),
            ),
            if (hasAvatar)
              ListTile(
                leading: Icon(Icons.delete_outline_rounded, color: p.danger),
                title: Text('移除头像', style: TextStyle(color: p.danger)),
                onTap: () => Navigator.of(sheetContext).pop('remove'),
              ),
            const SizedBox(height: 8),
          ],
        ),
      ),
    );
    if (!mounted || action == null) return;
    if (action == 'pick') {
      await _pickAvatar(settings);
    } else if (action == 'remove') {
      await _removeAvatar(settings);
    }
  }

  Future<void> _pickAvatar(AppSettings settings) async {
    if (_avatarBusy) return;
    setState(() => _avatarBusy = true);
    try {
      final path = await NativeBridge.pickImage(maxSize: 1024);
      if (!mounted || path == null) return;
      final old = settings.avatarPath;
      await settings.setAvatarPath(path);
      if (old != null && old != path) {
        try {
          await NativeBridge.deleteStoredFile(old);
        } catch (_) {
          // 旧头像清理失败不影响当前头像
        }
      }
      if (!mounted) return;
      showAppMessage(context, '头像已更新');
    } on PlatformException catch (e) {
      if (!mounted) return;
      showAppMessage(context, e.message ?? '选择头像失败');
    } catch (_) {
      if (!mounted) return;
      showAppMessage(context, '选择头像失败，请重试');
    } finally {
      if (mounted) setState(() => _avatarBusy = false);
    }
  }

  Future<void> _removeAvatar(AppSettings settings) async {
    final old = settings.avatarPath;
    await settings.setAvatarPath(null);
    if (old != null && old.isNotEmpty) {
      try {
        await NativeBridge.deleteStoredFile(old);
      } catch (_) {
        // 忽略清理失败
      }
    }
    if (!mounted) return;
    showAppMessage(context, '已恢复默认头像');
  }

  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    final settings = SettingsScope.of(context);
    return Scaffold(
      appBar: AppBar(
        title: const Text('我的'),
        actions: [
          IconButton(
            tooltip: '设置',
            onPressed: _openSettings,
            icon: const Icon(Icons.settings_outlined, size: 24),
          ),
          const SizedBox(width: 6),
        ],
      ),
      body: ListenableBuilder(
        listenable: widget.session,
        builder: (context, _) {
          final session = widget.session;
          final me = session.me;
          final loggedIn = session.isLoggedIn;
          final displayName = loggedIn ? (me?.displayName ?? '用户') : '游客模式';
          final fallbackInitial = loggedIn
              ? (displayName.isNotEmpty ? displayName.characters.first : 'W')
              : '游';
          return ListView(
            padding: EdgeInsets.fromLTRB(16, 10, 16, 30 + bottomDockInset(context)),
            children: [
              Container(
                padding: const EdgeInsets.all(16),
                decoration: BoxDecoration(
                  borderRadius: BorderRadius.circular(22),
                  gradient: LinearGradient(
                    begin: Alignment.topLeft,
                    end: Alignment.bottomRight,
                    colors: [
                      p.accent.withValues(alpha: 0.2),
                      p.surface,
                    ],
                  ),
                  border: Border.all(color: p.border),
                ),
                child: Row(
                  children: [
                    Semantics(
                      button: true,
                      label: '更换头像',
                      child: GestureDetector(
                        onTap: _avatarBusy ? null : () => _showAvatarSheet(settings, fallbackInitial),
                        child: Stack(
                          clipBehavior: Clip.none,
                          children: [
                            UserAvatar(
                              radius: 34,
                              path: settings.avatarPath,
                              fallbackText: fallbackInitial,
                            ),
                            Positioned(
                              right: -2,
                              bottom: -2,
                              child: Container(
                                width: 26,
                                height: 26,
                                decoration: BoxDecoration(
                                  color: p.accent,
                                  shape: BoxShape.circle,
                                  border: Border.all(color: p.surface, width: 2),
                                ),
                                child: _avatarBusy
                                    ? Padding(
                                        padding: const EdgeInsets.all(5),
                                        child: CircularProgressIndicator(
                                          strokeWidth: 2,
                                          color: p.onAccent,
                                        ),
                                      )
                                    : Icon(Icons.camera_alt_rounded, size: 13, color: p.onAccent),
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),
                    const SizedBox(width: 14),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            displayName,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: TextStyle(
                              fontSize: 17.5,
                              fontWeight: FontWeight.w700,
                              color: p.textPrimary,
                            ),
                          ),
                          const SizedBox(height: 4),
                          Text(
                            loggedIn
                                ? [me?.email, me?.phone].whereType<String>().where((e) => e.isNotEmpty).join(' · ')
                                : '可浏览与下载，登录后可收藏并跨端同步',
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: TextStyle(color: p.textMuted, fontSize: 12.5),
                          ),
                          const SizedBox(height: 8),
                          Container(
                            padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
                            decoration: BoxDecoration(
                              color: p.accent.withValues(alpha: 0.14),
                              borderRadius: BorderRadius.circular(20),
                            ),
                            child: Text(
                              loggedIn ? (me?.role == 'admin' ? '管理员' : '已登录') : '游客',
                              style: TextStyle(color: p.accent, fontSize: 11.5, fontWeight: FontWeight.w600),
                            ),
                          ),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 12),
              if (!loggedIn)
                FilledButton.icon(
                  onPressed: _openLogin,
                  icon: const Icon(Icons.login_rounded, size: 18),
                  label: const Text('登录 / 注册'),
                )
              else
                OutlinedButton.icon(
                  onPressed: _confirmLogout,
                  icon: const Icon(Icons.logout_rounded, size: 18),
                  label: const Text('退出登录'),
                ),
              const SizedBox(height: 14),
              _SettingsEntry(
                icon: Icons.cloud_upload_outlined,
                title: '上传共享 / 我的投稿',
                subtitle: '选图投稿、审核状态与撤回',
                onTap: _openSubmissions,
              ),
              const SizedBox(height: 10),
              _SettingsEntry(onTap: _openSettings),
              const SizedBox(height: 20),
              _SectionLabel('下载与额度'),
              _InfoCard(
                children: [
                  const _InfoRow(
                    icon: Icons.download_rounded,
                    title: '首版仅提供 1080p 下载',
                    subtitle: '保存到相册会保留图片原始清晰度',
                  ),
                  const Divider(height: 1),
                  _InfoRow(
                    icon: Icons.favorite_border_rounded,
                    title: '我的收藏',
                    subtitle: loggedIn ? '已收藏 ${session.favoriteIds.length} 张' : '登录后可用',
                  ),
                  const Divider(height: 1),
                  const _InfoRow(
                    icon: Icons.speed_rounded,
                    title: '每日下载额度',
                    subtitle: '游客 3 张 / 日，注册用户 10 张 / 日；服务端配额扣减与下载日志将在后续版本接入',
                  ),
                ],
              ),
              const SizedBox(height: 20),
              _SectionLabel('关于'),
              _InfoCard(
                children: [
                  const _InfoRow(
                    icon: Icons.verified_outlined,
                    title: '内容来源',
                    subtitle: '仅收录 CC0 / 公有领域、自有 AI 生成与已授权素材；要求署名的图片会在详情页提示',
                  ),
                  const Divider(height: 1),
                  const _InfoRow(
                    icon: Icons.info_outline_rounded,
                    title: '版本',
                    subtitle: 'Wallora ${AppConfig.appVersion}（Android MVP）',
                  ),
                  const Divider(height: 1),
                  _InfoRow(
                    icon: Icons.dns_outlined,
                    title: '当前服务端',
                    subtitle: settings.apiBaseUrl,
                  ),
                ],
              ),
            ],
          );
        },
      ),
    );
  }
}

class _SettingsEntry extends StatelessWidget {
  const _SettingsEntry({
    required this.onTap,
    this.icon = Icons.settings_rounded,
    this.title = '设置',
    this.subtitle = '主题模式 · 背景图 · 悬浮导航 · 缓存',
  });

  final VoidCallback onTap;
  final IconData icon;
  final String title;
  final String subtitle;

  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    return Material(
      color: p.surface,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(16),
        side: BorderSide(color: p.border),
      ),
      clipBehavior: Clip.antiAlias,
      child: InkWell(
        onTap: onTap,
        child: Padding(
          padding: const EdgeInsets.fromLTRB(14, 12, 10, 12),
          child: Row(
            children: [
              Container(
                width: 36,
                height: 36,
                decoration: BoxDecoration(
                  color: p.accent.withValues(alpha: 0.14),
                  borderRadius: BorderRadius.circular(11),
                ),
                child: Icon(icon, color: p.accent, size: 19),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      title,
                      style: TextStyle(fontSize: 14.5, fontWeight: FontWeight.w600, color: p.textPrimary),
                    ),
                    const SizedBox(height: 3),
                    Text(
                      subtitle,
                      style: TextStyle(fontSize: 12, color: p.textMuted),
                    ),
                  ],
                ),
              ),
              Icon(Icons.chevron_right_rounded, color: p.textMuted),
            ],
          ),
        ),
      ),
    );
  }
}

class _SectionLabel extends StatelessWidget {
  const _SectionLabel(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    return Padding(
      padding: const EdgeInsets.fromLTRB(4, 0, 4, 8),
      child: Text(
        text,
        style: TextStyle(fontSize: 13, fontWeight: FontWeight.w600, color: p.textSecondary),
      ),
    );
  }
}

class _InfoCard extends StatelessWidget {
  const _InfoCard({required this.children});

  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    return Container(
      decoration: BoxDecoration(
        color: p.surface,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: p.border),
      ),
      child: Column(children: children),
    );
  }
}

class _InfoRow extends StatelessWidget {
  const _InfoRow({required this.icon, required this.title, required this.subtitle});

  final IconData icon;
  final String title;
  final String subtitle;

  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Padding(
            padding: const EdgeInsets.only(top: 1),
            child: Icon(icon, size: 19, color: p.accent),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(title, style: TextStyle(fontSize: 14, color: p.textPrimary)),
                const SizedBox(height: 3),
                Text(subtitle, style: TextStyle(fontSize: 12, color: p.textMuted, height: 1.45)),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
