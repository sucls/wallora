-- V16（ADR-009）：图片元信息与采集溯源落库，避免入库存量属性丢失
-- original_url：最初下载的原图地址（来源侧 URL，可能与 source_page 不同）
-- content_type：按文件魔数探测的真实 MIME（不再只靠 URL 后缀猜）
-- file_size：原图字节数；sha256：原图内容哈希（跨来源去重依据，建索引）
-- image_meta：图片固有元信息（format / EXIF / IPTC / XMP / ICC 全量目录，GPS 需 extract-gps 开关）
alter table cms_images add column if not exists original_url varchar(1024);
alter table cms_images add column if not exists content_type varchar(64);
alter table cms_images add column if not exists file_size bigint;
alter table cms_images add column if not exists sha256 char(64);
alter table cms_images add column if not exists image_meta jsonb;

create index if not exists idx_cms_images_sha256 on cms_images (sha256);
