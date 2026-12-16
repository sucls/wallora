-- storage_settings.id 与实体 Integer 映射保持一致（V8 初版为 smallint，Hibernate schema 校验期望 integer）。
alter table storage_settings alter column id type integer;
