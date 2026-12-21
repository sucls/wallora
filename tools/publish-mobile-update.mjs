#!/usr/bin/env node
/**
 * 发布安卓端更新包：把 APK 复制到静态分发目录，并生成 latest.json 版本清单。
 *
 * 用法：
 *   node tools/publish-mobile-update.mjs \
 *     --out "D:/devtools/nginx-1.13.6/html/wallora-update" \
 *     --notes "修复若干问题并优化体验"
 *
 * 参数：
 *   --apk     APK 路径（默认 apps/mobile/build/app/outputs/flutter-apk/app-debug.apk）
 *   --out     分发目录（默认 WALLORA_UPDATE_DIR 或 data/app-dist）
 *   --notes   更新说明，纯文本
 *   --version 覆盖版本号（x.y.z+code，默认读取 apps/mobile/pubspec.yaml）
 *   --apk-url 清单中的安装包地址（默认 /wallora-update/wallora-android.apk）
 */
import { createHash } from 'node:crypto';
import { copyFileSync, existsSync, mkdirSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');

function parseArgs(argv) {
  const map = {};
  for (let i = 0; i < argv.length; i += 1) {
    const arg = argv[i];
    if (!arg.startsWith('--')) continue;
    const eq = arg.indexOf('=');
    if (eq > 0) {
      map[arg.slice(2, eq)] = arg.slice(eq + 1);
    } else {
      const next = argv[i + 1];
      if (next === undefined || next.startsWith('--')) {
        map[arg.slice(2)] = 'true';
      } else {
        map[arg.slice(2)] = next;
        i += 1;
      }
    }
  }
  return map;
}

function parseVersion(raw) {
  const text = raw.trim();
  const plus = text.lastIndexOf('+');
  if (plus <= 0 || plus === text.length - 1) {
    throw new Error('版本号格式应为 x.y.z+versionCode，实际：' + raw);
  }
  const versionName = text.slice(0, plus);
  const codeText = text.slice(plus + 1);
  const parts = versionName.split('.');
  const allDigits = parts.length > 0 && parts.every((part) => /^[0-9]+$/.test(part));
  if (!allDigits || !/^[0-9]+$/.test(codeText)) {
    throw new Error('版本号格式应为 x.y.z+versionCode，实际：' + raw);
  }
  return { versionName, versionCode: Number(codeText) };
}

const args = parseArgs(process.argv.slice(2));
if (args.help) {
  console.log('用法：node tools/publish-mobile-update.mjs [--apk 路径] [--out 目录] [--notes 更新说明] [--version x.y.z+n] [--apk-url 地址]');
  process.exit(0);
}

const apkPath = resolve(root, args.apk || 'apps/mobile/build/app/outputs/flutter-apk/app-debug.apk');
if (!existsSync(apkPath)) {
  throw new Error(`找不到 APK：${apkPath}，请先运行 flutter build apk`);
}

const pubspecPath = join(root, 'apps/mobile/pubspec.yaml');
const pubspec = readFileSync(pubspecPath, 'utf8');
const pubspecVersion = pubspec.split(/\r?\n/).map((line) => line.trim()).find((line) => line.startsWith('version:'))?.slice('version:'.length).trim();
const version = parseVersion(args.version || pubspecVersion || '');

const outDir = resolve(root, args.out || process.env.WALLORA_UPDATE_DIR || 'data/app-dist');
mkdirSync(outDir, { recursive: true });
const outApk = join(outDir, 'wallora-android.apk');
copyFileSync(apkPath, outApk);

const bytes = readFileSync(outApk);
const sha256 = createHash('sha256').update(bytes).digest('hex');
const manifest = {
  platform: 'android',
  versionName: version.versionName,
  versionCode: version.versionCode,
  apkUrl: args['apk-url'] || '/wallora-update/wallora-android.apk',
  size: statSync(outApk).size,
  sha256,
  notes: args.notes && args.notes !== 'true' ? args.notes : '',
  publishedAt: new Date().toISOString(),
};
writeFileSync(join(outDir, 'latest.json'), `${JSON.stringify(manifest, null, 2)}\n`, 'utf8');

console.log(`已发布安卓更新：${version.versionName} (${version.versionCode})`);
console.log(`APK：${outApk}（${(manifest.size / 1024 / 1024).toFixed(1)} MB）`);
console.log(`清单：${join(outDir, 'latest.json')}`);
console.log(`SHA-256：${sha256}`);
