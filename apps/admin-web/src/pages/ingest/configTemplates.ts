import type { SourceType } from '../../services/sources';

/** 新增图源时预填的示例配置；字段含义见方案 6.2.1 / 6.2.2，保存前后端会做完整校验。 */
export const CONFIG_TEMPLATES: Record<SourceType, string> = {
  api: JSON.stringify(
    {
      'display-name': 'Cleveland Museum of Art',
      'base-url': 'https://openaccess-api.clevelandart.org/api',
      path: '/artworks',
      params: { q: '{query}', cc0: '1', has_image: '1', limit: '{maxResults}' },
      'items-path': 'data',
      fields: {
        'external-id': 'id',
        'image-url': ['images.print.url', 'images.web.url', 'images.full.url'],
        title: 'title',
        author: 'creators[0].description',
        'source-page': 'url',
      },
      'license-field': 'share_license_status',
      'license-allowed': ['CC0'],
      license: 'CC0 1.0 Universal (Cleveland Museum of Art Open Access)',
      'license-url': 'https://creativecommons.org/publicdomain/zero/1.0/',
      redistributable: true,
      'attribution-required': false,
      'category-hint': 'art',
    },
    null,
    2,
  ),
  directory: JSON.stringify(
    {
      'display-name': '本地壁纸目录',
      path: '/srv/wallora/library',
      recursive: true,
      'category-from-folder': true,
      'default-category': 'featured',
      tags: ['style:插画'],
      author: 'Wallora 本地素材',
      license: '自有版权或已获授权（本地目录）',
      redistributable: true,
      'attribution-required': false,
      'auto-publish': true,
      sync: { enabled: true, limit: 20 },
    },
    null,
    2,
  ),
  site: JSON.stringify(
    {
      'display-name': '示例站点',
      'list-url-template': 'https://example.com/search?q={query}&page={page}',
      'item-selector': 'div.card',
      'link-selector': 'a.thumb',
      'image-selector': 'img',
      'image-attr': 'data-src',
      'title-selector': 'h3.title',
      'author-selector': 'span.author',
      'max-pages': 3,
      license: 'Example Site License',
      'license-url': 'https://example.com/license',
      redistributable: false,
      'attribution-required': true,
      'delay-ms': 800,
    },
    null,
    2,
  ),
};

export const SOURCE_TYPE_LABELS: Record<string, string> = {
  api: 'API',
  site: '站点',
  upload: '上传',
  directory: '目录',
  generate: '生成',
  push: '推送',
};


export interface ConfigFieldHelp {
  field: string;
  desc: string;
}

/** 新增/编辑图源抽屉里「配置说明」浮窗的字段清单，与 docs/api/admin-ingest.md 保持一致。 */
export const CONFIG_FIELD_HELP: Record<
  SourceType,
  { intro: string; fields: ConfigFieldHelp[]; note: string }
> = {
  api: {
    intro: '声明式 API 图源：请求 JSON 接口，按点路径解析条目与字段。',
    fields: [
      { field: 'base-url', desc: '接口基础地址，如 https://api.example.com/v1' },
      { field: 'path', desc: '接口路径，会拼在 base-url 之后' },
      { field: 'method', desc: 'GET / POST，默认 GET' },
      { field: 'params', desc: '查询参数；支持 {query} / {page} / {maxResults} 占位；密钥写 ${ENV_NAME}' },
      { field: 'headers / body', desc: '自定义请求头与 POST 请求体' },
      { field: 'pagination', desc: '分页配置（page 参数名、起始页、每页大小等）' },
      { field: 'items-path', desc: '列表在响应中的路径，如 data 或 results（必填）' },
      { field: 'fields.*', desc: '字段映射：external-id / image-url（可数组回退）/ title / author / source-page 等，支持点路径与 [n]' },
      { field: 'license / license-url', desc: '许可名称与条款链接（必填 license）' },
      { field: 'license-field / license-allowed', desc: '按响应字段校验许可白名单，命中才入库；缺白名单会拒绝保存' },
      { field: 'redistributable / attribution-required', desc: '是否允许再分发 / 是否强制署名；false 时入库即 PRIVATE 或仅内部留存' },
      { field: 'category-hint', desc: '分类线索 slug，入库时若分类存在且启用则归类（优先用触发时传入的分类）' },
      { field: 'sync', desc: '定时采集策略 {query, limit, enabled}；不写则只能手工触发' },
    ],
    note: 'config.name 可省略（保存时自动补齐为图源名）；密钥不要写明文，使用 ${ENV_NAME} 引用环境变量。',
  },
  site: {
    intro: '声明式站点图源：抓取 HTML 列表页，用 CSS 选择器提取链接与图片。',
    fields: [
      { field: 'list-url-template', desc: '列表页地址模板，支持 {query} 与 {page} 占位' },
      { field: 'item-selector', desc: '列表项 CSS 选择器，如 div.card' },
      { field: 'link-selector / image-selector', desc: '条目内详情页链接、图片元素的选择器' },
      { field: 'image-attr', desc: '从图片元素取哪个属性（src / data-src / data-original 等）' },
      { field: 'title-selector / author-selector', desc: '标题、作者元素选择器（可省略，回退到图片 alt 或文件名）' },
      { field: 'max-pages', desc: '最多翻页数' },
      { field: 'delay-ms / user-agent', desc: '请求间隔与 UA；内置 robots 守卫' },
      { field: 'license / license-url', desc: '许可名称与条款链接（必填 license）' },
      { field: 'redistributable / attribution-required', desc: '是否允许再分发 / 是否强制署名' },
      { field: 'sync', desc: '定时采集策略 {query, limit, enabled}' },
    ],
    note: '站点页面结构可能变化，选择器失效时请在采集批次里查看失败原因。',
  },
  directory: {
    intro: '本地目录图源：扫描服务器上的图片目录，按相对路径幂等入库，可自动上架。',
    fields: [
      { field: 'path', desc: '服务器上的扫描根目录（必填，保存时校验目录存在可读）' },
      { field: 'display-name', desc: '展示名称' },
      { field: 'recursive', desc: '是否递归扫描子目录，默认 true（跳过隐藏目录与符号链接）' },
      { field: 'extensions', desc: '允许的图片后缀，默认 [jpg, jpeg, png, gif]' },
      { field: 'category-from-folder', desc: '一级子目录名作为分类 slug，默认 true' },
      { field: 'default-category', desc: '根目录散图的兜底分类 slug' },
      { field: 'tags', desc: '追加到全部图片的标签，格式 type:name（style/subject/color/place）或纯名称' },
      { field: 'author / license / license-url', desc: '默认作者与许可快照' },
      { field: 'redistributable', desc: '是否允许再分发，默认 true；不确定版权请设为 false（入库即 PRIVATE）' },
      { field: 'attribution-required', desc: '是否强制署名，默认 false' },
      { field: 'auto-publish', desc: '入库即上架（默认 true）；设为 false 进入待审' },
      { field: 'max-scan', desc: '单次扫描最多枚举文件数，默认 5000，上限 50000' },
      { field: 'sync', desc: '定时扫描策略 {enabled, limit, query}' },
    ],
    note: '根目录可放 manifest.json（title / category / tags / author）覆盖自动规则；重复扫描自动跳过已入库文件。',
  },
};

export const CONFIG_HELP_LOADING = '正在读取当前图源类型…';
