package com.figureerp.module.stock.converter;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 出库类型常量（与 inbound_order.inbound_type 在 direction = OUT 时的取值一一对应）。
 * <p>
 * 可选的四类对应「非采购销售主链路」之外的实际场景，入库类型见 {@link InboundType}：
 * <ul>
 *   <li>S 销售出库：卖给客户 / 门店发货；</li>
 *   <li>D 报损出库：破损、报废、质量问题，也就是账上要认亏的那部分；</li>
 *   <li>U 领用出库：内部领用、样品、赠品、展会带走；</li>
 *   <li>A 盘点盘亏：账面比实物多，按盘点结果冲减。</li>
 * </ul>
 * 另有一个不对用户开放的 T 调拨出库：转储确认时自动生成的「转储出」台账记录用这个类型，
 * 手工出库表单里不提供该项 —— 库位之间搬货请走「转储」，那条链路才会同时动两端库存。
 * 所以 {@link #dict()} 只返回可选项，{@link #isValid(String)} 也只认这四项。
 */
public final class OutboundType {

    public static final String SALES = "S";
    public static final String LOSS = "D";
    public static final String USE = "U";
    public static final String STOCKTAKE = "A";
    /** 调拨出库：仅转储自动生成的记录使用，不开放手工选择 */
    public static final String TRANSFER = "T";

    /** 全部取值 → 文案（含不对外开放的 T，保证历史 / 自动生成的记录也能正确显示） */
    private static final Map<String, String> TEXT = new LinkedHashMap<>();
    /** 前端下拉里可以选的类型 */
    private static final List<String> SELECTABLE = List.of(SALES, LOSS, USE, STOCKTAKE);

    static {
        TEXT.put(SALES, "销售出库");
        TEXT.put(LOSS, "报损出库");
        TEXT.put(USE, "领用出库");
        TEXT.put(STOCKTAKE, "盘点盘亏");
        TEXT.put(TRANSFER, "调拨出库");
    }

    private OutboundType() {
    }

    /** 只认手工可选的四种；T 由转储内部生成，不接受前端传入 */
    public static boolean isValid(String type) {
        return SELECTABLE.contains(type);
    }

    /** 文案解析覆盖全部取值，包括转储生成的 T */
    public static String labelOf(String type) {
        return TEXT.getOrDefault(type, type);
    }

    /** 前端下拉用的字典（不含 T） */
    public static Map<String, String> dict() {
        Map<String, String> selectable = new LinkedHashMap<>();
        for (String code : SELECTABLE) {
            selectable.put(code, TEXT.get(code));
        }
        return selectable;
    }
}
