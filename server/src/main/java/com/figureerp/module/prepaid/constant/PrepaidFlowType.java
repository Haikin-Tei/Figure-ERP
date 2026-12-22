package com.figureerp.module.prepaid.constant;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 储值卡售后流水类型（{@code prepaid_card_flow.type}）。
 * <ul>
 *   <li>{@code C} 消费扣款：客户用卡内余额消费，余额减少，consumed_amount 累加；</li>
 *   <li>{@code T} 退货回退：相关消费发生退货时把消费金额退回卡内，returned_amount 累加；</li>
 *   <li>{@code F} 退卡结算：办理退卡时按规则退款，卡状态变为 R（已退卡）。</li>
 * </ul>
 */
public final class PrepaidFlowType {

    public static final String CONSUME = "C";
    public static final String ROLLBACK = "T";
    public static final String REFUND = "F";

    private static final Map<String, String> TEXT = new LinkedHashMap<>();

    static {
        TEXT.put(CONSUME, "消费扣款");
        TEXT.put(ROLLBACK, "退货回退");
        TEXT.put(REFUND, "退卡结算");
    }

    private PrepaidFlowType() {
    }

    public static boolean isValid(String type) {
        return type != null && TEXT.containsKey(type);
    }

    public static String labelOf(String type) {
        return type == null ? null : TEXT.getOrDefault(type, type);
    }

    public static Map<String, String> dict() {
        return new LinkedHashMap<>(TEXT);
    }
}
