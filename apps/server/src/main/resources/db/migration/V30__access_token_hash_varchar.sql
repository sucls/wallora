-- V30: sys_access_tokens.token_hash 使用 varchar(64)（与实体映射一致；V29 已按 char(64) 建表并可能已应用，保留其校验和不变）。
alter table sys_access_tokens alter column token_hash type varchar(64);
