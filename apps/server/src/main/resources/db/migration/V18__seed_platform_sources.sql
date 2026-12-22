-- V18（ADR-009）：在图源管理中预置外部平台图源（库内定义，默认停用）
-- 贴吧（tieba）由内置预设 ingest/presets/html/tieba.yaml 提供，启动时自动登记运行镜像，无需在此插入。
-- facebook：声明式 Graph API 源，停用；配置环境变量 FB_ACCESS_TOKEN 后在管理端启用即可采集。
-- x-twitter：占位，待 X API 专用适配器接入（需要 X_BEARER_TOKEN）。
-- qq-channel：占位，pd.qq.com 为 SPA，待 Push 通道接入。

insert into ingest_sources (name, adapter_type, adapter_bean, enabled, config)
values (
    'facebook',
    'api',
    'com.cycads.app.wallora.ingest.adapter.api.DeclarativeApiAdapter',
    false,
    '{
      "name": "facebook",
      "display-name": "Facebook 照片（Graph API）",
      "base-url": "https://graph.facebook.com",
      "path": "/me/photos",
      "method": "GET",
      "params": {
        "fields": "id,name,images,link,created_time",
        "limit": "{pageSize}",
        "after": "{cursor}",
        "access_token": "${FB_ACCESS_TOKEN}"
      },
      "pagination": {
        "mode": "cursor",
        "cursor-param": "after",
        "cursor-path": "paging.cursors.after",
        "default-size": 25,
        "max-pages": 2
      },
      "items-path": "data",
      "fields": {
        "external-id": "id",
        "image-url": ["images[0].source"],
        "title": "name",
        "source-page": "link"
      },
      "license": "© 原作者/主页所有（Graph API，仅个人留存）",
      "redistributable": false,
      "attribution-required": true,
      "delay-ms": 800
    }'::jsonb
)
on conflict (name) do nothing;

insert into ingest_sources (name, adapter_type, adapter_bean, enabled, config)
values
  ('x-twitter', 'api', 'pending.XTwitterAdapter（待接入）', false, '{}'::jsonb),
  ('qq-channel', 'site', 'pending.QqChannelAdapter（待接入）', false, '{}'::jsonb)
on conflict (name) do nothing;
