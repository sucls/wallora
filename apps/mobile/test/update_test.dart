import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:wallora_mobile/core/config/update_config.dart';
import 'package:wallora_mobile/core/models/app_update_info.dart';
import 'package:wallora_mobile/core/models/models.dart';
import 'package:wallora_mobile/core/settings/app_settings.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  group('更新清单地址推导', () {
    test('跟随配置的服务端地址，保留端口与路径前缀', () {
      expect(
        updateManifestUri('http://192.168.0.100:17080').toString(),
        'http://192.168.0.100:17080/wallora-update/latest.json',
      );
      expect(
        updateManifestUri('http://192.168.0.100:17080/').toString(),
        'http://192.168.0.100:17080/wallora-update/latest.json',
      );
      expect(
        updateManifestUri('http://192.168.0.100/wallora').toString(),
        'http://192.168.0.100/wallora/wallora-update/latest.json',
      );
      expect(
        updateManifestUri('http://192.168.0.100/wallora/').toString(),
        'http://192.168.0.100/wallora/wallora-update/latest.json',
      );
      expect(
        updateManifestUri('https://wallora.example.com:8443').toString(),
        'https://wallora.example.com:8443/wallora-update/latest.json',
      );
    });

    test('APK 地址同样跟随服务端地址前缀解析', () {
      expect(
        resolveApiUrl(
          'http://192.168.0.100/wallora',
          '/wallora-update/wallora-android.apk',
        ),
        'http://192.168.0.100/wallora/wallora-update/wallora-android.apk',
      );
      expect(
        resolveApiUrl(
          'http://192.168.0.100:17080',
          '/wallora-update/wallora-android.apk',
        ),
        'http://192.168.0.100:17080/wallora-update/wallora-android.apk',
      );
      expect(
        resolveApiUrl(
          'http://192.168.0.100/wallora',
          'https://cdn.example.com/wallora.apk',
        ),
        'https://cdn.example.com/wallora.apk',
      );
    });
  });

  group('AppUpdateInfo', () {
    test('解析清单并比较版本号', () {
      final info = AppUpdateInfo.fromJson({
        'versionName': ' 0.1.2 ',
        'versionCode': 3,
        'apkUrl': '/wallora-update/wallora-android.apk',
        'size': 190000000,
        'notes': '修复与优化',
        'sha256': 'abc',
      });
      expect(info.versionName, '0.1.2');
      expect(info.versionCode, 3);
      expect(info.isNewerThan(2), isTrue);
      expect(info.isNewerThan(3), isFalse);
      expect(info.isNewerThan(4), isFalse);
      expect(info.notes, '修复与优化');
    });

    test('缺 apkUrl 或 versionCode 非法时抛 FormatException', () {
      expect(() => AppUpdateInfo.fromJson({'versionCode': 2}), throwsFormatException);
      expect(
        () => AppUpdateInfo.fromJson({'versionCode': 0, 'apkUrl': '/a.apk'}),
        throwsFormatException,
      );
    });
  });

  group('运行时服务端地址', () {
    test('去除末尾斜杠并持久化', () async {
      SharedPreferences.setMockInitialValues({});
      final settings = AppSettings();
      await settings.load();
      await settings.setApiBaseUrl('  http://192.168.0.100/wallora///  ');
      expect(settings.apiBaseUrl, 'http://192.168.0.100/wallora');

      final reloaded = AppSettings();
      await reloaded.load();
      expect(reloaded.apiBaseUrl, 'http://192.168.0.100/wallora');
    });
  });
}
