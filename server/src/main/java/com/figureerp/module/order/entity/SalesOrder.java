package com.figureerp.module.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.figureerp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 销售订单（全渠道）。
 * <p>
 * 一条记录 = 一笔在某个渠道成交的订单。这里只管「卖了什么、卖多少钱、发没发」，
 * <b>不直接扣库存</b> —— 库存在出库单里减，和物流单一样把「交易事实」与「库存事实」分开，
 * 避免渠道退单、拆单时库存账被来回改乱。
 * <p>
 * 金额字段的口径统一写在后端（{@code SalesOrderService#fillTotals}）：
 * item_amount 按明细重算，pay_amount = 商品金额 + 运费 - 优惠，
 * 前端只负责显示，不参与计算，避免两边算出两个数。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sales_order")
public class SalesOrder extends BaseEntity {

    /** 订单号：渠道原始单号手填；留空自动生成 SO + yyyyMMdd + 4 位 */
    private String orderNo;

    /** 销售渠道编码，见 SalesChannel */
    private String channel;

    /** W 待审批 / P 待发货 / S 已发货 / D 已完成 / R 已驳回 / X 已取消 */
    private String status;

    /** 客户昵称 / 姓名 */
    private String customerName;

    /** 客户电话（下单时快照） */
    private String customerPhone;

    /** 大客户 key_customer.id，可空：散客下单不挂档案 */
    private Long customerId;

    /**
     * 发货仓库（发货地址），warehouse.id。
     * <p>
     * 目前实际只有上海库，录单默认选中；以后新增正常仓在仓库设置里维护即可，
     * 不用改表。可空仅为了兼容老订单，新单由 Service 缺省填首个「使用中 + 正常仓」。
     */
    private Long warehouseId;

    /** 收货地址：省 / 直辖市 */
    private String province;

    /** 收货地址：市（直辖市地址里是「市辖区」，拼接完整地址时会跳过） */
    private String city;

    /** 收货地址：区 / 县 */
    private String district;

    /** 收货地址：街道 / 路名 + 门牌号 */
    private String addressDetail;

    /**
     * 收货地址摘要（完整地址）。
     * <p>
     * 由 {@code SalesOrderService#resolveReceiverAddress} 按「省 市 区 门牌号」拼成，
     * 物流面单、导出、详情页都读这一个字段；三段原始值另存，
     * 是为了以后按省统计运费 / 修改地址时能回填到联动框，不用再解析字符串。
     */
    private String receiverAddress;

    /** 下单时间 */
    private LocalDateTime orderTime;

    /** 件数合计，按明细重算 */
    private Integer totalQuantity;

    /** 商品金额合计（元），按明细「单价 × 件数」重算 */
    private BigDecimal itemAmount;

    /** 运费（元） */
    private BigDecimal freightAmount;

    /** 优惠金额（元） */
    private BigDecimal discountAmount;

    /** 实付金额（元）= 商品金额 + 运费 - 优惠，后端算 */
    private BigDecimal payAmount;

    /** 发货时间：P → S 时写入 */
    private LocalDateTime shipTime;

    /** 完成时间：S → D 时写入 */
    private LocalDateTime finishTime;

    /** 审批人 sys_user.id（仅低价待审批单填写） */
    private Long approveUserId;

    /** 审批人姓名快照 */
    private String approveUserName;

    /** 审批时间（通过 / 驳回时写入） */
    private LocalDateTime approveTime;

    /** 审批意见 / 驳回原因 */
    private String approveRemark;

    /** 经办人姓名 */
    private String operator;

    /** 备注 */
    private String remark;
}
