package com.figureerp.module.logistics.constant;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 物流价格变更单的变更类型（{@code logistics_price_change.change_type}）。
 * <p>
 * 拆这五类的目的是让审批人一眼看出「这次改动的性质」：
 * 单条调价要逐条核对，批量设置全国价要核对整套价格体系，删除和启停则直接影响能不能报出价。
 * <p>
 * 类型只影响展示与筛选，不参与权限判断 —— 谁能提交、谁能审由申请人的角色层级决定，
 * 与「改了几条」无关。
 */
public final class PriceChangeType {

    /** 单条新增：给某条路线补一档价格 */
    public static final String SINGLE_CREATE = "S";

    /** 单条修改：调整某条路线的首重 / 续重 */
    public static final String SINGLE_UPDATE = "U";

    /** 单条删除：下线某条路线 */
    public static final String SINGLE_DELETE = "D";

    /** 启停：只改状态，不动价格 */
    public static final String TOGGLE_STATUS = "T";

    /** 批量设置：某供应商从固定出发地发往全国的一整套价格 */
    public static final String BATCH = "B";

    private static final Map<String, String> TEXT = new LinkedHashMap<>();

    static {
        TEXT.put(SINGLE_CREATE, "单条新增");
        TEXT.put(SINGLE_UPDATE, "单条修改");
        TEXT.put(SINGLE_DELETE, "单条删除");
        TEXT.put(TOGGLE_STATUS, "启停变更");
        TEXT.put(BATCH, "批量设置全国价");
    }

    private PriceChangeType() {
    }

    public static boolean isValid(String type) {
        return TEXT.containsKey(type);
    }

    public static String labelOf(String type) {
        return TEXT.getOrDefault(type, type);
    }

    public static Map<String, String> dict() {
        return new LinkedHashMap<>(TEXT);
    }
}
