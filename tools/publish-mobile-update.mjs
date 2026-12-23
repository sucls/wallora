#!/usr/bin/env node
/**
 * 安卓 APK 一键构建与后台发布（唯一发布入口，不再写 nginx 静态目录）。
 *
 * 1) 在项目根目录执行：
 *      node tools/publish-mobile-update.mjs --build --notes "本次更新说明"
 *    脚本会自动递增 apps/mobile/pubspec.yaml 的 version（versionName 的补丁号 +1、versionCode +1）
 *    并写回文件，保证 APK 内部版本与后台发布版本一致；无需再手工改 pubspec.yaml。
 *    已有 APK 时省略 --build；release 包加 --release，或 --apk <路径> 指定。
 *
 * 脚本自动：
 *   - 查询后台当前最大 versionCode，按 --bump=patch（默认）/ build / none 或 --version x.y.z+code 计算新版本；
 *   - --build 时执行 flutter build apk --debug（--release 为 release），若配置了 WALLORA_API_BASE 会注入 --dart-define；
 *   - 选取最新 APK（--release 优先 app-release.apk）；
 *   - 从 pubspec.yaml 读取 version（x.y.z+code，可用 --version 覆盖）；
 *   - 提交到后台「应用发布」接口（默认 http://127.0.0.1:17080，可用 --api / WALLORA_UPDATE_API 覆盖）；
 *   - 鉴权推荐使用管理端「系统管理 → 访问凭证」生成的应用发布凭证（releases:manage，wlr_pat_ 开头），
 *     通过 --token 或 .env / 环境变量 WALLORA_ADMIN_TOKEN 传入；也仍支持 --email --password /
 *     WALLORA_ADMIN_EMAIL + WALLORA_ADMIN_PASSWORD 自动登录换取临时 JWT。
 *
 * 发布成功后，清单与安装包均由后端动态提供：
 *   - {服务端地址}/wallora-update/latest.json
 *   - {服务端地址}/wallora-update/wallora-android.apk
 * nginx 仅作反向代理，不再托管 APK 静态目录。
 */
import { spawnSync } from "node:child_process";
import { existsSync, readFileSync, readdirSync, statSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const root = resolve(dirname(fileURLToPath(import.meta.url)), "..");

function loadDotEnv() {
  const envPath = join(root, ".env");
  if (!existsSync(envPath)) return;
  for (const line of readFileSync(envPath, "utf8").split(/\r?\n/)) {
    const trimmed = line.trim();
    if (!trimmed || trimmed.startsWith("#")) continue;
    const eq = trimmed.indexOf("=");
    if (eq <= 0) continue;
    const key = trimmed
      .slice(0, eq)
      .trim()
      .replace(/^export\s+/, "");
    let value = trimmed.slice(eq + 1).trim();
    if (
      (value.startsWith('"') && value.endsWith('"')) ||
      (value.startsWith("'") && value.endsWith("'"))
    ) {
      value = value.slice(1, -1);
    }
    if (!(key in process.env)) process.env[key] = value;
  }
}

function parseArgs(argv) {
  const map = {};
  for (let i = 0; i < argv.length; i += 1) {
    const arg = argv[i];
    if (!arg.startsWith("--")) continue;
    const eq = arg.indexOf("=");
    if (eq > 0) {
      map[arg.slice(2, eq)] = arg.slice(eq + 1);
    } else {
      const next = argv[i + 1];
      if (next === undefined || next.startsWith("--")) {
        map[arg.slice(2)] = "true";
      } else {
        map[arg.slice(2)] = next;
        i += 1;
      }
    }
  }
  return map;
}

function parseVersion(raw) {
  const text = String(raw || "").trim();
  const plus = text.lastIndexOf("+");
  if (plus <= 0 || plus === text.length - 1) {
    throw new Error("版本号格式应为 x.y.z+versionCode，实际：" + raw);
  }
  const versionName = text.slice(0, plus);
  const codeText = text.slice(plus + 1);
  const parts = versionName.split(".");
  const allDigits =
    parts.length > 0 && parts.every((part) => /^[0-9]+$/.test(part));
  if (!allDigits || !/^[0-9]+$/.test(codeText)) {
    throw new Error("版本号格式应为 x.y.z+versionCode，实际：" + raw);
  }
  return { versionName, versionCode: Number(codeText) };
}

function flag(value, envValue) {
  return value && value !== "true" ? String(value) : envValue || "";
}

loadDotEnv();
const args = parseArgs(process.argv.slice(2));
if (args.help) {
  console.log(
    "用法：node tools/publish-mobile-update.mjs [--build] [--release] [--bump patch|build|none] [--version x.y.z+code] [--notes 更新说明] [--api 后端基址] [--token 令牌 | --email 邮箱 --password 密码] [--apk APK路径] [--dry-run]",
  );
  process.exit(0);
}

const dryRun = args["dry-run"] === "true";
const channel = String(
  args.channel && args.channel !== "true" ? args.channel : "default",
);
const apiBase = String(
  flag(args.api, process.env.WALLORA_UPDATE_API || "http://127.0.0.1:17080"),
).replace(/\/+$/, "");
const notes = args.notes && args.notes !== "true" ? String(args.notes) : "";
const pubspecPath = join(root, "apps/mobile/pubspec.yaml");

function readPubspecVersion(text) {
  const raw = text
    .split(/\r?\n/)
    .map((line) => line.trim())
    .find((line) => line.startsWith("version:"))
    ?.slice("version:".length)
    .trim();
  return parseVersion(raw);
}

function replacePubspecVersion(text, version) {
  const target = `version: ${version.versionName}+${version.versionCode}`;
  if (!/^version:\s*/m.test(text)) {
    throw new Error(`找不到 version 字段：${pubspecPath}`);
  }
  return text.replace(/^version:\s*.*$/m, target);
}

/** 自动递增：patch 同时升版本名补丁号与 versionCode；build 仅升 versionCode。 */
function bumpVersion(current, backendMaxCode, mode) {
  const versionCode = Math.max(current.versionCode, backendMaxCode) + 1;
  if (mode === "build") {
    return { versionName: current.versionName, versionCode };
  }
  const parts = current.versionName.split(".");
  const last = Number(parts[parts.length - 1]);
  parts[parts.length - 1] = String(
    Number.isFinite(last) ? last + 1 : 1,
  );
  return { versionName: parts.join("."), versionCode };
}

async function fetchBackendMaxCode(api, token, targetChannel) {
  if (!token) return 0;
  try {
    const response = await fetch(`${api}/api/admin/releases`, {
      headers: { Authorization: `Bearer ${token}` },
    });
    const body = await response.json().catch(() => ({}));
    if (!response.ok || body.code !== 0 || !Array.isArray(body.data)) return 0;
    return body.data
      .filter((item) => item.platform === "android" && item.channel === targetChannel)
      .reduce((max, item) => Math.max(max, Number(item.versionCode) || 0), 0);
  } catch {
    return 0;
  }
}

async function login(api, email, password) {
  const response = await fetch(`${api}/api/v1/auth/login`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ account: email, password }),
  });
  const body = await response.json().catch(() => ({}));
  if (!response.ok || body.code !== 0) {
    throw new Error(
      `登录失败（HTTP ${response.status}）：${body.message ?? "请检查账号或改用 --token"}`,
    );
  }
  return body.data?.accessToken ?? body.data?.token;
}

let accessToken = flag(args.token, process.env.WALLORA_ADMIN_TOKEN);
if (!accessToken) {
  const email = flag(args.email, process.env.WALLORA_ADMIN_EMAIL);
  const password = flag(args.password, process.env.WALLORA_ADMIN_PASSWORD);
  if (email && password) {
    accessToken = await login(apiBase, email, password);
  }
}
if (!accessToken && !dryRun) {
  throw new Error(
    "后台发布需要管理端令牌：可传 --token / --email --password，或设置环境变量 WALLORA_ADMIN_TOKEN / WALLORA_ADMIN_EMAIL + WALLORA_ADMIN_PASSWORD（也支持项目根目录 .env）",
  );
}

const pubspec = readFileSync(pubspecPath, "utf8");
const currentVersion = readPubspecVersion(pubspec);
const bumpMode = String(
  args.bump && args.bump !== "true" ? args.bump : "patch",
);
if (!["patch", "build", "none"].includes(bumpMode)) {
  throw new Error(`--bump 仅支持 patch / build / none，实际：${bumpMode}`);
}
const backendMaxCode = dryRun
  ? 0
  : await fetchBackendMaxCode(apiBase, accessToken, channel);

let version;
const explicitVersion = flag(args.version, "");
if (explicitVersion) {
  version = parseVersion(explicitVersion);
} else if (args.build === "true" && bumpMode !== "none") {
  version = bumpVersion(currentVersion, backendMaxCode, bumpMode);
} else {
  version = currentVersion;
}
if (version.versionCode <= backendMaxCode) {
  throw new Error(
    `版本 ${version.versionName}+${version.versionCode} 未高于后台当前最大 versionCode ${backendMaxCode}：加 --build 自动递增，或显式 --version x.y.z+code`,
  );
}

const versionChanged =
  version.versionName !== currentVersion.versionName ||
  version.versionCode !== currentVersion.versionCode;
if (args.build === "true" && versionChanged) {
  const nextPubspec = replacePubspecVersion(pubspec, version);
  if (dryRun) {
    console.log(
      `[dry-run] 将写回 ${pubspecPath}：version: ${currentVersion.versionName}+${currentVersion.versionCode} → ${version.versionName}+${version.versionCode}`,
    );
  } else {
    writeFileSync(pubspecPath, nextPubspec, "utf8");
    console.log(
      `版本已自动递增并写回 pubspec.yaml：${currentVersion.versionName}+${currentVersion.versionCode} → ${version.versionName}+${version.versionCode}`,
    );
  }
}

if (dryRun) {
  console.log(
    `[dry-run] 将发布 ${version.versionName}+${version.versionCode} 到 ${apiBase}（渠道 ${channel}）`,
  );
  console.log(
    `[dry-run] 命令：node tools/publish-mobile-update.mjs --build --notes "${notes}"`,
  );
  process.exit(0);
}

if (args.build === "true") {
  const release = args.release === "true";
  const buildArg = release ? "--release" : "--debug";
  const buildArgs = ["build", "apk", buildArg];
  // 注入客户端默认服务端地址，保证全新安装也能直接连上；覆盖安装会保留用户设置
  if (process.env.WALLORA_API_BASE) {
    buildArgs.push(`--dart-define=WALLORA_API_BASE=${process.env.WALLORA_API_BASE}`);
  }
  console.log(
    `正在构建 APK：flutter ${buildArgs.join(" ")}（目录 apps/mobile）…`,
  );
  const flutter = process.env.WALLORA_FLUTTER || "flutter";
  const result = spawnSync(flutter, buildArgs, {
    cwd: join(root, "apps/mobile"),
    stdio: "inherit",
    shell: process.platform === "win32",
  });
  if (result.error) {
    throw result.error;
  }
  if (result.status !== 0) {
    throw new Error(`flutter build apk 失败（退出码 ${result.status}）`);
  }
}

const apkDir = join(root, "apps/mobile/build/app/outputs/flutter-apk");
function pickApkPath() {
  if (args.apk && args.apk !== "true") return resolve(root, String(args.apk));
  if (process.env.WALLORA_APK) return resolve(root, process.env.WALLORA_APK);
  if (existsSync(apkDir)) {
    if (args.release === "true") {
      const releaseApk = join(apkDir, "app-release.apk");
      if (existsSync(releaseApk)) return releaseApk;
    }
    const apks = readdirSync(apkDir)
      .filter((name) => name.endsWith(".apk"))
      .map((name) => join(apkDir, name))
      .filter((file) => statSync(file).isFile());
    if (apks.length > 0) {
      apks.sort((a, b) => statSync(b).mtimeMs - statSync(a).mtimeMs);
      return apks[0];
    }
  }
  return join(apkDir, "app-debug.apk");
}

const apkPath = pickApkPath();
if (!existsSync(apkPath)) {
  throw new Error(
    `找不到 APK：${apkPath}，请先运行 flutter build apk（或加 --build）`,
  );
}
const bytes = readFileSync(apkPath);

const form = new FormData();
form.append(
  "file",
  new Blob([bytes], { type: "application/vnd.android.package-archive" }),
  `wallora-${version.versionName}+${version.versionCode}.apk`,
);
form.append("versionName", version.versionName);
form.append("versionCode", String(version.versionCode));
form.append("notes", notes);
form.append("forceUpdate", String(args["force-update"] === "true"));
form.append("minVersionCode", String(args.minVersion || 0));
form.append("publish", String(args.publish !== "false"));
form.append("channel", channel);
const response = await fetch(`${apiBase}/api/admin/releases`, {
  method: "POST",
  headers: accessToken ? { Authorization: `Bearer ${accessToken}` } : {},
  body: form,
});
const body = await response.json().catch(() => ({}));
if (!response.ok || body.code !== 0) {
  throw new Error(
    `后台发布失败（HTTP ${response.status}）：${body.message ?? "请检查权限与版本参数"}`,
  );
}
const data = body.data;
console.log(
  `已发布安卓版本：${data.versionName} (${data.versionCode}) · ${data.status} · ${(data.size / 1024 / 1024).toFixed(1)} MB`,
);
console.log(`来源 APK：${apkPath}`);
console.log(`更新清单：${apiBase}/wallora-update/latest.json`);
console.log(`安装包：${apiBase}/wallora-update/wallora-android.apk`);
console.log(`SHA-256：${data.sha256}`);
console.log(
  "手机端设置页「服务端地址」填当前后端地址（如 http://192.168.0.100/wallora 或 http://127.0.0.1:17080），点「检查更新」即可升级；管理端「应用发布」可下线或回退分发。",
);
