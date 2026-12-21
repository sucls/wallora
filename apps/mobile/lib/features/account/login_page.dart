import 'package:material_ui/material_ui.dart';

import '../../app/theme.dart';
import '../../core/network/api_exception.dart';
import '../../core/session.dart';

/// 登录 / 注册页：成功后 `pop(true)`，调用方自行刷新状态。
class LoginPage extends StatefulWidget {
  const LoginPage({super.key, required this.session});

  final Session session;

  @override
  State<LoginPage> createState() => _LoginPageState();
}

class _LoginPageState extends State<LoginPage> with SingleTickerProviderStateMixin {
  late final TabController _tabController = TabController(length: 2, vsync: this);

  final _loginFormKey = GlobalKey<FormState>();
  final _registerFormKey = GlobalKey<FormState>();

  final _accountCtrl = TextEditingController();
  final _loginPasswordCtrl = TextEditingController();

  final _emailCtrl = TextEditingController();
  final _phoneCtrl = TextEditingController();
  final _nicknameCtrl = TextEditingController();
  final _registerPasswordCtrl = TextEditingController();

  bool _busy = false;
  bool _obscureLogin = true;
  bool _obscureRegister = true;
  String? _error;

  @override
  void dispose() {
    _tabController.dispose();
    _accountCtrl.dispose();
    _loginPasswordCtrl.dispose();
    _emailCtrl.dispose();
    _phoneCtrl.dispose();
    _nicknameCtrl.dispose();
    _registerPasswordCtrl.dispose();
    super.dispose();
  }

  Future<void> _submitLogin() async {
    if (_busy || !(_loginFormKey.currentState?.validate() ?? false)) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await widget.session.login(_accountCtrl.text.trim(), _loginPasswordCtrl.text);
      if (!mounted) return;
      Navigator.of(context).pop(true);
    } catch (e) {
      if (!mounted) return;
      setState(() => _error = friendlyErrorMessage(e));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _submitRegister() async {
    if (_busy) return;
    final email = _emailCtrl.text.trim();
    final phone = _phoneCtrl.text.trim();
    if (email.isEmpty && phone.isEmpty) {
      setState(() => _error = '邮箱和手机号至少填写一项');
      return;
    }
    if (!(_registerFormKey.currentState?.validate() ?? false)) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await widget.session.register(
        email: email,
        phone: phone,
        password: _registerPasswordCtrl.text,
        nickname: _nicknameCtrl.text.trim(),
      );
      if (!mounted) return;
      Navigator.of(context).pop(true);
    } catch (e) {
      if (!mounted) return;
      setState(() => _error = friendlyErrorMessage(e));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    return Scaffold(
      appBar: AppBar(title: const Text('登录 / 注册')),
      body: SafeArea(
        child: SingleChildScrollView(
          padding: const EdgeInsets.fromLTRB(20, 12, 20, 32),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(
                '登录后可以收藏壁纸，并在手机与网页端同步。',
                style: TextStyle(color: p.textSecondary, height: 1.5),
              ),
              const SizedBox(height: 16),
              Container(
                decoration: BoxDecoration(
                  color: p.surface,
                  borderRadius: BorderRadius.circular(16),
                  border: Border.all(color: p.border),
                ),
                child: Column(
                  children: [
                    TabBar(
                      controller: _tabController,
                      onTap: (_) => setState(() => _error = null),
                      labelColor: p.accent,
                      unselectedLabelColor: p.textMuted,
                      indicatorColor: p.accent,
                      dividerColor: p.border,
                      tabs: const [Tab(text: '登录'), Tab(text: '注册')],
                    ),
                    SizedBox(
                      height: 330,
                      child: TabBarView(
                        controller: _tabController,
                        children: [_buildLoginForm(), _buildRegisterForm()],
                      ),
                    ),
                  ],
                ),
              ),
              if (_error != null) ...[
                const SizedBox(height: 14),
                Text(
                  _error!,
                  textAlign: TextAlign.center,
                  style: TextStyle(color: p.danger, fontSize: 13),
                ),
              ],
            ],
          ),
        ),
      ),
    );
  }

  Widget _buildLoginForm() {
    return Form(
      key: _loginFormKey,
      child: ListView(
        padding: const EdgeInsets.fromLTRB(16, 18, 16, 18),
        children: [
          TextFormField(
            controller: _accountCtrl,
            keyboardType: TextInputType.emailAddress,
            textInputAction: TextInputAction.next,
            decoration: const InputDecoration(labelText: '邮箱或手机号', prefixIcon: Icon(Icons.person_outline)),
            validator: (v) => (v == null || v.trim().isEmpty) ? '请输入邮箱或手机号' : null,
          ),
          const SizedBox(height: 14),
          TextFormField(
            controller: _loginPasswordCtrl,
            obscureText: _obscureLogin,
            textInputAction: TextInputAction.done,
            onFieldSubmitted: (_) => _submitLogin(),
            decoration: InputDecoration(
              labelText: '密码',
              prefixIcon: const Icon(Icons.lock_outline),
              suffixIcon: IconButton(
                icon: Icon(_obscureLogin ? Icons.visibility_off_outlined : Icons.visibility_outlined),
                onPressed: () => setState(() => _obscureLogin = !_obscureLogin),
              ),
            ),
            validator: (v) => (v == null || v.isEmpty) ? '请输入密码' : null,
          ),
          const SizedBox(height: 22),
          FilledButton(
            onPressed: _busy ? null : _submitLogin,
            child: _busy
                ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2))
                : const Text('登录'),
          ),
        ],
      ),
    );
  }

  Widget _buildRegisterForm() {
    return Form(
      key: _registerFormKey,
      child: ListView(
        padding: const EdgeInsets.fromLTRB(16, 18, 16, 18),
        children: [
          TextFormField(
            controller: _emailCtrl,
            keyboardType: TextInputType.emailAddress,
            textInputAction: TextInputAction.next,
            decoration: const InputDecoration(labelText: '邮箱（与手机号至少填一项）', prefixIcon: Icon(Icons.mail_outline)),
          ),
          const SizedBox(height: 12),
          TextFormField(
            controller: _phoneCtrl,
            keyboardType: TextInputType.phone,
            textInputAction: TextInputAction.next,
            decoration: const InputDecoration(labelText: '手机号', prefixIcon: Icon(Icons.phone_iphone)),
          ),
          const SizedBox(height: 12),
          TextFormField(
            controller: _nicknameCtrl,
            textInputAction: TextInputAction.next,
            decoration: const InputDecoration(labelText: '昵称（可选）', prefixIcon: Icon(Icons.badge_outlined)),
          ),
          const SizedBox(height: 12),
          TextFormField(
            controller: _registerPasswordCtrl,
            obscureText: _obscureRegister,
            textInputAction: TextInputAction.done,
            onFieldSubmitted: (_) => _submitRegister(),
            decoration: InputDecoration(
              labelText: '密码（8–64 位）',
              prefixIcon: const Icon(Icons.lock_outline),
              suffixIcon: IconButton(
                icon: Icon(_obscureRegister ? Icons.visibility_off_outlined : Icons.visibility_outlined),
                onPressed: () => setState(() => _obscureRegister = !_obscureRegister),
              ),
            ),
            validator: (v) {
              if (v == null || v.length < 8) return '密码至少 8 位';
              if (v.length > 64) return '密码最多 64 位';
              return null;
            },
          ),
          const SizedBox(height: 18),
          FilledButton(
            onPressed: _busy ? null : _submitRegister,
            child: _busy
                ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2))
                : const Text('注册并登录'),
          ),
        ],
      ),
    );
  }
}
