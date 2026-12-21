import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:wallora_mobile/core/settings/app_settings.dart';
import 'package:wallora_mobile/shared/formatters.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  group('formatBytes', () {
    test('按 1024 进位并保留合适小数位', () {
      expect(formatBytes(0), '0 B');
      expect(formatBytes(-5), '0 B');
      expect(formatBytes(512), '512 B');
      expect(formatBytes(1024), '1.00 KB');
      expect(formatBytes(1536), '1.50 KB');
      expect(formatBytes(12 * 1024 * 1024), '12.0 MB');
      expect(formatBytes(3 * 1024 * 1024 * 1024), '3.00 GB');
    });
  });

  group('effectiveBrightness', () {
    test('默认背景沿用主题模式', () async {
      SharedPreferences.setMockInitialValues({});
      final settings = AppSettings();
      await settings.load();
      expect(effectiveBrightness(settings, Brightness.light), Brightness.dark);
      await settings.setThemeMode(ThemeMode.system);
      expect(effectiveBrightness(settings, Brightness.light), Brightness.light);
      await settings.setThemeMode(ThemeMode.light);
      expect(effectiveBrightness(settings, Brightness.dark), Brightness.light);
    });

    test('纯色与渐变按背景明暗自动适配', () async {
      SharedPreferences.setMockInitialValues({});
      final settings = AppSettings();
      await settings.load();
      await settings.setSolidColor(const Color(0xFFF4F6FA).toARGB32());
      expect(settings.backgroundStyle, BackgroundStyle.solid);
      expect(effectiveBrightness(settings, Brightness.dark), Brightness.light);
      await settings.setSolidColor(const Color(0xFF070A10).toARGB32());
      expect(effectiveBrightness(settings, Brightness.light), Brightness.dark);
      await settings.setGradientIndex(6);
      expect(settings.backgroundStyle, BackgroundStyle.gradient);
      expect(effectiveBrightness(settings, Brightness.dark), Brightness.light);
      await settings.setGradientIndex(0);
      expect(effectiveBrightness(settings, Brightness.light), Brightness.dark);
    });
  });

  group('AppSettings', () {
    test('背景图、旋转、悬浮导航与头像可持久化', () async {
      SharedPreferences.setMockInitialValues({});
      final settings = AppSettings();
      await settings.load();
      expect(settings.floatingNav, isTrue);
      expect(settings.hasCustomBackground, isFalse);
      expect(settings.hasBackgroundImage, isFalse);

      await settings.setBackgroundImage('/tmp/bg.jpg');
      expect(settings.backgroundStyle, BackgroundStyle.image);
      expect(settings.hasBackgroundImage, isTrue);
      expect(settings.hasCustomBackground, isTrue);
      await settings.rotateBackground();
      await settings.rotateBackground();
      expect(settings.backgroundQuarterTurns, 2);
      await settings.rotateBackground();
      await settings.rotateBackground();
      expect(settings.backgroundQuarterTurns, 0);
      await settings.setBackgroundBlur(12);
      await settings.setBackgroundDim(0.6);
      await settings.setAvatarPath('/tmp/avatar.jpg');
      await settings.setFloatingNav(false);

      final reloaded = AppSettings();
      await reloaded.load();
      expect(reloaded.backgroundStyle, BackgroundStyle.image);
      expect(reloaded.backgroundImagePath, '/tmp/bg.jpg');
      expect(reloaded.backgroundBlur, 12);
      expect(reloaded.backgroundDim, 0.6);
      expect(reloaded.avatarPath, '/tmp/avatar.jpg');
      expect(reloaded.floatingNav, isFalse);

      await reloaded.clearBackgroundImage();
      expect(reloaded.hasBackgroundImage, isFalse);
      expect(reloaded.backgroundStyle, BackgroundStyle.none);
      expect(reloaded.avatarPath, '/tmp/avatar.jpg');
    });
  });
}
