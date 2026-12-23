// UI 冒烟：用本机 Edge（Chromium 内核）无头运行，走一遍登录 → 工作台 → 图片库（详情/批量/按图源）→ 标签 → 分类 → 图源（配置说明）→ 批次（表内滚动/采集）→ 用户/角色/存储。
// 用法：ADMIN_EMAIL=... ADMIN_PASSWORD=... npm run smoke:ui
// 依赖服务端与前端开发服务器已启动（默认 http://127.0.0.1:8000，代理到 VITE_PROXY_TARGET）。
import fs from 'node:fs';
import path from 'node:path';
import { chromium } from 'playwright-core';

const baseUrl = process.env.ADMIN_WEB_URL ?? 'http://localhost:17000';
const email = process.env.ADMIN_EMAIL;
const password = process.env.ADMIN_PASSWORD;
const edgePath =
  process.env.EDGE_PATH ?? 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe';
const outDir = path.resolve('.smoke');

if (!email || !password) {
  console.error('缺少 ADMIN_EMAIL / ADMIN_PASSWORD 环境变量');
  process.exit(1);
}
fs.mkdirSync(outDir, { recursive: true });

const shot = (name) => path.join(outDir, name);
const consoleErrors = [];

function assert(condition, message) {
  if (!condition) {
    throw new Error(message);
  }
}

const browser = await chromium.launch({ executablePath: edgePath, headless: true });
try {
  const context = await browser.newContext({ viewport: { width: 1440, height: 900 }, locale: 'zh-CN' });
  const page = await context.newPage();
  page.on('console', (msg) => {
    if (msg.type() === 'error') consoleErrors.push(msg.text());
  });
  page.on('pageerror', (err) => consoleErrors.push(`pageerror: ${err.message}`));

  // 1. 登录 → 工作台
  await page.goto(`${baseUrl}/login`, { waitUntil: 'networkidle' });
  await page.screenshot({ path: shot('01-login.png') });
  await page.fill('#login-account', email);
  await page.fill('#login-password', password);
  await Promise.all([
    page.waitForURL('**/dashboard'),
    page.locator('button[type="submit"]').click(),
  ]);
  await page.waitForSelector('h1#dashboard-title');
  await page.waitForLoadState('networkidle');
  const statCards = await page.locator('.stat-card').count();
  const menuItems = await page.locator('.sider-menu .ant-menu-item').count();
  assert(statCards === 4, `工作台指标卡应为 4 张，实际 ${statCards}`);
  assert(menuItems === 14, `侧栏菜单应有 14 项，实际 ${menuItems}`);
  await page.screenshot({ path: shot('02-dashboard.png') });

  // 2. 图片库：网格、大图详情、批量栏与按图源弹窗
  await page.getByRole('menuitem', { name: /图片库/ }).click();
  await page.waitForURL('**/content/images');
  await page.waitForSelector('h1#images-title');
  await page.waitForSelector('.img-card');
  await page.waitForFunction(() =>
    [...document.querySelectorAll('.img-card-thumb img')].some((img) => img.complete && img.naturalWidth > 0),
  );
  const imageStats = await page.locator('.img-stat-card').count();
  assert(imageStats === 6, `图片库统计卡应为 6 张，实际 ${imageStats}`);
  const imagesLayout = await page.evaluate(() => {
    const content = document.querySelector('.admin-content');
    const scroller = document.querySelector('.images-scroll');
    return {
      pageOverflow: document.scrollingElement.scrollHeight - window.innerHeight,
      contentOverflow: content ? content.scrollHeight - content.clientHeight : -1,
      innerScrollable: scroller ? scroller.scrollHeight - scroller.clientHeight : -1,
    };
  });
  assert(imagesLayout.pageOverflow <= 1, `图片库不应出现全局滚动：${imagesLayout.pageOverflow}px`);
  assert(imagesLayout.contentOverflow <= 1, `图片库内容区不应整体溢出：${imagesLayout.contentOverflow}px`);
  assert(imagesLayout.innerScrollable > 0, '图片库应只在内层区域滚动');
  await page.screenshot({ path: shot('03-images.png') });

  await page.locator('.img-card').first().click();
  await page.waitForSelector('.img-detail');
  await page.waitForFunction(() => {
    const img = document.querySelector('.img-detail-preview img');
    return img && img.complete && img.naturalWidth > 0;
  });
  const detailSections = await page.locator('.detail-section').count();
  assert(detailSections >= 6, `详情抽屉应有标题/分类/状态/标签/推荐/属性等分区，实际 ${detailSections}`);
  assert(await page.locator('.detail-title-row input').isVisible(), '详情抽屉应有可编辑标题');
  assert(await page.getByRole('button', { name: /删除图片/ }).isVisible(), '详情抽屉应有删除图片按钮');
  const titleInput = page.locator('.detail-title-row input');
  const titleBeforeIdea = await titleInput.inputValue();
  await page.getByRole('button', { name: /随机命名/ }).click();
  await page.waitForFunction(
    (previous) => {
      const el = document.querySelector('.detail-title-row input');
      return el && el.value !== previous && el.value.length >= 2 && el.value.length <= 8;
    },
    titleBeforeIdea,
    { timeout: 8000 },
  );
  const titleAfterIdea = await titleInput.inputValue();
  assert(
    titleAfterIdea !== titleBeforeIdea && titleAfterIdea.length >= 2,
    `随机命名应填入新标题，实际 ${titleAfterIdea}`,
  );
  await page.screenshot({ path: shot('04-image-detail.png') });
  await page.keyboard.press('Escape');
  await page.waitForFunction(() => {
    const el = document.querySelector('.img-detail');
    return !el || el.closest('.ant-drawer')?.getAttribute('aria-hidden') === 'true' || getComputedStyle(el.closest('.ant-drawer-content-wrapper') ?? el).display === 'none';
  }).catch(() => {});

  await page.locator('.img-card .img-card-check').nth(0).click();
  await page.locator('.img-card .img-card-check').nth(1).click();
  await page.waitForSelector('.images-batch-bar');
  assert(await page.locator('.images-batch-bar').isVisible(), '勾选后应显示批量操作栏');
  assert((await page.locator('.batch-action-group').count()) === 4, '批量栏应按 可见性/状态/编辑/危险 分成四组');
  assert((await page.locator('.batch-btn-group').count()) === 3, '状态、编辑与危险动作应使用连体互斥按钮组');
  assert(await page.locator('.batch-action-btn.is-danger').isVisible(), '批量栏应有危险删除按钮');
  assert(
    (await page.locator('.batch-visibility-wrap .ant-segmented-item-selected').count()) <= 1,
    '可见性互斥组同一时刻最多只有一个选中项',
  );
  await page.screenshot({ path: shot('05-images-batch.png') });
  await page.getByRole('button', { name: /按图源批量设置/ }).click();
  await page.waitForSelector('.source-batch-form');
  assert(
    (await page.locator('[role="dialog"]').last().innerText()).includes('全部图片生效'),
    '按图源批量设置弹窗应提示影响范围',
  );
  await page.screenshot({ path: shot('06-source-batch.png') });
  await page.getByRole('button', { name: /取\s*消/ }).click();
  await page.waitForSelector('.source-batch-form', { state: 'hidden' });

  // 快捷视图互斥：状态 / 可见性 / 无标签 / 未分类 同一时刻只保留一个
  await page.locator('.img-stat-card').nth(1).click();
  await page.locator('.img-stat-card').nth(3).click();
  await page.waitForTimeout(400);
  assert((await page.locator('.img-stat-card.is-active').count()) === 1, '快捷视图应互斥，同时只高亮一张卡');
  await page.locator('.img-stat-card').nth(0).click();

  // 3. 标签管理：列表 + 新增抽屉
  await page.getByRole('menuitem', { name: /标签管理/ }).click();
  await page.waitForURL('**/content/tags');
  await page.waitForSelector('h1#tags-title');
  await page.waitForSelector('.ant-table-row');
  const tagRows = await page.locator('.ant-table-row').count();
  assert(tagRows >= 6, `标签管理应至少有 6 个标签，实际 ${tagRows}`);
  await page.screenshot({ path: shot('07-tags.png') });
  await page.getByRole('button', { name: /新增标签/ }).click();
  await page.getByText('标签名称', { exact: true }).waitFor();
  await page.screenshot({ path: shot('08-tag-form.png') });
  await page.getByRole('button', { name: /取\s*消/ }).last().click();
  await page.getByText('标签名称', { exact: true }).waitFor({ state: 'hidden' });

  // 3.5 命名词库：主题卡、词条表、预览取名、在线新增并清理词条
  await page.getByRole('menuitem', { name: /命名词库/ }).click();
  await page.waitForURL('**/content/title-lexicon');
  await page.waitForSelector('h1#title-lexicon-title');
  await page.waitForSelector('.lex-theme-card');
  await page.waitForSelector('.ant-table-row');
  const themeCards = await page
    .locator('.lex-theme-card:not(.lex-theme-card--all):not(.lex-theme-card--add)')
    .count();
  assert(themeCards >= 7, `命名词库应至少有 7 个主题，实际 ${themeCards}`);
  const lexPageOverflow = await page.evaluate(
    () => document.scrollingElement.scrollHeight - window.innerHeight,
  );
  assert(lexPageOverflow <= 1, `命名词库页不应出现全局滚动：${lexPageOverflow}px`);
  await page.locator('.lex-theme-card', { hasText: '可爱' }).first().click();
  await page.waitForTimeout(500);
  assert((await page.locator('.lex-theme-card.is-active').count()) === 1, '点击主题卡后应只高亮一张');
  await page.screenshot({ path: shot('07b-title-lexicon.png') });

  // 主题设置：关联分类（可绑一级类目或具体分类）与关联标签
  await page.locator('.lex-theme-edit-btn[aria-label="设置主题 可爱"]').click();
  await page.waitForSelector('.lex-bind-section');
  const bindSections = await page.locator('.lex-bind-section').count();
  assert(bindSections === 2, `主题设置应有关联分类与关联标签两段配置，实际 ${bindSections}`);
  const bindDrawer = page.locator('.ant-drawer').last();
  const bindText = await bindDrawer.innerText();
  assert(bindText.includes('关联分类') && bindText.includes('关联标签'), '主题设置应展示关联分类与关联标签');
  assert(
    (await bindDrawer.locator('.lex-bind-list .ant-tag').count()) >= 1,
    '已回填的可爱主题应展示关联的分类标签',
  );
  await page.screenshot({ path: shot('07d-theme-bindings.png') });
  await page.keyboard.press('Escape');
  await page.waitForSelector('.lex-bind-section', { state: 'hidden' });

  await page.getByRole('button', { name: /预览取名/ }).click();
  await page.waitForSelector('.lex-preview-item');
  const previewCount = await page.locator('.lex-preview-item').count();
  assert(previewCount >= 1, `预览取名应生成候选标题，实际 ${previewCount}`);
  await page.screenshot({ path: shot('07c-title-preview.png') });
  await page.keyboard.press('Escape');
  await page.waitForSelector('.lex-preview-item', { state: 'hidden' });
  await page.getByRole('button', { name: /新增词条/ }).click();
  const termDrawer = page.locator('.ant-drawer').last();
  await termDrawer.getByLabel('词条', { exact: true }).fill('冒烟词条');
  await termDrawer.getByRole('button', { name: /保\s*存/ }).click();
  await page.getByText('词条类型', { exact: true }).waitFor({ state: 'hidden' });
  await page.getByPlaceholder('搜索词条').fill('冒烟词条');
  await page.waitForSelector('.ant-table-row:has-text("冒烟词条")');
  await page.locator('.ant-table-row', { hasText: '冒烟词条' }).first().getByRole('button', { name: /删除/ }).click();
  await page.locator('.ant-modal-confirm-btns .ant-btn-dangerous').click();
  await page.waitForFunction(
    () => ![...document.querySelectorAll('.ant-table-row')].some((row) => row.textContent?.includes('冒烟词条')),
    null,
    { timeout: 8000 },
  );
  await page.getByPlaceholder('搜索词条').fill('');

  // 3.6 首屏精选：3 个槽位、自动模式提示、选图抽屉
  await page.getByRole('menuitem', { name: /首屏精选/ }).click();
  await page.waitForURL('**/content/home-hero');
  await page.waitForSelector('h1#home-hero-title');
  await page.waitForSelector('.home-hero-slot');
  const heroSlots = await page.locator('.home-hero-slot').count();
  assert(heroSlots >= 3, `首屏精选至少应有 3 个槽位，实际 ${heroSlots}`);
  await page.waitForSelector('.home-hero-slot.has-image img');
  assert(
    (await page.locator('.admin-page').innerText()).includes('展示规则'),
    '首屏精选页应展示展示规则说明',
  );
  const headerPick = page.locator('.home-hero-board-head button', { hasText: '选择图片' });
  if (await headerPick.isEnabled()) {
    await headerPick.click();
  } else {
    await page.locator('.home-hero-slot button', { hasText: /更\s*换/ }).first().click();
  }
  await page.waitForSelector('.home-hero-pick-card');
  const pickCards = await page.locator('.home-hero-pick-card').count();
  assert(pickCards > 0, '精选选图抽屉应展示已上架图片');
  await page.locator('.ant-drawer').last().getByRole('button', { name: /完成/ }).click();
  await page.waitForSelector('.home-hero-picker-grid', { state: 'hidden' });
  await page.screenshot({ path: shot('07d-home-hero.png') });

  // 4. 分类管理：卡片式类目 + 编辑抽屉
  await page.getByRole('menuitem', { name: /分类管理/ }).click();
  await page.waitForURL('**/content/categories');
  await page.waitForSelector('h1#categories-title');
  await page.waitForSelector('.cat-card');
  const catCards = await page.locator('.cat-card').count();
  assert(catCards >= 3, `分类管理应至少有 3 个一级类目卡片，实际 ${catCards}`);
  await page.screenshot({ path: shot('09-categories.png') });
  await page.locator('[aria-label^="编辑 "]').first().click();
  await page.getByText('检索关键词', { exact: true }).last().waitFor();
  await page.waitForTimeout(300);
  await page.screenshot({ path: shot('10-category-form.png') });
  await page.getByRole('button', { name: /取\s*消/ }).last().click();
  await page.waitForTimeout(400);

  // 5. 图源管理：列表 + 新增抽屉里的「配置说明」浮窗
  await page.getByRole('menuitem', { name: /图源管理/ }).click();
  await page.waitForURL('**/ingest/sources');
  await page.waitForSelector('h1#sources-title');
  await page.waitForSelector('.ant-table-row');
  await page.waitForLoadState('networkidle');
  await page.screenshot({ path: shot('11-sources.png') });
  await page.getByRole('button', { name: /新增图源/ }).click();
  await page.getByText('图源名称', { exact: true }).waitFor();
  await page.waitForTimeout(300);
  await page.getByRole('button', { name: '配置说明' }).click();
  await page.waitForSelector('.config-help-content');
  const helpText = await page.locator('.config-help-content').innerText();
  assert(helpText.includes('items-path') && helpText.includes('license'), '配置说明浮窗应列出 API 图源字段');
  await page.screenshot({ path: shot('12-source-help.png') });
  await page.keyboard.press('Escape');
  await page.waitForTimeout(200);
  await page.getByRole('button', { name: /取\s*消/ }).click();
  await page.getByText('图源名称', { exact: true }).waitFor({ state: 'hidden' });

  // 6. 采集任务：任务列表 / 执行日志两个视图，表格在表格内部滚动（页面不滚动），并跑一次采集打开条目抽屉
  await page.getByRole('menuitem', { name: /采集任务/ }).click();
  await page.waitForURL('**/ingest/batches');
  await page.waitForSelector('h1#batches-title');
  await page.waitForSelector('.ingest-view-bar');
  await page.locator('.ingest-view-bar .ant-segmented-item', { hasText: '执行日志' }).click();
  await page.waitForSelector('.batches-table-card .ant-table-row');
  await page.waitForLoadState('networkidle');
  const batchesScroll = await page.evaluate(() => {
    const content = document.querySelector('.admin-content');
    const body = document.querySelector('.batches-table-card .ant-table-body');
    return {
      pageOverflow: document.scrollingElement.scrollHeight - window.innerHeight,
      contentOverflow: content ? content.scrollHeight - content.clientHeight : -1,
      tableBodyOverflow: body ? body.scrollHeight - body.clientHeight : -1,
    };
  });
  assert(batchesScroll.pageOverflow <= 1, `批次页不应出现全局滚动：${batchesScroll.pageOverflow}px`);
  assert(batchesScroll.contentOverflow <= 1, `批次页内容区不应整体滚动：${batchesScroll.contentOverflow}px`);
  assert(batchesScroll.tableBodyOverflow > 0, '批次表格应在表格内部滚动');
  await page.screenshot({ path: shot('13-batches.png') });

  await page.getByPlaceholder(/例如 landscape/).fill('landscape');
  const limitInput = page.locator('input[aria-label="本次最多处理条数"]');
  await limitInput.fill('1');
  await limitInput.blur();
  await page.getByRole('button', { name: /运行采集/ }).click();
  await page.getByText(/采集结果 · 批次/).first().waitFor({ timeout: 90000 });
  await page.locator('.ant-table-row').first().waitFor({ timeout: 20000 }).catch(() => {});
  await page.waitForTimeout(500);
  assert((await page.locator('.batch-section-title').count()) >= 2, '采集结果抽屉应包含采集到的图片与处理日志分区');
  await page.screenshot({ path: shot('14-batch-items.png') });
  await page.keyboard.press('Escape');
  await page.waitForTimeout(400);

  // 6b. 「运行采集」自动生成任务：切回任务列表应能看到任务行（含最近执行摘要）
  await page.locator('.ingest-view-bar .ant-segmented-item', { hasText: '任务列表' }).click();
  await page.waitForSelector('.batches-table-card .ant-table-row', { timeout: 20000 });
  assert(await page.getByRole('button', { name: /新建任务/ }).isVisible(), '采集任务页应有「新建任务」入口');
  assert((await page.locator('.batches-table-card .ant-table-row').count()) > 0, '运行采集后任务列表应出现任务');
  await page.screenshot({ path: shot('13b-tasks.png') });

  // 7. 用户管理 / 角色管理 / 存储管理
  await page.getByRole('menuitem', { name: /用户管理/ }).click();
  await page.waitForURL('**/system/users');
  await page.waitForSelector('h1#users-title');
  await page.waitForSelector('.ant-table-row');
  const userRows = await page.locator('.ant-table-row').count();
  assert(userRows >= 1, '用户管理应列出账号');
  const userScroll = await page.evaluate(() => {
    const body = document.querySelector('.ant-table-body');
    return {
      pageOverflow: document.scrollingElement.scrollHeight - window.innerHeight,
      tableBodyOverflow: body ? body.scrollHeight - body.clientHeight : -1,
    };
  });
  assert(userScroll.pageOverflow <= 1, `用户页不应出现全局滚动：${userScroll.pageOverflow}px`);
  assert(userScroll.tableBodyOverflow > 0, '用户表格应在表格内部滚动');
  await page.screenshot({ path: shot('15-users.png') });
  assert(await page.getByRole('button', { name: /新增用户/ }).isVisible(), '用户管理应有新增用户入口');
  await page.getByRole('button', { name: /新增用户/ }).click();
  await page.waitForSelector('.ant-drawer-title:has-text("新增用户")');
  assert(await page.getByPlaceholder(/name@example\.com/).isVisible(), '新增用户抽屉应有邮箱输入');
  assert(await page.getByPlaceholder('8–64 位').isVisible(), '新增用户抽屉应有密码输入');
  await page.keyboard.press('Escape');
  await page.waitForSelector('.ant-drawer-title:has-text("新增用户")', { state: 'hidden' });
  // 列表按注册时间倒序且每页 15 条，累计的冒烟账号会把管理员挤到第二页：搜索管理员账号确认「当前账号」标记
  const userSearch = page.getByPlaceholder(/搜索昵称、邮箱或手机号/);
  await userSearch.fill('admin@example.test');
  await page.waitForFunction(
    () => document.querySelector('.ant-table')?.textContent?.includes('当前账号'),
    null,
    { timeout: 8000 },
  );
  await userSearch.fill('');
  await page.waitForTimeout(250);

  await page.getByRole('menuitem', { name: /角色管理/ }).click();
  await page.waitForURL('**/system/roles');
  await page.waitForSelector('h1#roles-title');
  await page.waitForSelector('.role-card');
  // 数据加载中会先渲染一个 Skeleton 卡片，等真实的两张角色卡出现再断言
  await page.waitForFunction(
    () => document.querySelectorAll('.role-card').length === 2,
    null,
    { timeout: 15000 },
  );
  const roleCards = await page.locator('.role-card').count();
  assert(roleCards === 2, `角色管理应展示 2 个内置角色，实际 ${roleCards}`);
  const rolesText = await page.locator('.role-card').first().innerText();
  assert(rolesText.includes('管理员') && rolesText.includes('能力范围'), '角色卡片应展示名称与能力范围');
  assert(await page.getByRole('button', { name: /新增角色/ }).isVisible(), '角色管理应有新增角色入口');
  assert((await page.locator('.role-card-actions .ant-btn').count()) >= 2, '角色卡片应有编辑操作');
  await page.screenshot({ path: shot('16-roles.png') });

  await page.getByRole('menuitem', { name: /存储管理/ }).click();
  await page.waitForURL('**/system/storage');
  await page.waitForSelector('h1#storage-title');
  await page.waitForSelector('.storage-card');
  await page.waitForFunction(
    () => {
      const value = document.querySelector('.storage-stat-value');
      const root = document.querySelector('.storage-root');
      return value && value.textContent !== '0' && root && root.textContent !== '—';
    },
    { timeout: 15000 },
  );
  const storageText = await page.locator('.storage-card').first().innerText();
  assert(storageText.includes('provider = local') || storageText.includes('provider = s3'), '存储页应展示当前提供方');
  assert(
    (await page.locator('.admin-page').innerText()).includes('迁移与切换步骤'),
    '存储页应展示迁移与切换步骤',
  );
  assert((await page.locator('.storage-mode-row .ant-segmented').count()) === 1, '存储页应提供存储模式切换');
  assert((await page.locator('.storage-card form').count()) === 1, '存储页应提供 S3 配置表单');
  await page.screenshot({ path: shot('17-storage.png') });

  // 18. 投稿审核队列
  await page.getByRole('menuitem', { name: /投稿审核/ }).click();
  await page.waitForURL('**/content/submissions');
  await page.waitForSelector('h1:has-text("投稿审核")');
  const submissionsText = await page.locator('.admin-page').innerText();
  await page.screenshot({ path: shot('18-submissions.png') });
  assert(submissionsText.includes('投稿审核') && submissionsText.includes('状态筛选'), `投稿审核页应展示审核队列与状态筛选，实际：${submissionsText.slice(0, 200)}`);

  // 19. 应用发布
  await page.getByRole('menuitem', { name: /应用发布/ }).click();
  await page.waitForURL('**/system/releases');
  await page.waitForSelector('h1:has-text("应用发布")');
  assert(await page.getByRole('button', { name: /上传 APK/ }).isVisible(), '应用发布页应有上传 APK 入口');
  await page.screenshot({ path: shot('19-releases.png') });

  console.log('UI smoke 完成，截图目录：', outDir);
  if (consoleErrors.length > 0) {
    console.error('浏览器控制台错误：');
    consoleErrors.forEach((text) => console.error(' -', text));
    process.exitCode = 1;
  } else {
    console.log('无浏览器控制台错误');
  }
} finally {
  await browser.close();
}
