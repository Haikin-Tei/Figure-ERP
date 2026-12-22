package com.figureerp.module.prepaid.constant;

/**
 * 储值卡模板状态（{@code prepaid_card_template.status}）。
 * <p>
 * 编辑模板内容不会下架；只有「停用」才让模板不再出现在售卡的下拉里。
 * 已有售卡记录的模板不允许删除（历史订单的快照不受影响，但 template_id 要能回查），
 * 不想再用就停用。
 */
public final class PrepaidTemplateStatus {

    /** 启用：可被选中用于售卡 */
    public static final int ENABLED = 1;
    /** 停用：保留历史卡，不再出现在售卡下拉 */
    public static final int DISABLED = 0;

    private PrepaidTemplateStatus() {
    }

    public static boolean isValid(Integer status) {
        return status != null && (status == ENABLED || status == DISABLED);
    }

    public static String labelOf(Integer status) {
        if (status == null) {
            return "未知";
        }
        if (status == ENABLED) {
            return "启用";
        }
        if (status == DISABLED) {
            return "停用";
        }
        return "未知";
    }
}
