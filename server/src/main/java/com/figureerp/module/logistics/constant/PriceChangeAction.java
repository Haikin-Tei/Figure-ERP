package com.figureerp.module.logistics.constant;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 变更明细的动作（{@code logistics_price_change_item.action}）。
 * <p>
 * 与 {@link PriceChangeType} 的区别：类型描述「整张单在做什么」，动作描述「这一条明细在做什么」。
 * 批量设置全国价里既有已存在省份的 {@link #UPDATE}，也有第一次录入的 {@link #CREATE}，
 * 两者混在一张单里，审批通过时要分别走 update 与 insert。
 */
public final class PriceChangeAction {

    /** 新增一条价格：{@code price_id} 为空，通过时 insert */
    public static final String CREATE = "CREATE";

    /** 修改一条价格：通过时按明细里的新值覆盖 */
    public static final String UPDATE = "UPDATE";

    /** 删除一条价格：通过时才真正逻辑删除，驳回则恢复原来的状态 */
    public static final String DELETE = "DELETE";

    /** 启用 / 停用：只改 {@code status} */
    public static final String STATUS = "STATUS";

    private static final Map<String, String> TEXT = new LinkedHashMap<>();

    static {
        TEXT.put(CREATE, "新增");
        TEXT.put(UPDATE, "修改");
        TEXT.put(DELETE, "删除");
        TEXT.put(STATUS, "启停");
    }

    private PriceChangeAction() {
    }

    public static boolean isValid(String action) {
        return TEXT.containsKey(action);
    }

    public static String labelOf(String action) {
        return TEXT.getOrDefault(action, action);
    }

    public static Map<String, String> dict() {
        return new LinkedHashMap<>(TEXT);
    }
}
