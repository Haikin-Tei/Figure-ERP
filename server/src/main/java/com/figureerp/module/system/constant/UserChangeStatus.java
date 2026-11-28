package com.figureerp.module.system.constant;

import lombok.Getter;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 员工信息变更单状态。
 * <p>
 * P 待审批 → A 已通过 / R 已驳回；P 也可以由申请人 C 撤销。
 * 只有 P 状态能审批 / 撤销，A/R/C 都是终态。
 */
@Getter
public enum UserChangeStatus {

    PENDING("P", "待审批"),
    APPROVED("A", "已通过"),
    REJECTED("R", "已驳回"),
    CANCELLED("C", "已撤销");

    private final String code;
    private final String label;

    UserChangeStatus(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public static String labelOf(String code) {
        for (UserChangeStatus status : values()) {
            if (status.code.equals(code)) {
                return status.label;
            }
        }
        return "未知";
    }

    public static boolean isPending(String code) {
        return PENDING.code.equals(code);
    }

    public static Map<String, String> dict() {
        Map<String, String> result = new LinkedHashMap<>();
        for (UserChangeStatus status : values()) {
            result.put(status.code, status.label);
        }
        return result;
    }
}
