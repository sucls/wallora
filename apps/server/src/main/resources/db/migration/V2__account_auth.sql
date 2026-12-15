-- 账号与鉴权（阶段 1）：邮箱/手机号 + 密码注册登录所需的密码哈希列。
-- 只存哈希（BCrypt），不存明文或可逆密文；第三方登录账号此列为空。
alter table users add column password_hash varchar(100);

-- 设备与账号绑定关系的查询（登录后回填 devices.user_id）
create index idx_devices_user on devices (user_id);
