/// 服务端发布的最新安卓安装包信息（静态清单 `/wallora-update/latest.json`）。
class AppUpdateInfo {
  const AppUpdateInfo({
    required this.versionName,
    required this.versionCode,
    required this.apkUrl,
    required this.size,
    required this.notes,
    this.sha256,
  });

  final String versionName;
  final int versionCode;
  final String apkUrl;
  final int size;
  final String notes;
  final String? sha256;

  bool isNewerThan(int currentVersionCode) => versionCode > currentVersionCode;

  factory AppUpdateInfo.fromJson(Map<String, dynamic> json) {
    final apkUrl = (json['apkUrl'] as String?)?.trim() ?? '';
    if (apkUrl.isEmpty) {
      throw const FormatException('更新清单缺少 apkUrl');
    }
    final rawCode = json['versionCode'];
    final versionCode = rawCode is int ? rawCode : int.tryParse('$rawCode') ?? 0;
    if (versionCode <= 0) {
      throw const FormatException('更新清单 versionCode 无效');
    }
    return AppUpdateInfo(
      versionName: (json['versionName'] as String?)?.trim().isNotEmpty == true
          ? (json['versionName'] as String).trim()
          : '$versionCode',
      versionCode: versionCode,
      apkUrl: apkUrl,
      size: json['size'] is int ? json['size'] as int : int.tryParse('${json['size']}') ?? 0,
      notes: (json['notes'] as String?)?.trim() ?? '',
      sha256: (json['sha256'] as String?)?.trim(),
    );
  }
}
