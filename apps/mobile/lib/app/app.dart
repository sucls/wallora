import 'dart:async';

import 'package:material_ui/material_ui.dart';

import '../core/config/app_config.dart';
import '../core/network/api_client.dart';
import '../core/network/image_disk_cache.dart';
import '../core/network/wallora_api.dart';
import '../core/session.dart';
import '../core/settings/app_settings.dart';
import '../core/storage/token_store.dart';
import 'background.dart';
import 'root_shell.dart';
import 'theme.dart';

class WalloraApp extends StatefulWidget {
  const WalloraApp({super.key});

  @override
  State<WalloraApp> createState() => _WalloraAppState();
}

class _WalloraAppState extends State<WalloraApp> with WidgetsBindingObserver {
  late final TokenStorage _storage;
  late final ApiClient _client;
  late final Session _session;
  late final AppSettings _settings;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _storage = SecureTokenStorage();
    _client = ApiClient(baseUrl: AppConfig.apiBaseUrl, storage: _storage);
    _session = Session(storage: _storage, api: WalloraApi(_client));
    _settings = AppSettings();
    _session.bootstrap();
    _settings.load();
    // 启动时异步裁剪超限的磁盘图片缓存，不阻塞首帧
    unawaited(ImageDiskCache.instance.pruneIfNeeded());
  }

  @override
  void didChangePlatformBrightness() {
    // 「跟随系统」模式下系统明暗切换时刷新主题。
    if (mounted) setState(() {});
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _session.dispose();
    _settings.dispose();
    _client.close();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return SessionScope(
      session: _session,
      child: SettingsScope(
        settings: _settings,
        child: ListenableBuilder(
          listenable: _settings,
          builder: (context, _) {
            _client.baseUrl = _settings.apiBaseUrl;
            final platformBrightness = WidgetsBinding.instance.platformDispatcher.platformBrightness;
            final dark = effectiveBrightness(_settings, platformBrightness) == Brightness.dark;
            final customBackground = _settings.hasCustomBackground;
            final theme = WalloraTheme.build(
              brightness: dark ? Brightness.dark : Brightness.light,
              customBackground: customBackground,
            );
            return MaterialApp(
              title: 'Wallora',
              debugShowCheckedModeBanner: false,
              theme: theme,
              darkTheme: theme,
              themeMode: ThemeMode.light,
              builder: (context, child) => AppBackground(
                settings: _settings,
                child: child ?? const SizedBox.shrink(),
              ),
              home: const _RootGate(),
            );
          },
        ),
      ),
    );
  }
}

class _RootGate extends StatelessWidget {
  const _RootGate();

  @override
  Widget build(BuildContext context) {
    final session = SessionScope.of(context);
    if (session.isLoading) {
      return const _SplashScreen();
    }
    return RootShell(session: session);
  }
}

class _SplashScreen extends StatelessWidget {
  const _SplashScreen();

  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    return Scaffold(
      backgroundColor: Colors.transparent,
      body: Center(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Text(
              'Wallora',
              style: TextStyle(fontSize: 30, fontWeight: FontWeight.w700, letterSpacing: 4, color: p.textPrimary),
            ),
            const SizedBox(height: 8),
            Text('精美图片', style: TextStyle(fontSize: 12.5, color: p.textMuted)),
            const SizedBox(height: 28),
            const SizedBox(width: 22, height: 22, child: CircularProgressIndicator(strokeWidth: 2)),
          ],
        ),
      ),
    );
  }
}
