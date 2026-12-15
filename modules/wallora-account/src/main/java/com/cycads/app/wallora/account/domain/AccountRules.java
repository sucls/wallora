package com.cycads.app.wallora.account.domain;

import java.util.regex.Pattern;

/** 账号相关的输入校验规则（注册、引导管理员、游客设备指纹共用一份）。 */
public final class AccountRules {

    /** 仅做基本格式校验：最终可达性由后续邮箱/短信验证承担（首版未接入）。 */
    public static final Pattern EMAIL = Pattern.compile("^[^@\\s]{1,64}@[^@\\s]{1,190}$");
    /** 中国大陆手机号。 */
    public static final Pattern PHONE = Pattern.compile("^1[3-9]\\d{9}$");
    /** 客户端生成的设备指纹：16–64 位字母、数字、下划线、短横线。 */
    public static final Pattern DEVICE_FP = Pattern.compile("^[A-Za-z0-9_-]{16,64}$");

    public static final int PASSWORD_MIN = 8;
    public static final int PASSWORD_MAX = 64;

    private AccountRules() {
    }

    public static boolean isEmail(String value) {
        return value != null && EMAIL.matcher(value).matches();
    }

    public static boolean isPhone(String value) {
        return value != null && PHONE.matcher(value).matches();
    }

    public static boolean isDeviceFp(String value) {
        return value != null && DEVICE_FP.matcher(value).matches();
    }

    public static boolean isAcceptablePassword(String password) {
        return password != null
                && password.length() >= PASSWORD_MIN
                && password.length() <= PASSWORD_MAX;
    }
}
