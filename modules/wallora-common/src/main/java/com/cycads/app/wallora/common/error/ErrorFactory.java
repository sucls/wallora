package com.cycads.app.wallora.common.error;

import java.util.StringJoiner;

/**
 * 业务异常统一工厂：各模块的异常工具类（如 {@code IngestException}）都委托到这里，
 * 保证错误码、消息格式化与 cause 保留方式一致。
 *
 * <p>消息格式约定（两个参数以上或带占位符时）：
 * <ul>
 *   <li>{@code format("分页游标非法: {}", cursor)}：按顺序替换 {@code {}} 占位符；</li>
 *   <li>{@code format("分页游标非法", cursor)}：没有占位符时自动拼成 {@code 消息: 参数}，
 *       若消息里已经包含该参数文本（如调用方自行拼串）则不重复拼接；</li>
 *   <li>多个参数没有占位符时用逗号连接。</li>
 * </ul>
 */
public final class ErrorFactory {

    private ErrorFactory() {
    }

    /** 直接使用错误码默认消息。 */
    public static BusinessException of(ErrorCode code) {
        return new BusinessException(code);
    }

    /** 指定错误码并格式化消息，支持 {@code {}} 占位符或末尾追加参数。 */
    public static BusinessException of(ErrorCode code, String message, Object... args) {
        return new BusinessException(code, format(message, args));
    }

    /** 指定错误码、消息并保留 cause（不参与消息拼接）。 */
    public static BusinessException of(ErrorCode code, String message, Throwable cause) {
        return new BusinessException(code, message == null ? code.message() : message, cause);
    }

    public static String format(String message, Object... args) {
        String template = message == null ? "" : message;
        if (args == null || args.length == 0) {
            return template;
        }
        if (template.contains("{}")) {
            StringBuilder sb = new StringBuilder(template.length() + 32);
            int from = 0;
            int argIndex = 0;
            int placeholder;
            while (argIndex < args.length && (placeholder = template.indexOf("{}", from)) >= 0) {
                sb.append(template, from, placeholder).append(args[argIndex++]);
                from = placeholder + 2;
            }
            sb.append(template.substring(from));
            while (argIndex < args.length) {
                sb.append(", ").append(args[argIndex++]);
            }
            return sb.toString();
        }
        if (args.length == 1) {
            String value = String.valueOf(args[0]);
            if (value.isEmpty() || template.contains(value)) {
                return template;
            }
            String separator = (template.endsWith(":") || template.endsWith("：") || template.endsWith(" "))
                    ? "" : ": ";
            return template + separator + value;
        }
        StringJoiner joiner = new StringJoiner(", ");
        for (Object arg : args) {
            joiner.add(String.valueOf(arg));
        }
        String base = template.isEmpty() ? "" : template + ": ";
        return base + joiner;
    }
}
