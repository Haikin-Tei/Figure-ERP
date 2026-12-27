package com.figureerp.module.stock.converter;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 转储单状态常量（与 transfer_order.status 的 char(1) 取值一一对应）。
 * <p>
 * v2.38 起改为审批流：新建只生成申请，不动库存；审核通过后进入「转储中」，
 * 最后由物流人员或管理员点击「转储完成」才真正变动库存并生成台账。
 * <pre>
 *   W 待审核 ──审核通过──▶ A 转储中 ──转储完成──▶ C 已转储 ──作废──▶ X 已作废
 *     │                       │
 *     └──审核驳回──▶ R 已驳回   └──作废（未动库存）──▶ X 已作废
 * </pre>
 * 只有 C 已转储才真正搬过库存；X 作废可能是 A 阶段直接作废（未动库存），
 * 也可能是 C 阶段作废（已回滚库存并作废台账）。R 已驳回与 X 已作废为终态。
 */
public final class TransferStatus {

    /** 待审核：新建后的初始状态，库存未变动，等待主管级及以上审核 */
    public static final String WAITING_AUDIT = "W";
    /** 转储中：审核已通过，库存仍未变动，等待物流人员 / 管理员点击「转储完成」 */
    public static final String IN_TRANSIT = "A";
    /** 已转储：转储完成，库存已从源库位搬到目标库位，并已生成两条台账 */
    public static final String CONFIRMED = "C";
    /** 已驳回：审核未通过（终态，库存未变动） */
    public static final String REJECTED = "R";
    /** 已作废：未完成前作废（库存未变动）或已转储后作废（库存已回滚） */
    public static final String CANCELLED = "X";

    private static final Map<String, String> TEXT = new LinkedHashMap<>();

    static {
        TEXT.put(WAITING_AUDIT, "待审核");
        TEXT.put(IN_TRANSIT, "转储中");
        TEXT.put(CONFIRMED, "已转储");
        TEXT.put(REJECTED, "已驳回");
        TEXT.put(CANCELLED, "已作废");
    }

    private TransferStatus() {
    }

    public static String labelOf(String status) {
        return TEXT.getOrDefault(status, status);
    }

    public static Map<String, String> dict() {
        return new LinkedHashMap<>(TEXT);
    }
}
