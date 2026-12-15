/**
 * CC0 素材审美验证脚本
 *
 * 用途：抓取 Cleveland / NASA 的 CC0 图片，生成三种呈现（原始 / 中心裁切 / 模糊填充），
 *       输出对比画廊，用于判断「这些素材加工成手机壁纸后是否成立」。
 *
 * 运行：
 *   node preview.mjs collect    # 采集元数据 -> data/items.json
 *   node preview.mjs download   # 下载原图  -> assets/raw/
 *   node preview.mjs render     # 生成对比  -> assets/thumb/ + wallpaper-preview.html
 */

import fs from "node:fs/promises";
import path from "node:path";
import { createRequire } from "node:module";
import { execFile } from "node:child_process";
import { promisify } from "node:util";

const pexec = promisify(execFile);

const require = createRequire(import.meta.url);
function loadSharp() {
  for (const c of ["sharp", "E:/_projects/other/images/node_modules/sharp"]) {
    try { return require(c); } catch { /* next */ }
  }
  throw new Error("找不到 sharp，请设置 NODE_PATH 指向含 sharp 的 node_modules");
}
const sharp = loadSharp();

const ROOT = path.dirname(new URL(import.meta.url).pathname.replace(/^\/([A-Za-z]:)/, "$1"));
const DIR = {
  data: path.join(ROOT, "data"),
  raw: path.join(ROOT, "assets", "raw"),
  thumb: path.join(ROOT, "assets", "thumb"),
};
const UA = "WalloraPreview/0.1 (research; non-commercial evaluation)";

const CHANNELS = {
  艺术: [
    { src: "cleveland", q: "textile pattern", n: 30 },
    { src: "cleveland", q: "japanese print", n: 25 },
    { src: "cleveland", q: "impressionist painting", n: 25 },
    { src: "cleveland", q: "islamic tile", n: 15 },
  ],
  天文: [
    { src: "nasa", q: "nebula", n: 30 },
    { src: "nasa", q: "galaxy", n: 25 },
    { src: "nasa", q: "earth from space", n: 25 },
    { src: "nasa", q: "saturn", n: 15 },
  ],
  极简: [
    { src: "cleveland", q: "geometric", n: 25 },
    { src: "cleveland", q: "abstract", n: 25 },
    { src: "cleveland", q: "pattern", n: 20 },
    { src: "nasa", q: "earth horizon", n: 20 },
  ],
};

// ---------------------------------------------------------------- 采集
// 用 curl 子进程而非 Node fetch：Node fetch 不读 HTTPS_PROXY，本机访问境外 API 需经代理
async function curlRaw(url, timeout = 30) {
  const { stdout } = await pexec("curl",
    ["-sS", "-L", "-m", String(timeout), "-A", UA, url],
    { maxBuffer: 256 * 1024 * 1024, encoding: "buffer" });
  return stdout;
}

async function fetchJSON(url, tries = 3) {
  for (let i = 0; i < tries; i++) {
    try {
      const buf = await curlRaw(url);
      const text = buf.toString("utf8");
      if (!text.trim()) throw new Error("空响应");
      return JSON.parse(text);
    } catch (e) {
      if (i === tries - 1) throw e;
      await new Promise((res) => setTimeout(res, 800 * (i + 1)));
    }
  }
}

async function fromCleveland(q, n) {
  const url = "https://openaccess-api.clevelandart.org/api/artworks/?q=" +
    encodeURIComponent(q) + `&cc0=1&has_image=1&limit=${n}`;
  const d = await fetchJSON(url);
  return (d.data || [])
    .filter((a) => a.share_license_status === "CC0" && a.images?.web?.url)
    .map((a) => ({
      id: "cma-" + a.id,
      source: "cleveland",
      sourceLabel: "Cleveland Museum of Art",
      license: "CC0",
      licenseUrl: "https://creativecommons.org/publicdomain/zero/1.0/",
      pageUrl: a.url || `https://www.clevelandart.org/art/${a.accession_number}`,
      title: (a.title || "Untitled").slice(0, 90),
      author: a.creators?.[0]?.description || a.culture?.[0] || "",
      date: a.creation_date || "",
      type: a.type || "",
      imgUrl: a.images.web.url,
    }));
}

async function fromNasa(q, n) {
  const url = "https://images-api.nasa.gov/search?q=" + encodeURIComponent(q) +
    `&media_type=image&page_size=${Math.min(n, 100)}`;
  const d = await fetchJSON(url);
  const items = d.collection?.items || [];
  return items
    .map((it) => {
      const meta = it.data?.[0] || {};
      const links = (it.links || []).map((l) => l.href);
      const pick = links.find((h) => h.includes("~medium.")) ||
        links.find((h) => h.includes("~small.")) ||
        links.find((h) => h.includes("~orig.")) || links[0];
      if (!pick) return null;
      return {
        id: "nasa-" + meta.nasa_id,
        source: "nasa",
        sourceLabel: "NASA",
        license: "Public Domain (NASA)",
        licenseUrl: "https://www.nasa.gov/nasa-brand-center/images-and-media/",
        pageUrl: "https://images.nasa.gov/details/" + meta.nasa_id,
        title: (meta.title || "Untitled").slice(0, 90),
        author: meta.center || "NASA",
        date: (meta.date_created || "").slice(0, 10),
        type: "Photograph",
        imgUrl: pick,
      };
    })
    .filter(Boolean);
}

async function collect() {
  await fs.mkdir(DIR.data, { recursive: true });
  const all = [];
  const seen = new Set();
  for (const [channel, jobs] of Object.entries(CHANNELS)) {
    for (const job of jobs) {
      try {
        const got = job.src === "cleveland" ? await fromCleveland(job.q, job.n)
                                            : await fromNasa(job.q, job.n);
        let added = 0;
        for (const it of got) {
          if (seen.has(it.id)) continue;
          seen.add(it.id);
          all.push({ ...it, channel, query: job.q });
          added++;
        }
        console.log(`[${channel}] ${job.src} "${job.q}" -> ${added}`);
      } catch (e) {
        console.log(`[${channel}] ${job.src} "${job.q}" 失败: ${e.message}`);
      }
    }
  }
  await fs.writeFile(path.join(DIR.data, "items.json"),
    JSON.stringify(all, null, 2), "utf8");
  const byCh = all.reduce((m, i) => ((m[i.channel] = (m[i.channel] || 0) + 1), m), {});
  console.log(`总计 ${all.length} 条`, byCh);
}

// ---------------------------------------------------------------- 下载
async function pool(items, limit, worker) {
  let idx = 0, done = 0;
  const runners = Array.from({ length: limit }, async () => {
    while (idx < items.length) {
      const cur = items[idx++];
      try { await worker(cur); } catch (e) { console.log("  ✗", cur.id, e.message); }
      done++;
      if (done % 20 === 0) console.log(`  ${done}/${items.length}`);
    }
  });
  await Promise.all(runners);
}

async function download() {
  const items = JSON.parse(await fs.readFile(path.join(DIR.data, "items.json"), "utf8"));
  await fs.mkdir(DIR.raw, { recursive: true });
  await pool(items, 6, async (it) => {
    const file = path.join(DIR.raw, it.id + ".jpg");
    try {
      const st = await fs.stat(file);
      if (st.size > 4096) return;                    // 断点续跑
    } catch { /* 需下载 */ }
    const buf = await curlRaw(it.imgUrl, 90);
    if (!buf || buf.length < 4096) throw new Error("文件过小");
    await fs.writeFile(file, buf);
  });
  console.log("下载完成");
}

// ---------------------------------------------------------------- 渲染
const W = 270, H = 585;          // 9:19.5
const THUMB_W = 220;             // 原图缩略

async function renderOne(it) {
  const rawPath = path.join(DIR.raw, it.id + ".jpg");
  try { await fs.access(rawPath); } catch { return null; }
  const img = sharp(rawPath, { failOn: "none" }).rotate();
  const meta = await img.metadata();
  if (!meta.width || !meta.height) return null;

  // 1) 原图缩略
  const origName = it.id + "-orig.webp";
  await sharp(rawPath, { failOn: "none" }).rotate()
    .resize({ width: THUMB_W, withoutEnlargement: true })
    .modulate({ saturation: 1.02 })
    .webp({ quality: 78 })
    .toFile(path.join(DIR.thumb, origName));

  // 2) 中心裁切（激进，会切掉两侧构图）
  const cropName = it.id + "-crop.webp";
  await sharp(rawPath, { failOn: "none" }).rotate()
    .resize({ width: W, height: H, fit: "cover", position: "centre" })
    .modulate({ saturation: 1.06, brightness: 1.02 })
    .linear(1.04, -5)
    .sharpen({ sigma: 0.6 })
    .webp({ quality: 82 })
    .toFile(path.join(DIR.thumb, cropName));

  // 3) 模糊填充（保留完整画面，背景模糊压暗）
  const bg = await sharp(rawPath, { failOn: "none" }).rotate()
    .resize({ width: W, height: H, fit: "cover" })
    .blur(26)
    .modulate({ brightness: 0.5, saturation: 0.85 })
    .toBuffer();
  const fg = await sharp(rawPath, { failOn: "none" }).rotate()
    .resize({ width: Math.round(W * 0.92), height: Math.round(H * 0.86), fit: "inside", withoutEnlargement: true })
    .modulate({ saturation: 1.04, brightness: 1.01 })
    .toBuffer();
  const fgMeta = await sharp(fg).metadata();
  const blurName = it.id + "-blur.webp";
  await sharp(bg)
    .composite([{
      input: fg,
      left: Math.round((W - fgMeta.width) / 2),
      top: Math.round((H - fgMeta.height) / 2),
    }])
    .webp({ quality: 82 })
    .toFile(path.join(DIR.thumb, blurName));

  return { ...it, origName, cropName, blurName, w: meta.width, h: meta.height };
}

async function render() {
  const items = JSON.parse(await fs.readFile(path.join(DIR.data, "items.json"), "utf8"));
  await fs.mkdir(DIR.thumb, { recursive: true });
  const ok = [];
  await pool(items, 4, async (it) => {
    const r = await renderOne(it);
    if (r) ok.push(r);
  });
  ok.sort((a, b) => a.channel.localeCompare(b.channel));

  const html = buildHTML(ok);
  await fs.writeFile(path.join(ROOT, "wallpaper-preview.html"), html, "utf8");
  await fs.writeFile(path.join(DIR.data, "rendered.json"),
    JSON.stringify(ok, null, 2), "utf8");
  console.log(`渲染完成 ${ok.length} 张 -> wallpaper-preview.html`);
}

function buildHTML(items) {
  const groups = {};
  for (const it of items) (groups[it.channel] ||= []).push(it);

  const esc = (s) => String(s || "").replace(/[&<>"]/g, (c) =>
    ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]));

  const section = (name, list) => `
  <section class="ch">
    <h2>${esc(name)} <span class="cnt">${list.length} 张</span></h2>
    <div class="grid">
      ${list.map((it) => `
      <figure class="card">
        <div class="trio">
          <div class="slot">
            <img src="assets/thumb/${it.origName}" alt="" loading="lazy">
            <span class="tag">原始 ${it.w}×${it.h}</span>
          </div>
          <div class="slot wp">
            <img src="assets/thumb/${it.cropName}" alt="" loading="lazy">
            <span class="tag">中心裁切</span>
          </div>
          <div class="slot wp">
            <img src="assets/thumb/${it.blurName}" alt="" loading="lazy">
            <span class="tag">模糊填充</span>
          </div>
        </div>
        <figcaption>
          <p class="t">${esc(it.title)}</p>
          <p class="m">${esc(it.author)}${it.date ? " · " + esc(it.date) : ""}</p>
          <p class="l">${esc(it.sourceLabel)} · ${esc(it.license)} ·
            <a href="${esc(it.pageUrl)}" target="_blank" rel="noopener">来源</a></p>
        </figcaption>
      </figure>`).join("")}
    </div>
  </section>`;

  return `<!DOCTYPE html>
<html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>CC0 素材壁纸化验证 · Wallora</title>
<style>
  :root{--bg:#0f1115;--card:#171a21;--ink:#e8eaf0;--ink2:#98a0b0;--line:#252a34;--accent:#5b8def}
  *{box-sizing:border-box}
  body{margin:0;background:var(--bg);color:var(--ink);
       font:14px/1.6 -apple-system,"Segoe UI","Microsoft YaHei",sans-serif}
  header{padding:40px 32px 24px;max-width:1500px;margin:0 auto}
  h1{margin:0 0 8px;font-size:22px;font-weight:500}
  .sub{color:var(--ink2);font-size:13px;margin:0;max-width:820px}
  .ch{max-width:1500px;margin:0 auto;padding:12px 32px 36px}
  .ch h2{font-size:16px;font-weight:500;margin:18px 0 14px;
         padding-bottom:8px;border-bottom:1px solid var(--line)}
  .cnt{color:var(--ink2);font-size:12px;font-weight:400;margin-left:8px}
  .grid{display:grid;gap:16px;grid-template-columns:repeat(auto-fill,minmax(430px,1fr))}
  .card{margin:0;background:var(--card);border:1px solid var(--line);border-radius:10px;overflow:hidden}
  .trio{display:flex;gap:6px;padding:8px;align-items:flex-end;background:#0b0d11}
  .slot{position:relative;flex:0 1 auto}
  .slot img{display:block;width:100%;height:auto;border-radius:4px}
  .slot:first-child{flex:1 1 auto}
  .slot.wp{width:92px;flex:0 0 92px}
  .slot.wp img{height:199px;object-fit:cover}
  .tag{position:absolute;left:4px;bottom:4px;font-size:10px;padding:1px 5px;border-radius:8px;
       background:rgba(8,10,14,.78);color:#cfd6e4;white-space:nowrap}
  figcaption{padding:10px 12px 12px}
  .t{margin:0 0 3px;font-size:13px;font-weight:500;
     overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
  .m{margin:0 0 4px;font-size:12px;color:var(--ink2);
     overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
  .l{margin:0;font-size:11px;color:var(--ink2)}
  .l a{color:var(--accent);text-decoration:none}
  footer{max-width:1500px;margin:0 auto;padding:0 32px 48px;color:var(--ink2);font-size:12px}
</style></head><body>
<header>
  <h1>CC0 素材 · 壁纸化验证</h1>
  <p class="sub">左为原始扫描件，中为 9:19.5 中心裁切（激进，会切掉横向构图），右为模糊填充（保留完整画面）。
  判断标准只有一个：这些素材加工后，愿不愿意设成自己的手机壁纸。</p>
</header>
${Object.entries(groups).map(([n, l]) => section(n, l)).join("")}
<footer>数据来源：Cleveland Museum of Art Open Access（CC0）、NASA Image Library（Public Domain）。
仅用于内部审美评估，未做商用分发。</footer>
</body></html>`;
}

// ---------------------------------------------------------------- 入口
const stage = process.argv[2];
const stages = { collect, download, render };
if (!stages[stage]) {
  console.log("用法: node preview.mjs <collect|download|render>");
  process.exit(1);
}
stages[stage]().catch((e) => { console.error(e); process.exit(1); });
