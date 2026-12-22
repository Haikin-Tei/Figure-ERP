package com.figureerp.module.order.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 某位大客户的购买记录（大客户页面点「查看」时打开的抽屉）。
 * <p>
 * 一次返回「汇总 + 全部订单 + 每单明细」，前端不用先查订单再逐单查明细：
 * 客户可能只买过两三单，逐单请求纯属浪费；历史单量上千的极端客户也做了上限保护。
 * <p>
 * 汇总口径与订单列表一致：<b>剔除已取消（X）与逻辑删除的订单</b>，
 * 但下面 {@code orders} 里仍然会带上已取消的单并标注状态 —— 让人看到「这单被取消了」，
 * 比直接藏起来更可信。
 */
@Schema(description = "大客户购买记录")
public record CustomerPurchaseHistoryVO(

        @Schema(description = "客户 id")
        Long customerId,

        @Schema(description = "客户姓名")
        String customerName,

        @Schema(description = "有效成交笔数（不含已取消）")
        int orderCount,

        @Schema(description = "累计实付金额（元），不含已取消")
        BigDecimal totalAmount,

        @Schema(description = "首次成交时间")
        LocalDateTime firstOrderTime,

        @Schema(description = "最近成交时间")
        LocalDateTime lastOrderTime,

        @Schema(description = "订单列表，按时间倒序")
        List<Order> orders
) {

    /** 一笔订单的摘要 + 明细行 */
    @Schema(description = "购买记录中的一笔订单")
    public record Order(
            Long id,
            String orderNo,
            String channel,
            String channelText,
            String status,
            String statusText,
            LocalDateTime orderTime,
            BigDecimal payAmount,
            Integer totalQuantity,
            @Schema(description = "该单的商品明细")
            List<Line> lines
    ) {
    }

    /** 一行明细：买的是哪款、几件、单价、小计 */
    @Schema(description = "订单明细行")
    public record Line(
            String productName,
            String productCode,
            Integer quantity,
            BigDecimal unitPrice,
            BigDecimal amount
    ) {
    }
}
