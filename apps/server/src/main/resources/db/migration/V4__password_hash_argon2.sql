-- 密码哈希升级为 Argon2id 后字符串长度约 97~101 字符，放宽列长度；BCrypt 历史哈希仍兼容校验并在登录后升级。
ALTER TABLE users ALTER COLUMN password_hash TYPE varchar(255);
