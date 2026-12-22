package com.figureerp.module.customer.constant;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 大客户维护状态（key_customer.status 取值）。
 * <p>
 * 这个模块<b>不做物理删除</b>：客户一旦成过交，订单里就留下了 customer_id，
 * 把档案删掉会让「这个客户以前买过什么」变成孤儿数据。
 * 所以只用状态表达「还要不要继续维护」：
 * <ul>
 *   <li>{@link #MAINTAINING} 维护中：正常出现在列表和订单录单的客户下拉里，生日提醒也会算它；</li>
 *   <li>{@link #STOPPED} 停止维护：档案保留、历史订单仍可回查，但不再参与生日提醒，
 *       也不会出现在录单下拉里 —— 相当于「休眠客户」。</li>
 * </ul>
 */
public final class CustomerStatus {

    /** 维护中 */
    public static final int MAINTAINING = 1;

    /** 停止维护 */
    public static final int STOPPED = 0;

    private static final Map<Integer, String> TEXT = new LinkedHashMap<>();

    static {
        TEXT.put(MAINTAINING, "维护中");
        TEXT.put(STOPPED, "停止维护");
    }

    private CustomerStatus() {
    }

    public static boolean isValid(Integer status) {
        return status != null && TEXT.containsKey(status);
    }

    public static String labelOf(Integer status) {
        return TEXT.getOrDefault(status, "未知");
    }

    public static Map<Integer, String> dict() {
        return new LinkedHashMap<>(TEXT);
    }
}
