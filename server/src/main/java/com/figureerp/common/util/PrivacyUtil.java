package com.figureerp.common.util;

import org.springframework.util.StringUtils;

/**
 * 隐私字段的校验与脱敏。
 * <p>
 * 约定：身份证号在数据库里**存明文**，所有出参统一经过这里；
 * 管理级调用 {@link #maskIdCard(String, boolean)} 传 true 拿明文，
 * 人事岗传 false 拿掩码，其余角色根本不走这一步（字段不下发）。
 */
public final class PrivacyUtil {

    private static final char[] CHECK_CODES = {'1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'};
    private static final int[] WEIGHTS = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};

    private PrivacyUtil() {
    }

    /**
     * 手机号脱敏：保留前 3 位 + 后 4 位，中间固定 4 个星号（如 13800138001 → 138****8001）。
     * <p>
     * 录入时允许带空格 / 短横线 / +86 前缀，所以先抽出数字再拼：带国家码（13 位且以 86 开头）
     * 保留 {@code +86 } 前缀后按 11 位掩码；不足 7 位（很少见）只留首位；没有数字返回 {@code ****}。
     * 空值返回 {@code null}，前端显示「未留电话」。
     */
    public static String maskPhone(String phone) {
        if (!StringUtils.hasText(phone)) {
            return null;
        }
        String raw = phone.trim();
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) {
            return "****";
        }
        String prefix = "";
        if ((raw.startsWith("+86") || digits.startsWith("86")) && digits.length() == 13) {
            prefix = "+86 ";
            digits = digits.substring(2);
        }
        if (digits.length() < 7) {
            return prefix + digits.charAt(0) + "****";
        }
        return prefix + digits.substring(0, 3) + "****" + digits.substring(digits.length() - 4);
    }

    /**
     * 身份证号脱敏：保留前 6 位与后 4 位，中间补星号。
     * <p>
     * 18 位 → {@code 110101********1234}；15 位 → {@code 110101*****123}。
     * 非法或空值原样返回，避免把脏数据伪装成有效号码。
     */
    public static String maskIdCard(String idCard) {
        return maskIdCard(idCard, false);
    }

    /** full=true 仅用于管理级；其余一律掩码 */
    public static String maskIdCard(String idCard, boolean full) {
        if (!StringUtils.hasText(idCard) || full) {
            return idCard;
        }
        String value = idCard.trim();
        if (value.length() <= 10) {
            return "****";
        }
        return value.substring(0, 6) + "*".repeat(value.length() - 10)
                + value.substring(value.length() - 4);
    }

    /** 15 位纯数字，或 18 位（前 17 位数字 + 校验位数字/X）且校验位正确 */
    public static boolean isValidIdCard(String idCard) {
        if (!StringUtils.hasText(idCard)) {
            return true; // 可空
        }
        String value = idCard.trim();
        if (value.matches("^\\d{15}$")) {
            return true;
        }
        if (!value.matches("^\\d{17}[0-9Xx]$")) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < 17; i++) {
            sum += (value.charAt(i) - '0') * WEIGHTS[i];
        }
        return CHECK_CODES[sum % 11] == Character.toUpperCase(value.charAt(17));
    }
}
