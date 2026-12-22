-- V25: 取消 preview（最长边 1280 预览图）派生档。
-- 原图均值约 300KB、预览图约 150KB，详情/全屏直接加载原图即可获得高清，且省去一档缩放编码与存储；
-- 仅清理派生登记记录，磁盘上的 preview.jpg 由运维脚本/回填流程清理。
DELETE FROM cms_image_files WHERE variant = 'preview';
