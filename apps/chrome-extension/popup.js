/* Wallora 图片采集扩展 · Popup：类 Image Downloader 的尺寸/类型/布局/网址筛选与多布局浏览 + 推送到 Wallora API */

const els = {
  pageSummary: document.getElementById("pageSummary"),
  selectAll: document.getElementById("selectAll"),
  toolsButton: document.getElementById("toolsButton"),
  helpButton: document.getElementById("helpButton"),
  helpPopover: document.getElementById("helpPopover"),
  settingsButton: document.getElementById("settingsButton"),
  settingsPopover: document.getElementById("settingsPopover"),
  filterBar: document.getElementById("filterBar"),
  serverUrl: document.getElementById("serverUrl"),
  token: document.getElementById("token"),
  panelMode: document.getElementById("panelMode"),
  saveSettings: document.getElementById("saveSettings"),
  sizePill: document.getElementById("sizePill"),
  sizePillText: document.getElementById("sizePillText"),
  atLeastRow: document.getElementById("atLeastRow"),
  atLeastW: document.getElementById("atLeastW"),
  atLeastH: document.getElementById("atLeastH"),
  typePill: document.getElementById("typePill"),
  typePillText: document.getElementById("typePillText"),
  layoutPill: document.getElementById("layoutPill"),
  layoutPillText: document.getElementById("layoutPillText"),
  urlPill: document.getElementById("urlPill"),
  urlPillText: document.getElementById("urlPillText"),
  ruleFilter: document.getElementById("ruleFilter"),
  rescanBtn: document.getElementById("rescanBtn"),
  continueScanBtn: document.getElementById("continueScanBtn"),
  scanHereBtn: document.getElementById("scanHereBtn"),
  clearFiltersBtn: document.getElementById("clearFiltersBtn"),
  clearResultsBtn: document.getElementById("clearResultsBtn"),
  imageGrid: document.getElementById("imageGrid"),
  result: document.getElementById("result"),
  saveLocal: document.getElementById("saveLocal"),
  pushSelected: document.getElementById("pushSelected"),
};

const state = {
  tabId: null,
  pageUrl: "",
  pageTitle: "",
  images: [],
  filtered: [],
  selected: new Set(),
  filters: { rule: "", sizeMode: "all", atLeastW: 0, atLeastH: 0, type: "all" },
  layout: "square",
  scanTruncated: false,
  scanResumeFrom: null,
  scanning: false,
  settings: { serverUrl: "http://localhost:17080", token: "" },
  busy: false,
  busyKind: null,
};

let settingsPersistTimer = null;
let scanToken = 0;

/** 浮动面板模式：background 打开独立窗口时通过 ?tabId=… 绑定目标网页标签页。 */
const queryParams = new URLSearchParams(window.location.search);
const FIXED_TAB_ID = (() => {
  const raw = queryParams.get("tabId");
  if (!raw) return null;
  const id = Number(raw);
  return Number.isInteger(id) && id > 0 ? id : null;
})();

const LAYOUT_CLASSES = {
  square: "layout-square",
  wide: "layout-wide",
  tall: "layout-tall",
  list: "layout-list",
};
const SIZE_LABELS = {
  all: "全部",
  small: "小",
  medium: "中",
  large: "大",
  atleast: "至少",
};
const TYPE_LABELS = {
  all: "全部",
  jpg: "JPEG",
  png: "PNG",
  gif: "GIF",
  webp: "WebP",
  bmp: "BMP",
  avif: "AVIF",
  svg: "SVG",
  other: "其他",
};
const LAYOUT_LABELS = {
  square: "方形",
  wide: "宽图",
  tall: "竖图",
  list: "列表",
};
const LEGACY_LAYOUTS = { grid: "square", mosaic: "wide" };

init();

async function init() {
  bindEvents();
  const stored = await chrome.storage.local.get([
    "walloraServerUrl",
    "walloraToken",
    "walloraLayout",
    "walloraSizeFilter",
    "walloraPanelMode",
  ]);
  state.settings.serverUrl =
    stored.walloraServerUrl || "http://localhost:17080";
  state.settings.token = stored.walloraToken || "";
  const storedLayout =
    LEGACY_LAYOUTS[stored.walloraLayout] || stored.walloraLayout;
  setLayout(LAYOUT_CLASSES[storedLayout] ? storedLayout : "square");
  applyStoredSizeFilter(stored.walloraSizeFilter);
  els.serverUrl.value = state.settings.serverUrl;
  els.token.value = state.settings.token;
  els.panelMode.value =
    stored.walloraPanelMode === "popup" ? "popup" : "sidepanel";
  if (FIXED_TAB_ID != null) state.tabId = FIXED_TAB_ID;
  updatePillLabels();
  bindTabAutoScan();
  await scan();
}

/**
 * 侧边栏模式：常驻面板，切换标签页或页面加载完成后自动重新扫描当前页。
 * 浮动面板模式（带 ?tabId=…）：只绑定打开面板时的目标标签页，不随其他标签页切换。
 */
function bindTabAutoScan() {
  if (!chrome.tabs) return;
  if (FIXED_TAB_ID != null) {
    chrome.tabs.onUpdated.addListener((tabId, changeInfo) => {
      if (tabId === FIXED_TAB_ID && changeInfo.status === "complete") {
        void scan();
      }
    });
    if (chrome.tabs.onRemoved) {
      chrome.tabs.onRemoved.addListener((tabId) => {
        if (tabId !== FIXED_TAB_ID) return;
        ++scanToken;
        state.images = [];
        state.filtered = [];
        state.selected = new Set();
        state.scanTruncated = false;
        state.scanResumeFrom = null;
        state.scanning = false;
        renderGrid();
        updateFooter();
        els.pageSummary.textContent =
          "目标标签页已关闭，请重新点击扩展图标打开面板";
      });
    }
    return;
  }
  if (!chrome.tabs.onActivated) return;
  chrome.tabs.onActivated.addListener(() => void scan());
  chrome.tabs.onUpdated.addListener((_tabId, changeInfo, tab) => {
    if (tab && tab.active && changeInfo.status === "complete") void scan();
  });
}

function bindEvents() {
  els.settingsButton.addEventListener("click", (ev) => {
    ev.stopPropagation();
    closeAllMenus();
    closeHelp();
    toggleSettings();
  });
  els.settingsPopover.addEventListener("click", (ev) => ev.stopPropagation());
  els.helpButton.addEventListener("click", (ev) => {
    ev.stopPropagation();
    closeAllMenus();
    closeSettings();
    toggleHelp();
  });
  els.helpPopover.addEventListener("click", (ev) => ev.stopPropagation());
  els.toolsButton.addEventListener("click", (ev) => {
    ev.stopPropagation();
    closeSettings();
    closeHelp();
    closeAllMenus();
    toggleFilterBar();
  });
  document.addEventListener("click", () => {
    closeAllMenus();
    closeSettings();
    closeHelp();
  });
  document.addEventListener("keydown", (ev) => {
    if (ev.key === "Escape") {
      closeAllMenus();
      closeSettings();
      closeHelp();
    }
  });
  els.saveSettings.addEventListener("click", async () => {
    const saved = await saveSettings(true);
    if (saved) {
      closeSettings();
      showResult("设置已保存", "ok");
    }
  });
  els.serverUrl.addEventListener("input", scheduleSettingsPersist);
  els.token.addEventListener("input", scheduleSettingsPersist);
  els.panelMode.addEventListener("change", () => {
    void chrome.storage.local.set({
      walloraPanelMode: els.panelMode.value === "popup" ? "popup" : "sidepanel",
    });
  });
  els.selectAll.addEventListener("click", toggleSelectAll);
  els.pushSelected.addEventListener("click", () => void pushSelected());
  els.saveLocal.addEventListener("click", () => void saveSelectedLocal());

  document.querySelectorAll(".filter-group").forEach((group) => {
    const pill = group.querySelector(".filter-pill");
    const menu = group.querySelector(".menu");
    if (!pill) return;
    pill.addEventListener("click", (ev) => {
      ev.stopPropagation();
      closeSettings();
      closeHelp();
      const willOpen = !group.classList.contains("open");
      closeAllMenus();
      if (willOpen) {
        group.classList.add("open");
        pill.setAttribute("aria-expanded", "true");
        if (menu) {
          menu.hidden = false;
          const input = menu.querySelector('input[type="search"]');
          if (input) setTimeout(() => input.focus(), 0);
        }
      }
    });
    if (menu) menu.addEventListener("click", (ev) => ev.stopPropagation());
  });

  document.querySelectorAll('input[name="sizeMode"]').forEach((radio) => {
    radio.addEventListener("change", () => {
      state.filters.sizeMode = radio.value;
      els.atLeastRow.hidden = radio.value !== "atleast";
      saveSizeFilter();
      onFiltersChanged();
      closeAllMenus();
    });
  });
  els.atLeastW.addEventListener("input", () => {
    state.filters.atLeastW = Number(els.atLeastW.value) || 0;
    saveSizeFilter();
    onFiltersChanged();
  });
  els.atLeastH.addEventListener("input", () => {
    state.filters.atLeastH = Number(els.atLeastH.value) || 0;
    saveSizeFilter();
    onFiltersChanged();
  });
  [els.atLeastW, els.atLeastH].forEach((input) => {
    input.addEventListener("keydown", (ev) => {
      if (ev.key === "Enter") closeAllMenus();
    });
  });
  document.querySelectorAll('input[name="typeFilter"]').forEach((radio) => {
    radio.addEventListener("change", () => {
      state.filters.type = radio.value;
      onFiltersChanged();
      closeAllMenus();
    });
  });
  document.querySelectorAll('input[name="layout"]').forEach((radio) => {
    radio.addEventListener("change", () => {
      setLayout(radio.value);
      void chrome.storage.local.set({ walloraLayout: state.layout });
      updatePillLabels();
      renderGrid();
      updateFooter();
      closeAllMenus();
    });
  });
  els.ruleFilter.addEventListener("input", () => {
    state.filters.rule = els.ruleFilter.value;
    onFiltersChanged();
  });
  els.ruleFilter.addEventListener("keydown", (ev) => {
    if (ev.key === "Enter") closeAllMenus();
  });

  els.rescanBtn.addEventListener("click", () => void scan());
  els.continueScanBtn.addEventListener(
    "click",
    () => void scan({ continueScan: true }),
  );
  els.scanHereBtn.addEventListener(
    "click",
    () => void scan({ fromCurrent: true }),
  );
  els.clearFiltersBtn.addEventListener("click", resetFilters);
  els.clearResultsBtn.addEventListener("click", clearScanResults);
}

// ------------------------------------------------------------------ 顶栏工具 / 设置气泡

function toggleFilterBar() {
  const hidden = !els.filterBar.hidden;
  els.filterBar.hidden = hidden;
  els.toolsButton.classList.toggle("active", !hidden);
  els.toolsButton.setAttribute("aria-pressed", String(!hidden));
  els.toolsButton.title = hidden ? "显示筛选栏" : "隐藏筛选栏";
  closeAllMenus();
  if (hidden) {
    closeSettings();
  }
}

function closeAllMenus() {
  document.querySelectorAll(".filter-group.open").forEach((group) => {
    group.classList.remove("open");
    const pill = group.querySelector(".filter-pill");
    if (pill) pill.setAttribute("aria-expanded", "false");
    const menu = group.querySelector(".menu");
    if (menu) menu.hidden = true;
  });
}

function openSettings(focusUrl) {
  closeHelp();
  els.settingsPopover.hidden = false;
  els.settingsButton.setAttribute("aria-expanded", "true");
  if (focusUrl) els.serverUrl.focus();
}

function closeSettings() {
  if (els.settingsPopover.hidden) return;
  els.settingsPopover.hidden = true;
  els.settingsButton.setAttribute("aria-expanded", "false");
}

function toggleSettings() {
  if (els.settingsPopover.hidden) {
    openSettings(false);
  } else {
    closeSettings();
  }
}

function openHelp() {
  closeSettings();
  els.helpPopover.hidden = false;
  els.helpButton.setAttribute("aria-expanded", "true");
}

function closeHelp() {
  if (els.helpPopover.hidden) return;
  els.helpPopover.hidden = true;
  els.helpButton.setAttribute("aria-expanded", "false");
}

function toggleHelp() {
  if (els.helpPopover.hidden) {
    openHelp();
  } else {
    closeHelp();
  }
}

function normalizeServerUrl(raw) {
  return (raw || "").trim().replace(/\/+$/, "");
}

/** 输入变化时自动保存到 chrome.storage.local（无需每次点保存；关闭弹窗也不会丢令牌）。 */
function scheduleSettingsPersist() {
  clearTimeout(settingsPersistTimer);
  settingsPersistTimer = setTimeout(() => {
    const serverUrl = normalizeServerUrl(els.serverUrl.value);
    const token = els.token.value.trim();
    if (!serverUrl) return;
    state.settings = { serverUrl, token };
    void chrome.storage.local.set({
      walloraServerUrl: serverUrl,
      walloraToken: token,
    });
  }, 250);
}

/** 校验输入并保存设置（主机权限已由 manifest 的 host_permissions 声明，无需运行时申请）。 */
async function saveSettings(requestPermission) {
  const serverUrl = normalizeServerUrl(els.serverUrl.value);
  const token = els.token.value.trim();
  try {
    new URL(serverUrl);
  } catch (e) {
    showResult("服务地址不合法，请填写 http(s):// 开头的完整地址", "error");
    return false;
  }
  state.settings = { serverUrl, token };
  await chrome.storage.local.set({
    walloraServerUrl: serverUrl,
    walloraToken: token,
  });
  return true;
}

// ------------------------------------------------------------------ 扫描

/** 在页面上下文执行：扫描页面中的 <img>、CSS 背景图与图片链接，按尺寸排序去重。函数必须自包含。 */
/**
 * 在页面上下文执行：默认从顶部开始，按视口分段向下滚动触发懒加载，边滚动边收集 <img>、
 * CSS 背景图与图片链接；传入 `{ resumeFrom }` 时从上次扫描停下的位置（视口底部坐标）继续向下；
 * 传入 `{ fromCurrent: true }` 时从页面当前滚动位置开始向下扫描。
 * 结果按页面视觉位置（从上到下、从左到右）排序，结束后恢复原滚动位置。函数必须自包含。
 */
async function scanPageImages(options = {}) {
  const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
  const rawItems = [];
  const seen = new Set();
  const startedAt = Date.now();
  let scrollTargetElement = null;
  const runId = `${Date.now()}-${Math.random().toString(36).slice(2)}`;
  const cleanTitle = (raw) =>
    String(raw || "")
      .replace(/^\s*[(\[（【]\s*\d+\s*[)\]）】]\s*/, "")
      .trim();
  const cancelledResult = () => ({
    pageUrl: location.href,
    pageTitle: cleanTitle(document.title),
    items: [],
    truncated: false,
    cancelled: true,
    totalHeight: 0,
    scannedUntil: 0,
  });
  const isCancelled = () => {
    try {
      return Boolean(
        window.__walloraActiveScanId && window.__walloraActiveScanId !== runId,
      );
    } catch (e) {
      return false;
    }
  };
  try {
    // 标记当前页面正在执行的扫描；新的扫描/续扫启动后旧扫描会在下一段检查时退出，避免同时抢滚动条
    window.__walloraActiveScanId = runId;
  } catch (e) {
    // 无法写入页面全局变量时忽略取消检测
  }

  const resolveUrl = (raw) => {
    if (!raw) return "";
    try {
      return new URL(raw, document.baseURI).toString();
    } catch (e) {
      return raw;
    }
  };

  const record = (rawUrl, alt, width, height, rect, kind) => {
    if (!rawUrl) return;
    const url = rawUrl.trim();
    if (!/^(https?:|data:image\/)/i.test(url)) return;
    if (url.length > 4000) return;
    if (seen.has(url)) return;
    seen.add(url);
    let top = Number.MAX_SAFE_INTEGER;
    let left = Number.MAX_SAFE_INTEGER;
    if (rect) {
      if (scrollTargetElement) {
        // 内部滚动容器：使用相对容器内容的绝对坐标，跨分段滚动保持稳定排序
        const containerRect = scrollTargetElement.getBoundingClientRect();
        top =
          rect.top - containerRect.top + (scrollTargetElement.scrollTop || 0);
        left =
          rect.left -
          containerRect.left +
          (scrollTargetElement.scrollLeft || 0);
      } else {
        top = rect.top + (window.scrollY || 0);
        left = rect.left + (window.scrollX || 0);
      }
    }
    rawItems.push({
      url,
      alt: (alt || "").trim().slice(0, 200),
      width: width || 0,
      height: height || 0,
      renderedWidth: Math.round(rect ? rect.width : 0),
      renderedHeight: Math.round(rect ? rect.height : 0),
      kind,
      top,
      left,
      seq: rawItems.length,
    });
  };

  const imgSource = (img) => {
    let src = img.src || img.currentSrc || "";
    if (!src || src.startsWith("data:image")) {
      const lazy =
        img.getAttribute("data-src") ||
        img.getAttribute("data-original") ||
        img.getAttribute("data-lazy-src");
      if (lazy) src = lazy;
    }
    return resolveUrl(src);
  };

  const collectImages = () => {
    document.querySelectorAll("img").forEach((img) => {
      const url = imgSource(img);
      if (!url || seen.has(url)) return;
      record(
        url,
        img.alt,
        img.naturalWidth,
        img.naturalHeight,
        img.getBoundingClientRect(),
        "img",
      );
    });
    document.querySelectorAll("a[href]").forEach((a) => {
      if (!/\.(?:jpe?g|png|gif|webp|avif|bmp|svg)(?:[?#]|$)/i.test(a.href))
        return;
      if (seen.has(a.href)) return;
      record(a.href, a.textContent, 0, 0, a.getBoundingClientRect(), "link");
    });
  };

  const collectBackgrounds = () => {
    document.querySelectorAll("*").forEach((el) => {
      const bg = getComputedStyle(el).backgroundImage;
      if (!bg || bg === "none") return;
      const m = /url\(["']?(.*?)["']?\)/.exec(bg);
      if (!m) return;
      const url = resolveUrl(m[1]);
      if (!url || seen.has(url)) return;
      record(url, "", 0, 0, el.getBoundingClientRect(), "background");
    });
  };

  const doc = document.scrollingElement || document.documentElement;
  const scrollTo = (left, top) => {
    try {
      window.scrollTo({ left, top, behavior: "instant" });
    } catch (e) {
      window.scrollTo(left, top);
    }
  };

  // 查找页面内部的滚动容器：pd.qq.com 等 SPA 页面 html/body 不滚动（无滚动条），
  // 内容放在内部 overflow-y: auto/scroll 的容器里；此时自动分段扫描应滚动该容器。
  const findInnerScrollContainer = () => {
    const vw = window.innerWidth || document.documentElement.clientWidth || 0;
    const vh = window.innerHeight || document.documentElement.clientHeight || 0;
    if (vw <= 0 || vh <= 0) return null;
    let best = null;
    let bestScore = 0;
    for (const el of document.querySelectorAll("*")) {
      if (!el || el === doc || el === document.documentElement) {
        continue;
      }
      const tag = el.tagName;
      if (
        tag === "INPUT" ||
        tag === "TEXTAREA" ||
        tag === "SELECT" ||
        tag === "IFRAME"
      ) {
        continue;
      }
      const clientH = el.clientHeight;
      const clientW = el.clientWidth;
      if (clientH < 120 || clientW < 120) continue;
      const sh = el.scrollHeight;
      if (sh <= clientH + 8) continue;
      const style = getComputedStyle(el);
      const overflowY = style.overflowY;
      const nativeOverflow =
        overflowY === "auto" ||
        overflowY === "scroll" ||
        overflowY === "overlay";
      // 有些虚拟列表容器用 overflow: hidden 隐藏滚动条，仍可通过 scrollTop 编程滚动
      const hiddenOverflow = overflowY === "hidden" && sh - clientH >= 200;
      if (!nativeOverflow && !hiddenOverflow) {
        continue;
      }
      if (
        style.display === "none" ||
        style.visibility === "hidden" ||
        Number(style.opacity) === 0
      ) {
        continue;
      }
      const rect = el.getBoundingClientRect();
      const visibleW = Math.max(
        0,
        Math.min(rect.right, vw) - Math.max(rect.left, 0),
      );
      const visibleH = Math.max(
        0,
        Math.min(rect.bottom, vh) - Math.max(rect.top, 0),
      );
      if (visibleW < 80 || visibleH < 80) continue;
      let imgCount = 0;
      try {
        imgCount = el.querySelectorAll("img").length;
      } catch (e) {
        imgCount = 0;
      }
      const range = Math.min(sh - clientH, 20000);
      const score =
        visibleW * visibleH + Math.min(imgCount, 40) * 60000 + range * 20;
      if (score > bestScore) {
        bestScore = score;
        best = el;
      }
    }
    return best;
  };

  const htmlOverflowY = getComputedStyle(document.documentElement).overflowY;
  const bodyOverflowY = document.body
    ? getComputedStyle(document.body).overflowY
    : "";
  const windowOverflowLocked =
    htmlOverflowY === "hidden" ||
    htmlOverflowY === "clip" ||
    bodyOverflowY === "hidden" ||
    bodyOverflowY === "clip";
  const windowScrollable =
    !windowOverflowLocked && doc.scrollHeight > window.innerHeight + 8;
  const innerContainer = windowScrollable ? null : findInnerScrollContainer();
  const useInnerScroll = Boolean(innerContainer);
  scrollTargetElement = innerContainer || null;
  const getScrollHeight = () =>
    useInnerScroll ? innerContainer.scrollHeight : doc.scrollHeight;
  const getViewportHeight = () =>
    useInnerScroll ? innerContainer.clientHeight : window.innerHeight;
  const getScrollTop = () =>
    useInnerScroll ? innerContainer.scrollTop : window.scrollY || 0;
  const applyScrollTop = (top) => {
    if (useInnerScroll) {
      try {
        innerContainer.scrollTo({
          left: innerContainer.scrollLeft || 0,
          top,
          behavior: "instant",
        });
      } catch (e) {
        innerContainer.scrollTop = top;
      }
    } else {
      scrollTo(0, top);
    }
  };

  const originalX = window.scrollX || 0;
  const originalY = getScrollTop();
  const viewportHeight = getViewportHeight();
  const stepPx = Math.max(240, Math.round(viewportHeight * 0.85));
  const maxDuration = 15000;
  const maxSteps = 300;
  collectImages();
  collectBackgrounds();

  // 初次扫描（重扫）从页面顶部开始，结束后恢复原滚动位置；
  // 继续扫描从上次扫描最后视口的顶部接续向下；
  // fromCurrent（从此处扫）从页面当前滚动位置开始向下扫描。
  // 继续扫描与从此处扫结束后停留在本次扫描到的位置（不跳回起点），方便确认方向并接着向下扫。
  const fromCurrent = Boolean(options && options.fromCurrent);
  const resumeFrom =
    !fromCurrent && options && Number(options.resumeFrom) > 0
      ? Number(options.resumeFrom)
      : 0;
  const keepScrollPosition = fromCurrent || resumeFrom > 0;
  const maxInitialY = Math.max(0, getScrollHeight() - viewportHeight);
  let initialY = 0;
  if (fromCurrent) {
    initialY = Math.max(0, Math.min(Math.round(originalY), maxInitialY));
  } else if (resumeFrom > 0) {
    initialY = Math.max(
      0,
      Math.min(Math.floor(resumeFrom - viewportHeight), maxInitialY),
    );
  }
  let reachedBottom = false;
  let stoppedByTime = false;
  applyScrollTop(initialY);
  await sleep(resumeFrom > 0 || fromCurrent ? 160 : 140);
  if (isCancelled()) return cancelledResult();
  collectImages();
  let y = initialY;
  let step = 0;
  const scanDown = async () => {
    while (step < maxSteps) {
      if (isCancelled()) return false;
      const maxY = Math.max(0, getScrollHeight() - viewportHeight);
      if (y >= maxY) return true;
      if (Date.now() - startedAt >= maxDuration) {
        stoppedByTime = true;
        return false;
      }
      y = Math.min(maxY, y + stepPx);
      applyScrollTop(y);
      await sleep(120);
      if (isCancelled()) return false;
      collectImages();
      step++;
    }
    return false;
  };
  reachedBottom = await scanDown();
  if (isCancelled()) return cancelledResult();
  if (reachedBottom && getScrollHeight() > viewportHeight) {
    // 已到底部：等待懒加载/无限滚动/虚拟列表追加新内容（连续两次高度不变才认为到底）；
    // 若可滚动高度继续增长则接着向下扫描（受 15 秒 / 300 段上限约束）。
    let stableChecks = 0;
    for (;;) {
      if (step >= maxSteps || Date.now() - startedAt >= maxDuration) break;
      const beforeHeight = getScrollHeight();
      await sleep(400);
      if (isCancelled()) return cancelledResult();
      collectImages();
      const afterHeight = getScrollHeight();
      if (afterHeight <= beforeHeight + 8) {
        stableChecks++;
        if (stableChecks >= 2) break;
        continue;
      }
      stableChecks = 0;
      reachedBottom = false;
      reachedBottom = await scanDown();
      if (isCancelled()) return cancelledResult();
      if (!reachedBottom) break;
    }
  }
  if (!reachedBottom) {
    const maxY = Math.max(0, getScrollHeight() - viewportHeight);
    if (!stoppedByTime && y >= maxY) reachedBottom = true;
  }
  collectBackgrounds();
  if (isCancelled()) return cancelledResult();
  const totalHeight = Math.max(getScrollHeight(), viewportHeight);
  const scannedUntil = Math.min(totalHeight, y + viewportHeight);
  if (!keepScrollPosition) {
    if (useInnerScroll) {
      applyScrollTop(originalY);
    } else {
      scrollTo(originalX, originalY);
    }
  }
  try {
    if (window.__walloraActiveScanId === runId) {
      delete window.__walloraActiveScanId;
    }
  } catch (e) {
    // ignore
  }

  const rowOf = (item) => Math.floor(item.top / 12);
  rawItems.sort((a, b) => {
    const rowDiff = rowOf(a) - rowOf(b);
    if (rowDiff !== 0) return rowDiff;
    if (a.left !== b.left) return a.left - b.left;
    return a.seq - b.seq;
  });
  const items = rawItems
    .slice(0, 800)
    .map(({ top, left, seq, ...item }) => item);
  return {
    pageUrl: location.href,
    pageTitle: cleanTitle(document.title),
    items,
    truncated: !reachedBottom,
    totalHeight: Math.round(totalHeight),
    scannedUntil: Math.round(scannedUntil),
    scrollMode: useInnerScroll ? "inner" : "window",
  };
}

async function scan(options = {}) {
  const continueScan = Boolean(options && options.continueScan);
  const fromCurrent = Boolean(options && options.fromCurrent);
  if (continueScan && (state.scanning || state.scanResumeFrom == null)) {
    return;
  }
  if (fromCurrent && (state.busy || state.scanning)) return;
  const appendMode = continueScan || fromCurrent;
  const token = ++scanToken;
  const previousPageUrl = state.pageUrl;
  const previousSelected = new Set(state.selected);
  const resumeFrom = continueScan ? state.scanResumeFrom : null;
  state.scanning = true;
  clearResult();
  if (appendMode) {
    els.pageSummary.textContent = continueScan
      ? "正在继续向下扫描页面图片…"
      : "正在从此处向下扫描页面图片…";
  } else {
    state.images = [];
    state.filtered = [];
    state.selected = new Set();
    state.scanTruncated = false;
    state.scanResumeFrom = null;
    state.busy = false;
    state.busyKind = null;
    renderGrid();
    updateFooter();
    els.pageSummary.textContent = "正在扫描页面图片…";
  }
  updateContinueButton();
  try {
    let tab = null;
    if (FIXED_TAB_ID != null) {
      tab = await chrome.tabs.get(FIXED_TAB_ID).catch(() => null);
      if (!tab || tab.id == null) {
        throw new Error("目标标签页已关闭，请重新点击扩展图标打开面板");
      }
    } else {
      const [activeTab] = await chrome.tabs.query({
        active: true,
        currentWindow: true,
      });
      tab = activeTab || null;
      if (!tab || tab.id == null) {
        throw new Error("未找到当前标签页");
      }
    }
    state.tabId = tab.id;
    const scanArgs = continueScan
      ? resumeFrom != null
        ? [{ resumeFrom }]
        : []
      : fromCurrent
        ? [{ fromCurrent: true }]
        : [];
    const results = await chrome.scripting.executeScript({
      target: { tabId: tab.id },
      func: scanPageImages,
      args: scanArgs,
    });
    const data = results && results[0] ? results[0].result : null;
    if (token !== scanToken) return;
    if (!data) {
      throw new Error("无法读取页面内容（仅支持普通 http/https 网页）");
    }
    const samePage = Boolean(
      previousPageUrl && data.pageUrl === previousPageUrl,
    );
    const incoming = normalizeScannedItems(data.items || []);
    state.scanTruncated = Boolean(data.truncated);
    const nextResume = Number(data.scannedUntil);
    state.scanResumeFrom =
      data.truncated && Number.isFinite(nextResume)
        ? Math.max(0, Math.round(nextResume))
        : null;
    if (appendMode && samePage && state.images.length > 0) {
      // 继续扫描 / 从此处扫描：保留已扫描列表与勾选，仅追加新发现的图片。
      const existing = new Set(state.images.map((item) => item.url));
      const additions = incoming.filter((item) => !existing.has(item.url));
      state.images = state.images.concat(additions);
      state.pageTitle =
        cleanPageTitle(data.pageTitle || "") || state.pageTitle || "";
      applyFilters();
      const modeLabel = continueScan ? "继续向下扫描" : "从此处向下扫描";
      const addedNote =
        additions.length > 0
          ? `，新增 ${additions.length} 张`
          : "，没有发现新图片";
      const reachedNote = data.truncated
        ? "，已停在扫描位置，可继续向下扫"
        : "，已到页面底部";
      showResult(`${modeLabel}完成${addedNote}${reachedNote}`, "ok");
    } else {
      state.pageUrl = data.pageUrl;
      state.pageTitle = cleanPageTitle(data.pageTitle || "");
      state.images = incoming;
      // 同一页面重新扫描时保留仍存在的勾选项（失败条目可直接重试推送）；切换页面则清空。
      const nextSelected = new Set();
      if (samePage) {
        const available = new Set(state.images.map((item) => item.url));
        for (const url of previousSelected) {
          if (available.has(url)) nextSelected.add(url);
        }
      }
      state.selected = nextSelected;
      applyFilters();
    }
  } catch (e) {
    if (token !== scanToken) return;
    if (appendMode && state.images.length > 0) {
      updateSummary();
      const modeLabel = continueScan ? "继续向下扫描" : "从此处向下扫描";
      showResult(`${modeLabel}失败：${e.message || e}`, "error");
    } else {
      state.images = [];
      state.filtered = [];
      state.selected = new Set();
      state.scanTruncated = false;
      state.scanResumeFrom = null;
      renderGrid();
      updateFooter();
      els.pageSummary.textContent = e.message || "扫描失败";
    }
  } finally {
    if (token === scanToken) {
      state.scanning = false;
      updateContinueButton();
      updateFooter();
    }
  }
}

/** 「继续」仅在上次扫描因页面过长未到底部时显示；「从此处扫」在扫描/推送中禁用。 */
function updateContinueButton() {
  if (els.continueScanBtn) {
    const show = Boolean(state.scanTruncated && state.scanResumeFrom != null);
    els.continueScanBtn.hidden = !show;
    els.continueScanBtn.disabled = state.scanning || state.busy;
  }
  if (els.scanHereBtn) {
    els.scanHereBtn.disabled = state.scanning || state.busy;
  }
  if (els.clearResultsBtn) {
    els.clearResultsBtn.disabled =
      state.scanning || state.busy || state.images.length === 0;
  }
}

/** 扫描结果按共享规则表升级图片地址（如 X 的 name=small → name=large），升级后去重。 */
function normalizeScannedItems(items) {
  const seen = new Set();
  const out = [];
  for (const item of items) {
    if (!item || !item.url) continue;
    const url = normalizeImageUrl(item.url);
    if (seen.has(url)) continue;
    seen.add(url);
    out.push({ ...item, url });
  }
  return out;
}

// ------------------------------------------------------------------ 筛选与布局

/** 从 URL 推断图片格式（支持 ?format=jpg 之类 CDN 参数与 data:image/...）。 */
function imageTypeOf(url) {
  const raw = url || "";
  let ext = "";
  const param = /[?&](?:format|fm)=([a-z0-9]+)/i.exec(raw);
  if (param) {
    ext = param[1].toLowerCase();
  } else {
    const clean = raw.split(/[?#]/)[0].toLowerCase();
    const dot = clean.lastIndexOf(".");
    ext = dot >= 0 ? clean.slice(dot + 1) : "";
  }
  if (ext === "jpeg") return "jpg";
  if (["jpg", "png", "gif", "webp", "bmp", "avif", "svg"].includes(ext))
    return ext;
  if (raw.startsWith("data:image/")) {
    const m = /^data:image\/([a-z0-9+.-]+)/i.exec(raw);
    const t = m ? m[1].toLowerCase() : "";
    if (t === "svg+xml") return "svg";
    return t === "jpeg" ? "jpg" : t || "other";
  }
  return "other";
}

function typeLabel(type) {
  return type === "other" ? "IMG" : type.toUpperCase();
}

function effectiveWidth(item) {
  return item.width || item.renderedWidth || 0;
}

function effectiveHeight(item) {
  return item.height || item.renderedHeight || 0;
}

function escapeRegExp(text) {
  return text.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
}

/**
 * 过滤规则：空白分隔的多个词；普通词按不区分大小写正则匹配 URL/描述（非法正则按字面量处理），
 * 以 "-" 开头的词为排除项；多个包含项之间为「或」，排除项全部生效。
 */
function compileRule(rule) {
  const includes = [];
  const excludes = [];
  for (const token of (rule || "").trim().split(/\s+/)) {
    if (!token) continue;
    const neg = token.startsWith("-") && token.length > 1;
    const raw = neg ? token.slice(1) : token;
    let re;
    try {
      re = new RegExp(raw, "i");
    } catch (e) {
      re = new RegExp(escapeRegExp(raw), "i");
    }
    (neg ? excludes : includes).push(re);
  }
  return { includes, excludes };
}

function matchesSize(item) {
  const mode = state.filters.sizeMode;
  if (mode === "all") return true;
  const w = effectiveWidth(item);
  const h = effectiveHeight(item);
  const maxSide = Math.max(w, h);
  if (mode === "small") return maxSide > 0 && maxSide <= 200;
  if (mode === "medium") return maxSide > 200 && maxSide <= 800;
  if (mode === "large") return maxSide > 800;
  if (mode === "atleast") {
    const minW = state.filters.atLeastW || 0;
    const minH = state.filters.atLeastH || 0;
    if (minW === 0 && minH === 0) return true;
    return w >= minW && h >= minH;
  }
  return true;
}

function onFiltersChanged() {
  applyFilters();
}

function applyStoredSizeFilter(saved) {
  if (!saved || typeof saved !== "object") return;
  const modes = ["all", "small", "medium", "large", "atleast"];
  const mode = modes.includes(saved.mode) ? saved.mode : "all";
  state.filters.sizeMode = mode;
  state.filters.atLeastW = Number(saved.atLeastW) || 0;
  state.filters.atLeastH = Number(saved.atLeastH) || 0;
  const radio = document.querySelector(
    `input[name="sizeMode"][value="${mode}"]`,
  );
  if (radio) radio.checked = true;
  els.atLeastW.value = state.filters.atLeastW || "";
  els.atLeastH.value = state.filters.atLeastH || "";
  els.atLeastRow.hidden = mode !== "atleast";
}

function saveSizeFilter() {
  void chrome.storage.local.set({
    walloraSizeFilter: {
      mode: state.filters.sizeMode,
      atLeastW: state.filters.atLeastW,
      atLeastH: state.filters.atLeastH,
    },
  });
}

function resetFilters() {
  state.filters = {
    rule: "",
    sizeMode: "all",
    atLeastW: 0,
    atLeastH: 0,
    type: "all",
  };
  els.ruleFilter.value = "";
  els.atLeastW.value = "";
  els.atLeastH.value = "";
  els.atLeastRow.hidden = true;
  const sizeAll = document.querySelector('input[name="sizeMode"][value="all"]');
  if (sizeAll) sizeAll.checked = true;
  const typeAll = document.querySelector(
    'input[name="typeFilter"][value="all"]',
  );
  if (typeAll) typeAll.checked = true;
  const layoutDefault = document.querySelector(
    'input[name="layout"][value="square"]',
  );
  if (layoutDefault) layoutDefault.checked = true;
  setLayout("square");
  void chrome.storage.local.set({ walloraLayout: state.layout });
  closeAllMenus();
  saveSizeFilter();
  applyFilters();
  showResult("已清除筛选并恢复默认布局", "ok");
}

/** 清空当前扫描结果与勾选（不影响网页和已推送图片），便于滚动页面后用「从此处扫」重新开始。 */
function clearScanResults() {
  if (state.busy || state.scanning) return;
  ++scanToken;
  state.images = [];
  state.filtered = [];
  state.selected = new Set();
  state.scanTruncated = false;
  state.scanResumeFrom = null;
  state.scanning = false;
  clearResult();
  els.result.title = "";
  renderGrid();
  updateFooter();
  updateContinueButton();
  els.pageSummary.textContent =
    "已清除扫描结果，可手动滚动页面后点「从此处扫」";
}

function applyFilters() {
  const { rule, type } = state.filters;
  const { includes, excludes } = compileRule(rule);
  state.filtered = state.images.filter((item) => {
    const haystack = `${item.url || ""} ${item.alt || ""}`;
    if (includes.length > 0 && !includes.some((re) => re.test(haystack)))
      return false;
    if (excludes.some((re) => re.test(haystack))) return false;
    if (type !== "all" && imageTypeOf(item.url) !== type) return false;
    return matchesSize(item);
  });
  const visible = new Set(state.filtered.map((item) => item.url));
  for (const url of Array.from(state.selected)) {
    if (!visible.has(url)) state.selected.delete(url);
  }
  updatePillLabels();
  updateSummary();
  renderGrid();
  updateFooter();
}

function updatePillLabels() {
  const { sizeMode, type, rule } = state.filters;
  els.sizePillText.textContent =
    sizeMode === "all" ? "尺寸" : `尺寸 · ${SIZE_LABELS[sizeMode]}`;
  els.sizePill.classList.toggle("active", sizeMode !== "all");
  els.typePillText.textContent =
    type === "all" ? "类型" : `类型 · ${TYPE_LABELS[type]}`;
  els.typePill.classList.toggle("active", type !== "all");
  els.layoutPillText.textContent = `布局 · ${LAYOUT_LABELS[state.layout] || "方形"}`;
  els.layoutPill.classList.toggle("active", state.layout !== "square");
  const hasRule = Boolean((rule || "").trim());
  els.urlPillText.textContent = hasRule ? "网址 · 已筛选" : "网址";
  els.urlPill.classList.toggle("active", hasRule);
  if (els.clearFiltersBtn) {
    els.clearFiltersBtn.disabled = !(
      sizeMode !== "all" ||
      type !== "all" ||
      hasRule ||
      state.layout !== "square"
    );
  }
}

function updateSummary() {
  if (state.images.length === 0) {
    if (
      !els.pageSummary.textContent ||
      els.pageSummary.textContent === "正在扫描页面图片…"
    ) {
      els.pageSummary.textContent = state.scanTruncated
        ? "页面过长，扫描未到底部，未找到可推送的图片"
        : "当前页面没有找到可推送的图片";
    }
    return;
  }
  let domain = "";
  try {
    domain = new URL(state.pageUrl).hostname.replace(/^www\./, "");
  } catch (e) {
    domain = "";
  }
  const total = state.images.length;
  const shown = state.filtered.length;
  const countText =
    shown === total
      ? `找到 ${total} 张图片`
      : `找到 ${total} 张图片 · 筛选后 ${shown} 张`;
  const truncatedNote = state.scanTruncated
    ? " · 页面过长，仅扫描到部分内容"
    : "";
  els.pageSummary.textContent = `${
    domain ? `域名 ${domain} · ` : ""
  }${countText}${truncatedNote}`;
}

function setLayout(layout) {
  state.layout = LAYOUT_CLASSES[layout] ? layout : "square";
  els.imageGrid.classList.remove(
    "layout-square",
    "layout-wide",
    "layout-tall",
    "layout-list",
  );
  els.imageGrid.classList.add(LAYOUT_CLASSES[state.layout]);
  const radio = document.querySelector(
    `input[name="layout"][value="${state.layout}"]`,
  );
  if (radio) radio.checked = true;
}

function toggleSelectAll() {
  if (state.filtered.length === 0) return;
  const allSelected = state.filtered.every((item) =>
    state.selected.has(item.url),
  );
  if (allSelected) {
    state.filtered.forEach((item) => state.selected.delete(item.url));
  } else {
    state.filtered.forEach((item) => state.selected.add(item.url));
  }
  renderGrid();
  updateFooter();
}

// ------------------------------------------------------------------ 渲染

function sizeText(item) {
  const w = effectiveWidth(item);
  const h = effectiveHeight(item);
  if (!w && !h) return "尺寸未知";
  return `${w || "?"}×${h || "?"}`;
}

function toggleItem(item, card, check) {
  if (state.selected.has(item.url)) {
    state.selected.delete(item.url);
  } else {
    state.selected.add(item.url);
  }
  const nowSelected = state.selected.has(item.url);
  card.classList.toggle("selected", nowSelected);
  card.setAttribute("aria-checked", String(nowSelected));
  check.checked = nowSelected;
  updateFooter();
}

function createCard(item) {
  const selected = state.selected.has(item.url);
  const card = document.createElement("div");
  card.className = "card";
  card.classList.toggle("selected", selected);
  card.tabIndex = 0;
  card.setAttribute("role", "checkbox");
  card.setAttribute("aria-checked", String(selected));
  card.title = item.url;

  const media = document.createElement("div");
  media.className = "media";

  const img = document.createElement("img");
  img.className = "thumb";
  img.decoding = "async";
  img.alt = item.alt || "";
  img.src = item.url;
  img.addEventListener("error", () => {
    card.classList.add("broken");
  });

  const check = document.createElement("input");
  check.type = "checkbox";
  check.className = "check";
  check.checked = selected;
  check.tabIndex = -1;
  check.addEventListener("click", (ev) => {
    ev.stopPropagation();
    toggleItem(item, card, check);
  });

  const actions = document.createElement("div");
  actions.className = "card-actions";
  const openBtn = document.createElement("button");
  openBtn.type = "button";
  openBtn.className = "card-action";
  openBtn.title = "在新标签页打开";
  openBtn.setAttribute("aria-label", "在新标签页打开");
  openBtn.innerHTML =
    '<svg viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6"></path><polyline points="15 3 21 3 21 9"></polyline><line x1="10" y1="14" x2="21" y2="3"></line></svg>';
  openBtn.addEventListener("click", (ev) => {
    ev.stopPropagation();
    openItemInNewTab(item);
  });
  const dlBtn = document.createElement("button");
  dlBtn.type = "button";
  dlBtn.className = "card-action";
  dlBtn.title = "下载到本地";
  dlBtn.setAttribute("aria-label", "下载到本地");
  dlBtn.innerHTML =
    '<svg viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"></path><polyline points="7 10 12 15 17 10"></polyline><line x1="12" y1="15" x2="12" y2="3"></line></svg>';
  dlBtn.addEventListener("click", (ev) => {
    ev.stopPropagation();
    void downloadSingle(item);
  });
  actions.append(openBtn, dlBtn);

  const badges = document.createElement("div");
  badges.className = "badges";
  const pillSize = document.createElement("span");
  pillSize.className = "badge-pill";
  pillSize.textContent = sizeText(item);
  const pillType = document.createElement("span");
  pillType.className = "badge-pill";
  pillType.textContent = typeLabel(imageTypeOf(item.url));
  badges.append(pillSize, pillType);
  media.append(img, check, actions, badges);

  if (state.layout === "list") {
    const caption = document.createElement("div");
    caption.className = "caption";
    const title = document.createElement("span");
    title.className = "caption-title";
    title.textContent = item.alt || imageFileName(item.url);
    const sub = document.createElement("span");
    sub.className = "caption-sub";
    sub.textContent = item.url;
    caption.append(title, sub);
    card.append(media, caption);
  } else {
    const meta = document.createElement("div");
    meta.className = "meta";
    meta.textContent = item.alt || imageFileName(item.url);
    card.append(media, meta);
  }

  card.addEventListener("click", () => toggleItem(item, card, check));
  card.addEventListener("keydown", (ev) => {
    if (ev.target !== card) return;
    if (ev.key === " " || ev.key === "Enter") {
      ev.preventDefault();
      toggleItem(item, card, check);
    }
  });
  return card;
}

function renderGrid() {
  els.imageGrid.textContent = "";
  if (state.filtered.length === 0) {
    const empty = document.createElement("div");
    empty.className = "empty";
    empty.textContent =
      state.images.length === 0 ? "没有可显示的图片" : "没有符合筛选条件的图片";
    els.imageGrid.appendChild(empty);
    return;
  }
  for (const item of state.filtered) {
    els.imageGrid.appendChild(createCard(item));
  }
}

function updateFooter() {
  const count = state.selected.size;
  els.pushSelected.textContent =
    state.busyKind === "push" ? "推送中…" : `推送到 Wallora（${count}）`;
  els.pushSelected.disabled = state.busy || count === 0;
  els.saveLocal.textContent =
    state.busyKind === "save" ? "保存中…" : `保存到本地（${count}）`;
  els.saveLocal.disabled = state.busy || count === 0;
  const allSelected =
    state.filtered.length > 0 &&
    state.filtered.every((item) => state.selected.has(item.url));
  els.selectAll.textContent = allSelected ? "取消全选" : "全选";
  els.selectAll.disabled = state.busy || state.filtered.length === 0;
  updateContinueButton();
}

// ------------------------------------------------------------------ 本地保存 / 新标签页打开

const CONTENT_TYPE_EXT = {
  "image/jpeg": "jpg",
  "image/jpg": "jpg",
  "image/png": "png",
  "image/gif": "gif",
  "image/webp": "webp",
  "image/avif": "avif",
  "image/svg+xml": "svg",
  "image/bmp": "bmp",
};

function sanitizeFileName(name) {
  const cleaned = String(name || "image")
    .replace(/[\\/:*?"<>|]+/g, "_")
    .replace(/\s+/g, " ")
    .trim()
    .slice(0, 120);
  return cleaned || "image";
}

function ensureImageExtension(name, contentType, url) {
  const clean = sanitizeFileName(name);
  if (/\.(?:jpe?g|png|gif|webp|avif|svg|bmp)$/i.test(clean)) return clean;
  const type = String(contentType || "")
    .split(";")[0]
    .trim()
    .toLowerCase();
  let ext = CONTENT_TYPE_EXT[type];
  if (!ext) {
    const guessed = imageTypeOf(url);
    ext = guessed === "other" ? "jpg" : guessed;
  }
  return `${clean}.${ext}`;
}

async function captureBytesInPage(item) {
  if (state.tabId == null) return null;
  try {
    const results = await chrome.scripting.executeScript({
      target: { tabId: state.tabId },
      func: captureImageBytes,
      args: [item.url],
    });
    return results && results[0] ? results[0].result : null;
  } catch (e) {
    return null;
  }
}

async function downloadItemToLocal(item) {
  const captured = await captureBytesInPage(item);
  const baseName = item.alt || imageFileName(item.url);
  const filename =
    "Wallora/" +
    ensureImageExtension(
      baseName,
      captured ? captured.contentType : "",
      item.url,
    );
  if (captured && captured.base64) {
    const type = captured.contentType || guessImageType(item.url);
    const dataUrl = `data:${type};base64,${captured.base64}`;
    try {
      await chrome.downloads.download({
        url: dataUrl,
        filename,
        conflictAction: "uniquify",
        saveAs: false,
      });
      return;
    } catch (e) {
      // data URL 下载失败时回退到原始地址
    }
  }
  await chrome.downloads.download({
    url: item.url,
    filename,
    conflictAction: "uniquify",
    saveAs: false,
  });
}

function openItemInNewTab(item) {
  if (!/^https?:/i.test(item.url)) {
    showResult("该图片地址不支持在新标签页打开", "warn");
    return;
  }
  void chrome.tabs.create({ url: item.url });
}

async function downloadSingle(item) {
  showResult(`正在保存：${item.alt || imageFileName(item.url)}`, "");
  try {
    await downloadItemToLocal(item);
    showResult("已保存到本地下载目录（Wallora 文件夹）", "ok");
  } catch (e) {
    showResult(`保存失败：${e.message || e}`, "error");
  }
}

async function saveSelectedLocal() {
  if (state.busy) return;
  if (state.selected.size === 0) {
    showResult("请先勾选要保存的图片", "warn");
    return;
  }
  if (state.tabId == null) return;
  const picked = state.filtered.filter((item) => state.selected.has(item.url));
  state.busy = true;
  state.busyKind = "save";
  updateFooter();
  showResult(`正在保存 ${picked.length} 张图片到本地…`, "");
  let ok = 0;
  let failed = 0;
  for (const item of picked) {
    try {
      await downloadItemToLocal(item);
      ok++;
    } catch (e) {
      failed++;
    }
  }
  state.busy = false;
  state.busyKind = null;
  updateFooter();
  if (failed > 0) {
    showResult(`已开始保存 ${ok} 张，失败 ${failed} 张`, "warn");
  } else {
    showResult(
      `已开始保存 ${ok} 张到本地（浏览器下载栏 → Wallora 文件夹）`,
      "ok",
    );
  }
}

// ------------------------------------------------------------------ 推送

const CAPTURE_CONCURRENCY = 6;

/**
 * 并发在页面上下文抓取图片字节（单张失败自动回退 URL 模式），返回 index -> 文件 的 Map。
 * 逐张串行抓取 100 张会非常慢，并发上限 6 可显著缩短推送前耗时，并持续更新进度。
 */
async function capturePickedFiles(picked, tabId) {
  const files = new Map();
  const total = picked.length;
  if (total === 0) return files;
  let nextIndex = 0;
  let done = 0;
  const worker = async () => {
    while (nextIndex < total) {
      const i = nextIndex++;
      const item = picked[i];
      let captured = null;
      try {
        const results = await chrome.scripting.executeScript({
          target: { tabId },
          func: captureImageBytes,
          args: [item.url],
        });
        captured = results && results[0] ? results[0].result : null;
      } catch (e) {
        captured = null;
      }
      if (captured && captured.base64) {
        files.set(i, {
          bytes: base64ToBytes(captured.base64),
          type: captured.contentType || guessImageType(item.url),
          name: imageFileName(item.url),
        });
      }
      done++;
      if (done === total || done % 5 === 0) {
        showResult(`正在抓取图片字节 ${done}/${total}…`, "");
      }
    }
  };
  const concurrency = Math.min(CAPTURE_CONCURRENCY, total);
  await Promise.all(Array.from({ length: concurrency }, () => worker()));
  return files;
}

async function pushSelected() {
  if (state.busy || state.selected.size === 0) {
    if (state.selected.size === 0) showResult("请先勾选要推送的图片", "warn");
    return;
  }
  if (state.tabId == null) return;
  const changed =
    normalizeServerUrl(els.serverUrl.value) !== state.settings.serverUrl ||
    els.token.value.trim() !== state.settings.token;
  if (changed) {
    const ok = await saveSettings(true);
    if (!ok) return;
  }
  if (!state.settings.token) {
    openSettings(true);
    showResult("请先填写并保存管理员访问令牌", "warn");
    return;
  }
  const picked = state.filtered.filter((item) => state.selected.has(item.url));
  state.busy = true;
  state.busyKind = "push";
  updateFooter();
  showResult(`正在抓取并推送 ${picked.length} 张图片…`, "");
  try {
    const capturedAt = new Date().toISOString();
    const version = chrome.runtime.getManifest().version;
    const manifestItems = picked.map((item) => ({
      originalUrl: item.url,
      pageUrl: state.pageUrl,
      pageTitle: state.pageTitle || undefined,
      alt: item.alt || undefined,
      naturalWidth: item.width || undefined,
      naturalHeight: item.height || undefined,
      referrer: state.pageUrl,
      capturedAt,
      extensionVersion: version,
    }));
    const files = await capturePickedFiles(picked, state.tabId);
    showResult(
      `正在上传并入库 ${picked.length} 张图片（服务端处理中，请稍候）…`,
      "",
    );
    const data = await postPush(
      state.settings.serverUrl,
      state.settings.token,
      manifestItems,
      files,
    );
    const batch = data.batch || {};
    const failedCount = batch.failed || 0;
    const failures = Array.isArray(data.failures) ? data.failures : [];
    let clearedCount = 0;
    let keptFailedCount = 0;
    // 提交完成后自动取消已成功/已跳过项的勾选，仅保留失败项，便于继续勾选下一批。
    // 失败条目通过服务端 externalId 精确匹配（bytes 模式 = 字节 SHA-256；URL 模式 = pageUrl + "\n" + originalUrl）。
    if (failedCount === 0 || failures.length > 0) {
      try {
        const failedIds = new Set(
          failures
            .map((f) => (f && f.externalId ? String(f.externalId) : ""))
            .filter(Boolean),
        );
        const urlsToClear = [];
        for (let i = 0; i < picked.length; i++) {
          const item = picked[i];
          const file = files.get(i);
          const externalId =
            file && file.bytes
              ? await sha256Hex(file.bytes)
              : await sha256Hex(`${state.pageUrl}\n${item.url}`);
          if (failedIds.has(externalId)) {
            keptFailedCount++;
          } else {
            urlsToClear.push(item.url);
          }
        }
        for (const url of urlsToClear) {
          if (state.selected.delete(url)) clearedCount++;
        }
        if (clearedCount > 0 || keptFailedCount > 0) {
          renderGrid();
          updateFooter();
        }
      } catch (hashError) {
        // 无法计算幂等键时保持现有勾选，不影响推送结果展示
        clearedCount = 0;
        keptFailedCount = 0;
      }
    }
    const reasons = summarizeFailures(failures);
    if (failures.length > 0) {
      els.result.title = failures
        .map((f) => f && f.error)
        .filter(Boolean)
        .join("\n");
    } else {
      els.result.title = "";
    }
    const selectionNotes = [];
    if (clearedCount > 0) {
      selectionNotes.push(`已取消 ${clearedCount} 张已提交项的勾选`);
    }
    if (keptFailedCount > 0) {
      selectionNotes.push(`失败项保持勾选 ${keptFailedCount} 张`);
    }
    const selectionNote = selectionNotes.length
      ? `；${selectionNotes.join("，")}`
      : "";
    showResult(
      `已推送：新入队 ${data.queued ?? 0}，重复跳过 ${data.duplicates ?? 0}；入库 ${batch.stored ?? 0}，失败 ${failedCount}${reasons ? `（${reasons}）` : ""}${selectionNote}`,
      failedCount > 0 ? "warn" : "ok",
    );
  } catch (e) {
    showResult(`推送失败：${e.message || e}`, "error");
  } finally {
    state.busy = false;
    state.busyKind = null;
    updateFooter();
  }
}

function summarizeFailures(failures) {
  if (!Array.isArray(failures) || failures.length === 0) return "";
  const counts = new Map();
  for (const f of failures) {
    const err = String((f && f.error) || "未知原因")
      .replace(/\s+/g, " ")
      .trim();
    counts.set(err, (counts.get(err) || 0) + 1);
  }
  return [...counts.entries()]
    .sort((a, b) => b[1] - a[1])
    .slice(0, 3)
    .map(([err, n]) => (n > 1 ? `${err} ×${n}` : err))
    .join("；");
}

function showResult(text, level) {
  els.result.textContent = text;
  els.result.className = "result" + (level ? " " + level : "");
}

function clearResult() {
  showResult("", "");
}
