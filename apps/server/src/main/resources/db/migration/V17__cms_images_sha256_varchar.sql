-- V17（ADR-009 修正）：V16 将 cms_images.sha256 定义为定长 char(64)，统一改为 varchar(64)。
-- 保持已应用的 V16 不变（校验和与历史一致），通过新迁移修正列类型，全新库与已有库最终结构一致。
-- 幂等保护：若列已是 varchar(64)（例如手工调整过表结构）则跳过。
do $$
begin
    if exists (
        select 1 from information_schema.columns
        where table_schema = current_schema()
          and table_name = 'cms_images'
          and column_name = 'sha256'
          and (data_type <> 'character varying' or character_maximum_length <> 64)
    ) then
        alter table cms_images alter column sha256 type varchar(64);
    end if;
end $$;
