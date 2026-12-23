// UI 冒烟：用本机 Edge（Chromium 内核）无头运行 portal-web 全流程：
// 匿名首页 → 灯箱 → 收藏触发登录 → 注册并自动完成收藏 → 我的收藏 → 探索/搜索/分类
// → 幻映秀场 17 个场景交互 → 退出登录后收藏页拦截 → 移动端溢出检查。
// 用法：先启动服务端（含本地素材）与 `npm run dev`，再执行 `npm run smoke:ui`。
import fs from 'node:fs';
import path from 'node:path';
import { chromium } from 'playwright-core';

const baseUrl = process.env.PORTAL_WEB_URL ?? 'http://localhost:17001';
const edgePath =
  process.env.EDGE_PATH ?? 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe';
const outDir = path.resolve('.smoke');
fs.mkdirSync(outDir, { recursive: true });

const shot = (name) => path.join(outDir, name);
const consoleErrors = [];
const results = [];
const check = (name, condition, detail = '') => {
  results.push({ name, ok: Boolean(condition), detail });
  console.log(`${condition ? 'PASS' : 'FAIL'}  ${name}${detail ? ` — ${detail}` : ''}`);
  if (!condition) process.exitCode = 1;
};

const browser = await chromium.launch({ executablePath: edgePath, headless: true });
try {
  const context = await browser.newContext({ viewport: { width: 1440, height: 900 }, locale: 'zh-CN' });
  const page = await context.newPage();
  page.on('console', (msg) => {
    if (msg.type() === 'error') consoleErrors.push(msg.text());
  });
  page.on('pageerror', (err) => consoleErrors.push(`pageerror: ${err.message}`));

  // 1. 匿名首页
  await page.goto(`${baseUrl}/`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.tile img.is-loaded', { timeout: 15000 });
  const heroCards = await page.locator('.hero-card').count();
  check('首页匿名可访问并展示壁纸', heroCards >= 3, `hero=${heroCards}`);
  const homeStats = (await page.locator('.hero-stats').innerText()).replace(/\s+/g, ' ');
  check('首页展示的特效数量与场景注册表一致', homeStats.includes('17 种观赏特效'), homeStats);
  const marqueeNames = await page.locator('.marquee-chip').allInnerTexts();
  check('首页走马灯列出全部场景', new Set(marqueeNames).size === 17, `${new Set(marqueeNames).size} 个`);
  await page.waitForTimeout(700);
  await page.screenshot({ path: shot('01-home.png') });

  // 2. 灯箱 + 未登录收藏触发登录弹窗 → 注册 → 自动完成收藏
  await page.locator('.hero-card--1').click();
  await page.waitForSelector('.lightbox-panel');
  await page.waitForSelector('.lightbox-img.is-loaded', { timeout: 15000 });
  const lightboxTitle = await page.locator('.lightbox-heading h2').innerText();
  check('点击图片打开灯箱并加载详情', lightboxTitle.length > 0, lightboxTitle);
  await page.waitForSelector('.lightbox-tags .chip--tag', { timeout: 8000 });
  const lightboxTagCount = await page.locator('.lightbox-tags .chip--tag').count();
  check('灯箱展示图片标签', lightboxTagCount >= 1, `${lightboxTagCount} 个标签`);
  await page.waitForTimeout(500);
  await page.screenshot({ path: shot('02-lightbox.png') });

  // 2.1 沉浸式看图：F 进入、→ 切换相邻图、+ 缩放、Esc 退出沉浸（再按 Esc 关闭灯箱）
  const initialImageId = new URL(page.url()).searchParams.get('image');
  await page.keyboard.press('f');
  await page.waitForSelector('.lightbox.is-immersive');
  const infoDisplay = await page.locator('.lightbox-info').evaluate((el) => getComputedStyle(el).display);
  check('沉浸模式隐藏信息栏并展示悬浮工具条', infoDisplay === 'none' && (await page.locator('.immersive-bar').count()) === 1, `info=${infoDisplay}`);
  await page.keyboard.press('ArrowRight');
  await page.waitForFunction((prev) => new URL(window.location.href).searchParams.get('image') !== prev, initialImageId, { timeout: 5000 });
  const nextImageId = new URL(page.url()).searchParams.get('image');
  check('沉浸模式支持方向键切换同列表相邻图片', Boolean(nextImageId) && nextImageId !== initialImageId, `${initialImageId} → ${nextImageId}`);
  await page.keyboard.press('+');
  await page.waitForSelector('.lightbox-img.is-loaded', { timeout: 15000 });
  const zoomText = await page.locator('.immersive-zoom').innerText();
  check('沉浸模式支持缩放', zoomText === '150%', zoomText);
  await page.screenshot({ path: shot('02b-immersive.png') });
  await page.keyboard.press('Escape');
  await page.waitForSelector('.lightbox.is-immersive', { state: 'detached' });
  check('Esc 先退出沉浸而不关闭灯箱', (await page.locator('.lightbox').count()) === 1);
  await page.keyboard.press('Escape');
  await page.waitForSelector('.lightbox', { state: 'detached' });
  await page.locator('.hero-cta button', { hasText: '沉浸看图' }).click();
  await page.waitForSelector('.lightbox.is-immersive');
  check('首页「沉浸看图」入口直接进入沉浸态', (await page.locator('.immersive-bar').count()) === 1);
  await page.keyboard.press('Escape');
  await page.waitForSelector('.lightbox.is-immersive', { state: 'detached' });
  await page.keyboard.press('Escape');
  await page.waitForSelector('.lightbox', { state: 'detached' });
  await page.locator('.hero-card--1').click();
  await page.waitForSelector('.lightbox-panel');
  await page.waitForSelector('.lightbox-img.is-loaded', { timeout: 15000 });

  await page.getByRole('button', { name: /登录后收藏/ }).click();
  await page.waitForSelector('.modal-card');
  const modalTitle = await page.locator('.modal-title').innerText();
  check('未登录点击收藏弹出登录弹窗', modalTitle.includes('欢迎回到'), modalTitle);
  await page.getByRole('tab', { name: '注册' }).click();
  const email = `smoke-${Date.now()}@example.test`;
  await page.fill('#auth-email', email);
  await page.fill('#auth-nickname', '烟雾测试');
  await page.fill('#auth-password', 'smoke-pass-123');
  await page.waitForTimeout(250);
  await page.screenshot({ path: shot('03-auth-modal.png') });
  await page.locator('.auth-form button[type="submit"]').click();
  await page.waitForSelector('.modal-card', { state: 'detached', timeout: 10000 });
  await page.waitForSelector('.lightbox-actions button.is-active', { timeout: 8000 });
  const favLabel = await page.locator('.lightbox-actions button.is-active').innerText();
  check('注册成功后自动完成收藏（pending action）', favLabel.includes('已收藏'), favLabel);
  await page.screenshot({ path: shot('04-lightbox-favorited.png') });
  await page.keyboard.press('Escape');
  await page.waitForSelector('.lightbox', { state: 'detached' });

  // 3. 我的收藏页
  await page.goto(`${baseUrl}/favorites`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.favorites-page .tile');
  const favoriteCount = await page.locator('.favorites-page .tile').count();
  check('登录后收藏页展示已收藏图片', favoriteCount >= 1, `count=${favoriteCount}`);
  await page.waitForTimeout(600);
  await page.screenshot({ path: shot('05-favorites.png') });

  // 4. 探索页搜索与分类筛选
  await page.goto(`${baseUrl}/explore`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.tile img.is-loaded');
  await page.waitForTimeout(500);
  await page.screenshot({ path: shot('06-explore.png') });
  await page.locator('.search-box input').fill('星海');
  await page.waitForFunction(() => window.location.search.includes('q='), null, { timeout: 5000 });
  await page.waitForTimeout(700);
  const searchText = await page.locator('.page-title').innerText();
  const searchTiles = await page.locator('.tile').count();
  check('搜索关键词写入 URL 并过滤结果', searchText.includes('星海') && searchTiles >= 1, `${searchText} · ${searchTiles} 张`);
  await page.screenshot({ path: shot('07-explore-search.png') });
  await page.getByRole('button', { name: '清除筛选' }).first().click();
  await page.waitForTimeout(500);
  // 两级分类：先选一级类目「二次元」，再选二级分类「动漫」
  await page.getByRole('button', { name: /二次元/ }).click();
  await page.waitForFunction(() => window.location.search.includes('category=anime-culture'), null, { timeout: 5000 });
  await page.waitForSelector('.subcat-strip .cat-chip--sub');
  const subCatCount = await page.locator('.subcat-strip .cat-chip--sub').count();
  check('分类树二级筛选条出现', subCatCount >= 2, `${subCatCount} 个子分类`);
  await page.waitForSelector('.tile img.is-loaded', { timeout: 10000 });
  await page.waitForTimeout(400);
  const parentTiles = await page.locator('.tile').count();
  check('父类目聚合子分类图片', parentTiles > 0, `${parentTiles} 张`);
  await page.getByRole('button', { name: /^动漫/ }).click();
  await page.waitForFunction(() => window.location.search.includes('category=anime'), null, { timeout: 5000 });
  await page.waitForTimeout(700);
  const categoryTiles = await page.locator('.tile').count();
  check('分类筛选生效（动漫）', categoryTiles > 0, `${categoryTiles} 张`);
  await page.screenshot({ path: shot('07b-explore-category.png') });

  // 按标签筛选
  await page.goto(`${baseUrl}/explore?tag=${encodeURIComponent('动漫')}`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.tile img.is-loaded');
  const tagTiles = await page.locator('.tile').count();
  const tagFilterChip = await page.locator('.cat-chip--tag').count();
  check('按标签筛选生效（动漫）', tagTiles > 0 && tagFilterChip >= 1, `${tagTiles} 张`);
  await page.screenshot({ path: shot('07c-explore-tag.png') });

  // 5. 幻映秀场十七个场景
  await page.goto(`${baseUrl}/stage`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.stage-canvas-inner', { timeout: 15000 });
  const sceneOrder = [
    ['aurora', '极光瀑布'],
    ['polaroid', '拍立得墙'],
    ['rotunda', '星河轮盘'],
    ['rotate', '时空转轮'],
    ['wall', '百变照片墙'],
    ['switch', '圆窗轮换'],
    ['shape', '浮游形状'],
    ['func', '函数曲线'],
    ['gallery', '漫游画廊'],
    ['roll', '聚光胶卷'],
    ['cube', '魔方画廊'],
    ['book', '翻页画册'],
    ['film', '流光胶片'],
    ['kaleido', '万花棱镜'],
    ['heart', '心之引力'],
    ['cinema-stack', '胶片叠影'],
    ['flash-stack', '帧闪剧照'],
  ];
  for (const [index, [id, name]] of sceneOrder.entries()) {
    await page.locator('.stage-nav-item').nth(index).click();
    await page.waitForFunction((sceneId) => window.location.search.includes(`scene=${sceneId}`), id, { timeout: 5000 });
    await page.waitForSelector('.stage-canvas-inner', { timeout: 10000 });
    await page.waitForTimeout(1500);
    const activeName = await page.locator('.stage-caption h2').innerText();
    const hasContent = await page.locator('.stage-canvas-inner').evaluate((el) => el.getBoundingClientRect().height > 200);
    check(`场景「${name}」可切换并渲染`, activeName.includes(name) && hasContent, activeName.replace(/\s+/g, ' '));
    await page.screenshot({ path: shot(`stage-${id}.png`) });
  }

  // 新场景交互：旋转效果 / 照片墙四墙式 / 圆窗轮换 / 函数曲线 / 胶卷拖拽缩放
  await page.goto(`${baseUrl}/stage?scene=rotate`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.rotate-card.is-active');
  const rotateCount = await page.locator('.rotate-card').count();
  check('时空转轮六张环形排布（60° 间隔）', rotateCount === 6, `${rotateCount} 张`);
  const beforeRotate = await page.locator('.rotate-caption strong').innerText();
  await page.locator('.rotate-arrow--next').click();
  await page.waitForTimeout(1000);
  const afterRotate = await page.locator('.rotate-caption strong').innerText();
  check('时空转轮可切换到下一张', beforeRotate !== afterRotate, `${beforeRotate} → ${afterRotate}`);

  await page.goto(`${baseUrl}/stage?scene=wall`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.wall-photo');
  const wallTabs = await page.locator('.wall-tab').allInnerTexts();
  check(
    '照片墙切换器与函数曲线同款胶囊',
    wallTabs.join('/') === '圆角网格/相纸错落/爱心点阵/透视相框',
    wallTabs.join('/'),
  );
  await page.getByRole('tab', { name: '爱心点阵' }).click();
  await page.waitForSelector('.wall-love-cell:not(.is-empty)');
  const loveCells = await page.locator('.wall-love-cell:not(.is-empty)').count();
  check('照片墙可切到爱心点阵（42 张拼心）', loveCells === 42, `${loveCells} 张`);
  await page.getByRole('tab', { name: '透视相框' }).click();
  await page.waitForSelector('.wall-3d-tile');
  check('照片墙可切到透视相框', (await page.locator('.wall-3d-tile').count()) === 12);
  await page.waitForTimeout(300);
  await page.screenshot({ path: shot('stage-wall-3d.png') });
  await page.getByRole('tab', { name: '圆角网格' }).click();
  await page.waitForSelector('.wall-tile');
  check('照片墙可切回圆角网格', (await page.locator('.wall-tile').count()) === 15);

  await page.goto(`${baseUrl}/stage?scene=switch`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.switch-wheel');
  const wheelItems = await page.locator('.switch-wheel-item').count();
  check('圆窗轮换把照片排在大圆轨道上', wheelItems === 12, `${wheelItems} 张`);
  const beforeSwitch = await page.locator('.switch-caption strong').innerText();
  await page.locator('.switch-arrow--next').click();
  await page.waitForTimeout(1000);
  const afterSwitch = await page.locator('.switch-caption strong').innerText();
  check('圆窗轮换可点亮下一张', beforeSwitch !== afterSwitch, `${beforeSwitch} → ${afterSwitch}`);

  const lensBox = await page.locator('.switch-lens').boundingBox();
  const lensCenterX = lensBox.x + lensBox.width / 2;
  const lensCenterY = lensBox.y + lensBox.height / 2;
  const wheelRotation = () =>
    page.locator('.switch-wheel').evaluate((el) => {
      const matrix = new DOMMatrixReadOnly(getComputedStyle(el).transform);
      return Math.round((Math.atan2(matrix.b, matrix.a) * 180) / Math.PI);
    });
  // 向右拖过 2/3 直径松手 → 下一张（大圆顺时针滚一格 30°）
  await page.mouse.move(lensCenterX, lensCenterY);
  await page.mouse.down();
  await page.mouse.move(lensCenterX + lensBox.width * 0.72, lensCenterY, { steps: 12 });
  const midDragRotation = await wheelRotation();
  await page.mouse.up();
  await page.waitForTimeout(1100);
  const draggedTitle = await page.locator('.switch-caption strong').innerText();
  const committedRotation = await wheelRotation();
  check(
    '圆窗向右拖过 2/3 松手切到下一张',
    draggedTitle !== afterSwitch && midDragRotation !== 0 && Math.abs(committedRotation) % 30 === 0,
    `${afterSwitch} → ${draggedTitle}，拖动中 ${midDragRotation}° / 落位 ${committedRotation}°`,
  );
  // 拖动不足 2/3 松手 → 回弹到当前张
  const bgBeforeSpring = await page.locator('.switch-bg--current').evaluate((el) => getComputedStyle(el).backgroundImage);
  await page.mouse.move(lensCenterX, lensCenterY);
  await page.mouse.down();
  await page.mouse.move(lensCenterX + lensBox.width * 0.3, lensCenterY, { steps: 8 });
  await page.mouse.up();
  await page.waitForTimeout(1000);
  const springTitle = await page.locator('.switch-caption strong').innerText();
  const bgAfterSpring = await page.locator('.switch-bg--current').evaluate((el) => getComputedStyle(el).backgroundImage);
  check('圆窗拖动不足 2/3 回弹且背景不变', springTitle === draggedTitle && bgAfterSpring === bgBeforeSpring, springTitle);
  // 原地点击圆窗仍能打开大图灯箱
  await page.mouse.click(lensCenterX, lensCenterY);
  const switchLightbox = await page.locator('.lightbox').waitFor({ timeout: 3000 }).then(() => true).catch(() => false);
  check('圆窗原地点击可打开大图', switchLightbox);
  if (switchLightbox) await page.keyboard.press('Escape');
  await page.screenshot({ path: shot('stage-switch-wheel.png') });

  await page.goto(`${baseUrl}/stage?scene=shape`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.shape-bubble');
  const bubbleShapes = await page.locator('.shape-bubble').evaluateAll((els) => new Set(els.map((el) => el.className)).size);
  check('浮游形状渲染五种裁剪形状', bubbleShapes >= 5, `${bubbleShapes} 种`);

  await page.goto(`${baseUrl}/stage?scene=func`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.func-badge');
  const sinePath = await page.locator('.func-curve path').getAttribute('d');
  await page.getByRole('tab', { name: '心形线' }).click();
  await page.waitForTimeout(900);
  const heartPath = await page.locator('.func-curve path').getAttribute('d');
  check('函数曲线可切换函数（正弦 → 心形）', Boolean(sinePath) && sinePath !== heartPath);
  await page.screenshot({ path: shot('stage-func-heart.png') });

  await page.goto(`${baseUrl}/stage?scene=gallery`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.gallery-frame');
  const frameCount = await page.locator('.gallery-frame').count();
  check('漫游画廊渲染两排相框', frameCount >= 24, `${frameCount} 个画框`);
  await page.screenshot({ path: shot('stage-gallery.png') });

  await page.goto(`${baseUrl}/stage?scene=roll`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.roll-image');
  const beforeRoll = await page.locator('.roll-meta-index').innerText();
  await page.locator('.roll-strip-btn--next').click();
  await page.waitForTimeout(800);
  const afterRoll = await page.locator('.roll-meta-index').innerText();
  check('聚光胶卷可用箭头切到下一张', beforeRoll !== afterRoll, `${beforeRoll} → ${afterRoll}`);
  const beforeZoom = await page.locator('.roll-zoom-label').innerText();
  await page.locator('.roll-tools button[aria-label="放大"]').click();
  await page.waitForTimeout(400);
  const afterZoom = await page.locator('.roll-zoom-label').innerText();
  check('聚光胶卷可放大预览', beforeZoom !== afterZoom, `${beforeZoom} → ${afterZoom}`);
  await page.screenshot({ path: shot('stage-roll.png') });

  // 场景交互：轮盘下一张 / 魔方拖拽 / 翻书 / 胶片 / 换形
  await page.goto(`${baseUrl}/stage?scene=rotunda`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.rotunda-card.is-active');
  const beforeRotunda = await page.locator('.rotunda-title strong').innerText();
  await page.locator('.rotunda-arrow--next').click();
  await page.waitForTimeout(1000);
  const afterRotunda = await page.locator('.rotunda-title strong').innerText();
  check('星河轮盘可切换下一张', beforeRotunda !== afterRotunda, `${beforeRotunda} → ${afterRotunda}`);

  await page.goto(`${baseUrl}/stage?scene=cube`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.cube');
  await page.mouse.move(6, 6);
  await page.waitForTimeout(1200);
  const cubeTransform = () => page.locator('.cube').evaluate((el) => el.style.transform);
  const cubeAuto1 = await cubeTransform();
  await page.waitForTimeout(500);
  const cubeAuto2 = await cubeTransform();
  check('魔方自动缓慢旋转', cubeAuto1 !== cubeAuto2, `${cubeAuto1} → ${cubeAuto2}`);
  const cubeBox = await page.locator('.cube-stage').boundingBox();
  if (cubeBox) {
    const cubeCx = cubeBox.x + cubeBox.width / 2;
    const cubeCy = cubeBox.y + cubeBox.height / 2;
    await page.mouse.move(cubeCx, cubeCy);
    await page.waitForTimeout(350);
    const cubePaused1 = await cubeTransform();
    await page.waitForTimeout(500);
    const cubePaused2 = await cubeTransform();
    check('魔方悬停暂停旋转', cubePaused1 === cubePaused2, `${cubePaused1} vs ${cubePaused2}`);

    await page.mouse.click(cubeCx, cubeCy);
    const cubeOpened = await page
      .waitForSelector('.lightbox-panel', { timeout: 6000 })
      .then(() => true)
      .catch(() => false);
    check('点击魔方面打开大图', cubeOpened);
    if (cubeOpened) {
      await page.keyboard.press('Escape');
      await page.waitForSelector('.lightbox', { state: 'detached', timeout: 6000 }).catch(() => {});
    }

    await page.mouse.move(6, 6);
    await page.mouse.move(cubeCx, cubeCy);
    const beforeCube = await cubeTransform();
    await page.mouse.down();
    await page.mouse.move(cubeCx + 140, cubeCy + 30, { steps: 12 });
    await page.mouse.up();
    await page.waitForTimeout(400);
    const afterCube = await cubeTransform();
    check('魔方可拖拽旋转', beforeCube !== afterCube, `${beforeCube} → ${afterCube}`);
  }

  await page.goto(`${baseUrl}/stage?scene=book`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.book');
  const bookParts = await page.evaluate(() => ({
    pages: document.querySelectorAll('.book-page').length,
    hasCover: Boolean(document.querySelector('.book-cover')),
    hasStack: Boolean(document.querySelector('.book-pages')),
    hasSpine: Boolean(document.querySelector('.book-spine')),
  }));
  check(
    '翻页画册为打开的精装书（硬壳封面/纸叠书口/书脊/左右页）',
    bookParts.pages === 2 && bookParts.hasCover && bookParts.hasStack && bookParts.hasSpine,
    JSON.stringify(bookParts),
  );
  const beforeBook = await page.locator('.book-progress').innerText();
  await page.locator('.book-page--right').click();
  await page.waitForTimeout(1500);
  const afterBook = await page.locator('.book-progress').innerText();
  check('翻页画册可翻到下一页', beforeBook !== afterBook, `${beforeBook.split('\n')[0]} → ${afterBook.split('\n')[0]}`);
  await page.screenshot({ path: shot('stage-book-flipped.png') });

  await page.goto(`${baseUrl}/stage?scene=film`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.film-preview');
  const beforeFilm = await page.locator('.film-index').innerText();
  await page.locator('.film-arrow--next').click();
  await page.waitForTimeout(900);
  const afterFilm = await page.locator('.film-index').innerText();
  check('流光胶片可切换下一张', beforeFilm !== afterFilm, `${beforeFilm} → ${afterFilm}`);

  // 新增场景：胶片叠影（3D 飞入 + 交错叠放）与帧闪剧照（闪烁定格 + 扇形/阶梯摊开）
  await page.goto(`${baseUrl}/stage?scene=cinema-stack`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.cinema-card');
  const cinemaCount = await page.locator('.cinema-card').count();
  check('胶片叠影十张剧照就位', cinemaCount === 10, `${cinemaCount} 张`);
  await page.waitForFunction(
    () => document.querySelectorAll('.cinema-card.is-stacked').length === 10,
    null,
    { timeout: 20000 },
  );
  check('胶片叠影完成左右交叉叠放', (await page.locator('.cinema-card.is-stacked').count()) === 10);
  await page.screenshot({ path: shot('stage-cinema-stacked.png') });
  await page.getByRole('button', { name: /重播/ }).click();
  await page.waitForTimeout(250);
  const cinemaReplay = await page.locator('.cinema-card.is-stacked').count();
  check('胶片叠影重播会重置叠放', cinemaReplay === 0, `stacked=${cinemaReplay}`);
  await page.getByRole('button', { name: /重新交错/ }).click();
  await page.waitForTimeout(150);
  const cinemaRestack = await page.locator('.cinema-card.is-stacked').count();
  check('胶片叠影可重新交错', cinemaRestack === 0, `stacked=${cinemaRestack}`);

  await page.goto(`${baseUrl}/stage?scene=flash-stack`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.flash-card');
  const flashCount = await page.locator('.flash-card').count();
  check('帧闪剧照十七张剧照就位', flashCount === 17, `${flashCount} 张`);
  // 串行加载：初期只有第一张设置了 src；3D 入场用 matrix3d
  await page.waitForSelector('.flash-card-inner.is-entering');
  const earlySrc = await page.locator('.flash-card img[src]').count();
  check('帧闪剧照逐张加载（首批仅第一张）', earlySrc <= 3, `srcSet=${earlySrc}`);
  const enteringScale = await page.locator('.flash-card-inner.is-entering').first().evaluate((el) => {
    const anim = el.getAnimations()[0];
    if (!anim) return 1;
    anim.pause();
    anim.currentTime = 550;
    const scale = new DOMMatrixReadOnly(getComputedStyle(el).transform).a;
    anim.finish();
    return scale;
  });
  check('帧闪剧照入场由小到大放大', enteringScale > 0.3 && enteringScale < 1, `scale=${enteringScale.toFixed(2)}`);
  await page.waitForFunction(
    () => document.querySelectorAll('.flash-card.is-stacked').length === 17,
    null,
    { timeout: 60000 },
  );
  check('帧闪剧照全部入场并扇形摊开', (await page.locator('.flash-card.is-stacked').count()) === 17);
  await page.waitForTimeout(500); // 等标题条 0.4s 淡入完成
  const flashTitleOpacity = await page.locator('.flash-card-title').first().evaluate((el) => getComputedStyle(el).opacity);
  check('帧闪剧照卡片显示标题条', Number(flashTitleOpacity) > 0.8, `opacity=${flashTitleOpacity}`);
  await page.screenshot({ path: shot('stage-flash-stacked.png') });
  // 切换到错落阶梯排列
  await page.getByRole('button', { name: /扇形摊开/ }).click();
  await page.waitForFunction(
    () => document.querySelectorAll('.flash-card.is-stacked').length === 17,
    null,
    { timeout: 60000 },
  );
  const patternLabel = await page.locator('.cinema-controls').innerText();
  check('帧闪剧照可切换到错落阶梯', patternLabel.includes('错落阶梯'));
  await page.screenshot({ path: shot('stage-flash-stagger.png') });
  // 重播：重置摊开 + 从图片集换一批
  const beforeTitles = await page.locator('.flash-card-title strong').allInnerTexts();
  await page.getByRole('button', { name: /重播/ }).click();
  await page.waitForTimeout(250);
  const flashReplay = await page.locator('.flash-card.is-stacked').count();
  check('帧闪剧照重播会重置摊开', flashReplay === 0, `stacked=${flashReplay}`);
  await page.waitForFunction(
    () => document.querySelectorAll('.flash-card.is-stacked').length === 17,
    null,
    { timeout: 60000 },
  );
  const afterTitles = await page.locator('.flash-card-title strong').allInnerTexts();
  check('帧闪剧照重播从图片集换一批', beforeTitles.join() !== afterTitles.join(), `${beforeTitles[0]} → ${afterTitles[0]}`);

  await page.goto(`${baseUrl}/stage?scene=kaleido`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.kaleido-cell');
  const beforeShape = await page.locator('.kaleido-cell').first().getAttribute('class');
  await page.getByRole('button', { name: /换一种裁剪/ }).click();
  await page.waitForTimeout(900);
  const afterShape = await page.locator('.kaleido-cell').first().getAttribute('class');
  check('万花棱镜可换一种裁剪', beforeShape !== afterShape, `${beforeShape} → ${afterShape}`);
  await page.screenshot({ path: shot('stage-kaleido-alt.png') });

  // 自动巡演开关 + 极光瀑布均衡加载（3 列同时首屏加载，不按列串行）
  await page.goto(`${baseUrl}/stage?scene=aurora`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.stage-canvas-inner');
  await page.waitForSelector('.aurora-col');
  const auroraCols = await page.locator('.aurora-col').count();
  check('极光瀑布按列均衡排布', auroraCols === 3, `cols=${auroraCols}`);
  await page.waitForFunction(
    () =>
      [...document.querySelectorAll('.aurora-col')].every(
        (col) => col.querySelectorAll('.aurora-tile.is-loaded').length >= 1,
      ),
    null,
    { timeout: 15000 },
  );
  const auroraLoadedPerCol = await page.evaluate(() =>
    [...document.querySelectorAll('.aurora-col')].map(
      (col) => col.querySelectorAll('.aurora-tile.is-loaded').length,
    ),
  );
  check(
    '极光瀑布首屏各列同时加载',
    auroraLoadedPerCol.every((count) => count >= 1),
    auroraLoadedPerCol.join('/'),
  );
  const auroraInitialTiles = await page.locator('.aurora-tile').count();
  check('极光瀑布首屏只渲染首批图片', auroraInitialTiles === 18, `tiles=${auroraInitialTiles}`);
  await page.evaluate(() => {
    const scroller = document.querySelector('.aurora-scroll');
    if (scroller) scroller.scrollTop = scroller.scrollHeight;
  });
  await page.waitForFunction(() => document.querySelectorAll('.aurora-tile').length > 18, null, {
    timeout: 8000,
  });
  const auroraAfterTiles = await page.locator('.aurora-tile').count();
  check('极光瀑布下滑到底追加下一批', auroraAfterTiles === 36, `tiles=${auroraAfterTiles}`);
  await page.getByRole('button', { name: '自动巡演' }).click();
  await page.waitForSelector('.tour-progress');
  check('自动巡演开启后显示进度条', true);
  await page.getByRole('button', { name: '暂停巡演' }).click();
  check('自动巡演可暂停', (await page.locator('.tour-progress').count()) === 0);

  // 6. 退出登录后收藏页拦截
  await page.goto(`${baseUrl}/`, { waitUntil: 'networkidle' });
  await page.getByRole('button', { name: '退出登录' }).click();
  await page.goto(`${baseUrl}/favorites`, { waitUntil: 'networkidle' });
  const lockedText = await page.locator('.state-panel--locked').innerText();
  check('未登录访问收藏页显示登录引导', lockedText.includes('登录后查看你的收藏'));
  await page.screenshot({ path: shot('08-favorites-locked.png') });

  // 7. 移动端视口检查（无横向溢出）
  const mobileContext = await browser.newContext({ viewport: { width: 390, height: 844 }, locale: 'zh-CN' });
  const mobilePage = await mobileContext.newPage();
  mobilePage.on('console', (msg) => {
    if (msg.type() === 'error') consoleErrors.push(msg.text());
  });
  mobilePage.on('pageerror', (err) => consoleErrors.push(`pageerror: ${err.message}`));
  await mobilePage.goto(`${baseUrl}/`, { waitUntil: 'networkidle' });
  // 移动端首屏下方图片为懒加载，先滚到图片区再断言加载与溢出
  await mobilePage.locator('.tile').first().scrollIntoViewIfNeeded();
  await mobilePage.waitForSelector('.tile img.is-loaded', { timeout: 15000 });
  await mobilePage.waitForTimeout(800);
  const homeOverflow = await mobilePage.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  check('移动端首页无横向溢出', homeOverflow <= 1, `overflow=${homeOverflow}px`);
  await mobilePage.screenshot({ path: shot('09-mobile-home.png') });
  await mobilePage.goto(`${baseUrl}/stage?scene=polaroid`, { waitUntil: 'networkidle' });
  await mobilePage.waitForSelector('.stage-canvas-inner', { timeout: 15000 });
  await mobilePage.waitForTimeout(1500);
  const stageOverflow = await mobilePage.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  check('移动端幻映秀场无横向溢出', stageOverflow <= 1, `overflow=${stageOverflow}px`);
  await mobilePage.screenshot({ path: shot('10-mobile-stage.png') });
  await mobileContext.close();

  const failed = results.filter((item) => !item.ok);
  console.log(`\n共 ${results.length} 项检查，通过 ${results.length - failed.length} 项，失败 ${failed.length} 项`);
  if (consoleErrors.length > 0) {
    console.error('浏览器控制台错误：');
    consoleErrors.forEach((text) => console.error(' -', text));
    process.exitCode = 1;
  } else {
    console.log('无浏览器控制台错误，截图目录：', outDir);
  }
} finally {
  await browser.close();
}
