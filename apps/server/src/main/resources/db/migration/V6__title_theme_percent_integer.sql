-- standalone_percent 与实体 int 映射保持一致（V5 初版用了 smallint，Hibernate schema 校验期望 integer）。
alter table title_themes alter column standalone_percent type integer;
