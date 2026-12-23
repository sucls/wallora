/* Wallora 图片采集扩展 · 共享工具（popup 通过 <script> 加载，background 通过 importScripts 加载） */

/**
 * 图片地址升级规则表：对流行站点的缩略图 URL 还原为原图/大图地址；没有匹配规则的原样返回。
 * 每条规则：host 匹配域名；upgrade(u) 返回修改后的 URL 对象，返回 null 表示保持原地址。
 */
const IMAGE_URL_RULES = [
  {
    name: "X / Twitter",
    host: /(?:^|\.)pbs\.twimg\.com$/i,
    upgrade(u) {
      if (
        !/^\/(?:media|amplify_video_thumb|ext_tw_video_thumb)\//.test(
          u.pathname,
        )
      )
        return null;
      const name = u.searchParams.get("name");
      if (name === "orig" || name === "large") return null;
      u.searchParams.set("name", "large");
      return u;
    },
  },
  {
    name: "微博",
    host: /(?:^|\.)sinaimg\.cn$/i,
    upgrade(u) {
      const m =
        /^\/(?:thumbnail|square|bmiddle|small|mw\d+|wap\d+)\/(.+)$/i.exec(
          u.pathname,
        );
      if (!m) return null;
      u.pathname = "/large/" + m[1];
      return u;
    },
  },
  {
    name: "百度贴吧",
    host: /(?:^|\.)(?:tiebapic|imgsa|imgsrc)\.baidu\.com$/i,
    upgrade() {
      // 贴吧地址不做改写：页面 img.src 本身即可访问（缩略图带 sign；原图带页面下发的 tbpicau 令牌），
      // 裸拼 /forum/pic/item/ 会拿到默认占位图。保持与 Image Downloader 一致，原样使用页面地址。
      return null;
    },
  },
  {
    name: "微信公众号图片",
    host: /(?:^|\.)mmbiz\.qpic\.cn$/i,
    upgrade(u) {
      if (!/\/\d{2,4}$/.test(u.pathname)) return null;
      u.pathname = u.pathname.replace(/\/\d{2,4}$/, "/0");
      return u;
    },
  },
  {
    name: "知乎",
    host: /(?:^|\.)zhimg\.com$/i,
    upgrade(u) {
      const m =
        /^\/(?:\d+\/)?(v2-.+?)(?:_(?:b|r|is|hd|\d+w))?(\.(?:jpe?g|png|webp|gif))$/i.exec(
          u.pathname,
        );
      if (!m) return null;
      u.pathname = "/" + m[1] + m[2];
      return u;
    },
  },
  {
    name: "Bilibili",
    host: /(?:^|\.)(?:hdslb\.com|biliimg\.com)$/i,
    upgrade(u) {
      let changed = false;
      const at = u.pathname.indexOf("@");
      if (at > 0) {
        u.pathname = u.pathname.slice(0, at);
        changed = true;
      }
      if (u.searchParams.has("x-oss-process")) {
        u.searchParams.delete("x-oss-process");
        changed = true;
      }
      return changed ? u : null;
    },
  },
  {
    name: "小红书",
    host: /(?:^|\.)(?:xhscdn\.com|xiaohongshu\.com)$/i,
    upgrade(u) {
      let changed = false;
      const bang = u.pathname.indexOf("!");
      if (bang > 0) {
        u.pathname = u.pathname.slice(0, bang);
        changed = true;
      }
      for (const key of [...u.searchParams.keys()]) {
        if (/^image(?:View|Mogr)2/i.test(key)) {
          u.searchParams.delete(key);
          changed = true;
        }
      }
      return changed ? u : null;
    },
  },
  {
    name: "Pinterest",
    host: /(?:^|\.)pinimg\.com$/i,
    upgrade(u) {
      const m = /^\/\d+x(?:_RS)?\/(.+)$/i.exec(u.pathname);
      if (!m) return null;
      u.pathname = "/originals/" + m[1];
      return u;
    },
  },
  {
    name: "Reddit",
    host: /(?:^|\.)preview\.redd\.it$/i,
    upgrade(u) {
      u.hostname = "i.redd.it";
      u.search = "";
      u.hash = "";
      return u;
    },
  },
  {
    name: "Unsplash",
    host: /^(?:images|plus)\.unsplash\.com$/i,
    upgrade(u) {
      let changed = false;
      for (const key of ["w", "h", "fit", "crop", "fm", "q", "auto", "dpr"]) {
        if (u.searchParams.has(key)) {
          u.searchParams.delete(key);
          changed = true;
        }
      }
      return changed ? u : null;
    },
  },
  {
    name: "Pexels",
    host: /(?:^|\.)images\.pexels\.com$/i,
    upgrade(u) {
      if (!u.search) return null;
      u.search = "";
      return u;
    },
  },
  {
    name: "Pixabay",
    host: /(?:^|\.)cdn\.pixabay\.com$/i,
    upgrade(u) {
      const m = /^(.*)_(340|640|960|1280|1920)(\.(?:jpe?g|png|webp))$/i.exec(
        u.pathname,
      );
      if (!m || Number(m[2]) >= 1280) return null;
      u.pathname = `${m[1]}_1280${m[3]}`;
      return u;
    },
  },
  {
    name: "Threads / Instagram",
    host: /(?:^|\.)cdninstagram\.com$|^scontent.*\.fbcdn\.net$/i,
    upgrade(u) {
      let changed = false;
      const stp = u.searchParams.get("stp");
      if (stp && /_[sp]\d+x\d+/i.test(stp)) {
        const next = stp.replace(
          /_([sp])\d+x\d+/i,
          (_m, prefix) => "_" + prefix + "1080x1080",
        );
        if (next !== stp) {
          u.searchParams.set("stp", next);
          changed = true;
        }
      }
      if (/\/[sp]\d+x\d+\//.test(u.pathname)) {
        const next = u.pathname.replace(
          /\/([sp])\d+x\d+\//,
          (_m, prefix) => "/" + prefix + "1080x1080/",
        );
        if (next !== u.pathname) {
          u.pathname = next;
          changed = true;
        }
      }
      return changed ? u : null;
    },
  },
];

/**
 * 按规则表升级图片地址：命中流行站点缩略图规则时返回更高质量的原图地址；
 * 未命中任何规则（或已是原图）时原样返回。
 */
function normalizeImageUrl(rawUrl) {
  if (!rawUrl || !/^https?:/i.test(rawUrl)) return rawUrl;
  let parsed;
  try {
    parsed = new URL(rawUrl);
  } catch (e) {
    return rawUrl;
  }
  for (const rule of IMAGE_URL_RULES) {
    if (!rule.host.test(parsed.hostname)) continue;
    let upgraded = null;
    try {
      upgraded = rule.upgrade(new URL(parsed.toString()));
    } catch (e) {
      upgraded = null;
    }
    return upgraded ? upgraded.toString() : rawUrl;
  }
  return rawUrl;
}

/**
 * 在页面上下文抓取图片字节并返回 base64（会随 chrome.scripting.executeScript 注入执行）。
 * 该函数必须自包含：不能引用外部变量或函数。
 * 先带凭据请求（同源 / 登录态图片），失败再匿名请求（公开 CDN 且 CORS 为 *）；仍失败返回 null 走 URL 模式。
 */
async function captureImageBytes(url) {
  const MAX_BYTES = 20 * 1024 * 1024;
  const TIMEOUT_MS = 15000;
  const attempt = async (credentials) => {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), TIMEOUT_MS);
    try {
      const r = await fetch(url, {
        credentials,
        signal: controller.signal,
      });
      if (!r.ok) throw new Error("HTTP " + r.status);
      const buf = await r.arrayBuffer();
      if (buf.byteLength > MAX_BYTES) throw new Error("图片过大");
      return { buf, type: r.headers.get("content-type") || "" };
    } finally {
      clearTimeout(timer);
    }
  };
  let got = null;
  try {
    got = await attempt("include");
  } catch (e) {
    try {
      got = await attempt("omit");
    } catch (e2) {
      return null;
    }
  }
  const bytes = new Uint8Array(got.buf);
  let binary = "";
  const chunk = 0x8000;
  for (let i = 0; i < bytes.length; i += chunk) {
    binary += String.fromCharCode.apply(null, bytes.subarray(i, i + chunk));
  }
  return { base64: btoa(binary), contentType: got.type };
}

function base64ToBytes(base64) {
  const bin = atob(base64);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) {
    bytes[i] = bin.charCodeAt(i);
  }
  return bytes;
}

function guessImageType(url) {
  const clean = (url || "").split(/[?#]/)[0].toLowerCase();
  if (clean.endsWith(".png")) return "image/png";
  if (clean.endsWith(".webp")) return "image/webp";
  if (clean.endsWith(".gif")) return "image/gif";
  if (clean.endsWith(".avif")) return "image/avif";
  if (clean.endsWith(".bmp")) return "image/bmp";
  return "image/jpeg";
}

function imageFileName(url) {
  try {
    const path = new URL(url, "https://placeholder.local/").pathname;
    const name = path.substring(path.lastIndexOf("/") + 1);
    return name || "image";
  } catch (e) {
    return "image";
  }
}

/**
 * 清理页面标题前缀：部分站点（如 X/Twitter）会把未读通知数拼在 document.title 开头，
 * 例如 "(1) 用户名 (@handle) / X"；入库前去掉开头的括号数字（支持半角/全角括号与方括号）。
 */
function cleanPageTitle(raw) {
  return String(raw || "")
    .replace(/^\s*[(\[（【]\s*\d+\s*[)\]）】]\s*/, "")
    .trim();
}

/**
 * 计算 SHA-256 十六进制摘要，与服务端 Push 幂等键 externalId 算法一致：
 * bytes 模式为字节 SHA-256；URL 模式为 pageUrl + "\n" + originalUrl 的 UTF-8 字节 SHA-256。
 * @param {string|Uint8Array|ArrayBuffer} input 文本或二进制
 */
async function sha256Hex(input) {
  const data =
    typeof input === "string" ? new TextEncoder().encode(input) : input;
  const digest = await crypto.subtle.digest("SHA-256", data);
  return Array.from(new Uint8Array(digest))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

/**
 * 提交到 Wallora Push 接口（multipart/form-data）：
 * manifest part + 按 items 下标的 file0 / file1 … 文件 part。
 * @param {string} serverUrl Wallora 服务地址（可带 /wallora 之类路径前缀）
 * @param {string} token 管理员访问令牌（Bearer）
 * @param {Array<object>} manifestItems 与上传文件下标对应的元信息数组
 * @param {Map<number, {bytes: Uint8Array, type: string, name: string}>} filesByIndex 各下标的上传文件
 */
async function postPush(serverUrl, token, manifestItems, filesByIndex) {
  const form = new FormData();
  for (const [index, file] of filesByIndex.entries()) {
    form.append(
      "file" + index,
      new Blob([file.bytes], { type: file.type || "application/octet-stream" }),
      file.name || "image",
    );
  }
  form.append(
    "manifest",
    new Blob([JSON.stringify({ items: manifestItems })], {
      type: "application/json",
    }),
  );
  const base = (serverUrl || "").replace(/\/+$/, "");
  const response = await fetch(base + "/api/admin/push", {
    method: "POST",
    headers: { Authorization: "Bearer " + token },
    body: form,
  });
  let json = {};
  try {
    json = await response.json();
  } catch (e) {
    json = {};
  }
  if (!response.ok || (json.code !== undefined && json.code !== 0)) {
    throw new Error(json.message || "HTTP " + response.status);
  }
  return json.data || {};
}
