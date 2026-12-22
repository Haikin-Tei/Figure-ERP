package com.figureerp.module.dashboard.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 数据概览 → 运营速览（跨模块的待办 / 存量指标）。
 * <p>
 * 这些数字对应各自模块的列表页，前端点卡片直接跳过去处理：
 * <ul>
 *   <li>待入库单：{@code inbound_order} 入库方向、待入库（D）—— 草稿还没确认入库；</li>
 *   <li>待处理回收单：{@code recycle_order} 待收货（P）+ 待验货（R）；</li>
 *   <li>有效储值卡：{@code prepaid_card_order} 未作废、未退卡、且未过期（长期有效也算）；</li>
 *   <li>储值余额：上述有效卡的到账余额合计 = 实付 + 赠送 − 已消费 + 退货回退；</li>
 *   <li>维护中大客户：{@code key_customer} 未删除且 status = 1；</li>
 *   <li>在售商品：{@code figure_product} 未删除且启用（status = 1）。</li>
 * </ul>
 */
@Data
@Schema(description = "数据概览运营速览")
public class DashboardOpsVO {

    @Schema(description = "待入库单数（入库方向、待入库草稿）")
    private Long pendingInboundCount;

    @Schema(description = "待处理回收单数（待收货 + 待验货）")
    private Long pendingRecycleCount;

    @Schema(description = "有效储值卡张数（未作废、未退卡、未过期）")
    private Long activePrepaidCount;

    @Schema(description = "有效储值卡余额合计（元，含赠送）")
    private BigDecimal prepaidBalance;

    @Schema(description = "维护中大客户数（status = 1）")
    private Long customerCount;

    @Schema(description = "启用手办商品数（status = 1）")
    private Long productCount;
}
