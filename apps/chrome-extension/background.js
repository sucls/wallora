/* Wallora 图片采集扩展 · 后台 Service Worker：右键菜单「推送到 Wallora」、扩展图标打开侧边栏/浮动面板 */
importScripts("shared.js");

const PANEL_MODE_STORAGE_KEY = "walloraPanelMode";

/** 读取面板显示方式：sidepanel（默认，Chrome 原生侧边栏）或 popup（独立浮动窗口）。 */
async function getPanelMode() {
  try {
    const stored = await chrome.storage.local.get([PANEL_MODE_STORAGE_KEY]);
    return stored[PANEL_MODE_STORAGE_KEY] === "popup" ? "popup" : "sidepanel";
  } catch (e) {
    return "sidepanel";
  }
}

/**
 * 侧边栏模式下让 Chrome 原生接管扩展图标点击（直接打开侧边栏，不会丢失用户手势）；
 * 浮动面板模式下关闭该行为，改由 chrome.action.onClicked 打开独立弹窗窗口。
 */
async function syncPanelBehavior() {
  if (!chrome.sidePanel || !chrome.sidePanel.setPanelBehavior) return;
  const mode = await getPanelMode();
  try {
    await chrome.sidePanel.setPanelBehavior({
      openPanelOnActionClick: mode === "sidepanel",
    });
  } catch (e) {
    // 旧版 Chrome 不支持 setPanelBehavior 时忽略
  }
}

syncPanelBehavior();
chrome.runtime.onStartup.addListener(syncPanelBehavior);

chrome.runtime.onInstalled.addListener(() => {
  void syncPanelBehavior();
  chrome.contextMenus.removeAll(() => {
    chrome.contextMenus.create({
      id: "wallora-push-image",
      title: "推送到 Wallora",
      contexts: ["image"],
    });
  });
});

chrome.storage.onChanged.addListener((changes, areaName) => {
  if (areaName !== "local" || !changes[PANEL_MODE_STORAGE_KEY]) return;
  void syncPanelBehavior();
});

const FLOATING_WINDOW_KEY = "walloraFloatingWindowId";

function sessionStorageAvailable() {
  return Boolean(chrome.storage && chrome.storage.session);
}

/** 浮动面板模式：点击扩展图标打开独立 popup 窗口，并绑定当前网页标签页（tabId）。 */
chrome.action.onClicked.addListener(async (tab) => {
  if (!tab || tab.id == null) return;
  try {
    const mode = await getPanelMode();
    if (mode !== "popup") return; // 侧边栏模式由 setPanelBehavior 自动打开
    const url = chrome.runtime.getURL(
      `popup.html?tabId=${tab.id}&windowId=${tab.windowId ?? ""}`,
    );
    // 已存在浮动面板窗口时复用：更新其目标标签页并聚焦。
    if (sessionStorageAvailable()) {
      const stored = await chrome.storage.session.get([FLOATING_WINDOW_KEY]);
      const winId = stored[FLOATING_WINDOW_KEY];
      if (Number.isInteger(winId)) {
        const win = await chrome.windows
          .get(winId, { populate: true })
          .catch(() => null);
        const panelTab =
          win &&
          (win.tabs || []).find(
            (t) =>
              t &&
              t.id != null &&
              String(t.url || t.pendingUrl || "").includes("popup.html"),
          );
        if (panelTab) {
          await chrome.tabs.update(panelTab.id, { url, active: true });
          await chrome.windows.update(winId, { focused: true });
          return;
        }
      }
    }
    const created = await chrome.windows.create({
      url,
      type: "popup",
      width: 700,
      height: 760,
    });
    if (created && created.id != null && sessionStorageAvailable()) {
      await chrome.storage.session
        .set({ [FLOATING_WINDOW_KEY]: created.id })
        .catch(() => {});
    }
  } catch (e) {
    console.warn("Wallora open floating panel failed:", e);
  }
});

if (chrome.windows && chrome.windows.onRemoved) {
  chrome.windows.onRemoved.addListener(async (windowId) => {
    if (!sessionStorageAvailable()) return;
    try {
      const stored = await chrome.storage.session.get([FLOATING_WINDOW_KEY]);
      if (stored[FLOATING_WINDOW_KEY] === windowId) {
        await chrome.storage.session.remove([FLOATING_WINDOW_KEY]);
      }
    } catch (e) {
      // ignore
    }
  });
}

chrome.contextMenus.onClicked.addListener(async (info, tab) => {
  if (info.menuItemId !== "wallora-push-image" || !tab || tab.id == null) {
    return;
  }
  try {
    const stored = await chrome.storage.local.get([
      "walloraServerUrl",
      "walloraToken",
    ]);
    const serverUrl = stored.walloraServerUrl || "http://localhost:17080";
    const token = stored.walloraToken || "";
    if (!token) {
      throw new Error("未配置管理员令牌，请点击扩展图标在设置中填写");
    }
    const url = normalizeImageUrl(info.srcUrl);
    let captured = null;
    try {
      const results = await chrome.scripting.executeScript({
        target: { tabId: tab.id },
        func: captureImageBytes,
        args: [url],
      });
      captured = results && results[0] ? results[0].result : null;
    } catch (e) {
      captured = null;
    }
    const pageUrl = info.pageUrl || tab.url || "";
    const manifestItems = [
      {
        originalUrl: url,
        pageUrl,
        pageTitle: cleanPageTitle(tab.title || ""),
        alt: "",
        referrer: pageUrl,
        capturedAt: new Date().toISOString(),
        extensionVersion: chrome.runtime.getManifest().version,
      },
    ];
    const files = new Map();
    if (captured && captured.base64) {
      files.set(0, {
        bytes: base64ToBytes(captured.base64),
        type: captured.contentType || guessImageType(url),
        name: imageFileName(url),
      });
    }
    await postPush(serverUrl, token, manifestItems, files);
    flashBadge("✓", "#16a34a");
  } catch (e) {
    console.warn("Wallora push failed:", e);
    flashBadge("!", "#dc2626");
  }
});

function flashBadge(text, color) {
  chrome.action.setBadgeBackgroundColor({ color });
  chrome.action.setBadgeText({ text });
  setTimeout(() => chrome.action.setBadgeText({ text: "" }), 4000);
}
