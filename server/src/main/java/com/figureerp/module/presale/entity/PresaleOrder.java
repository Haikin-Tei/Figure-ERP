package com.figureerp.module.presale.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.figureerp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 预售订单（订单管理 → 预售订单 / 新增预售订单）。
 * <p>
 * 一条记录 = 一位客户对一款预售新货的预购单：先付一部分定金，货到后补尾款。
 * {@code totalAmount = unitPrice × quantity}，{@code balanceAmount = totalAmount − depositAmount}，
 * 金额一律后端重算。
 * <p>
 * <b>交期不定、不受时效影响</b>：本表不设到期 / 失效时间，也没有任何按时间自动取消 / 逾期的逻辑；
 * {@code arrivalNote} 只是给人看的到货说明（可空）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("presale_order")
public class PresaleOrder extends BaseEntity {

    /** 预售单号：手填或自动生成 PS + yyyyMMdd + 4 位 */
    private String presaleNo;

    /** 预售下单时间（业务时间） */
    private LocalDateTime presaleTime;

    /** 关联手办商品 figure_product.id，可空 */
    private Long productId;

    /** 预售商品名称快照 */
    private String productName;

    /** SKU / 货号快照 */
    private String productCode;

    /** 件数 */
    private Integer quantity;

    /** 预售价（单价，元） */
    private BigDecimal unitPrice;

    /** 订单总额（元）= 单价 × 件数，后端重算 */
    private BigDecimal totalAmount;

    /** 定金（元）：下单时收取，必须大于 0 且小于订单总额 */
    private BigDecimal depositAmount;

    /** 尾款（元）= 订单总额 − 定金，后端重算 */
    private BigDecimal balanceAmount;

    /** 到货说明（自由文本，可空；交期不定，不设时效） */
    private String arrivalNote;

    /** 大客户 key_customer.id，可空：散客不挂档案 */
    private Long customerId;

    /** 客户姓名 / 昵称（下单时快照） */
    private String customerName;

    /** 客户电话（下单时快照） */
    private String customerPhone;

    /** 发货仓库 warehouse.id，可空 */
    private Long warehouseId;

    /** 收货地址：省 / 直辖市 */
    private String province;

    /** 收货地址：市（直辖市这一级是「市辖区」，拼接完整地址时跳过） */
    private String city;

    /** 收货地址：区 / 县 */
    private String district;

    /** 收货地址：街道 / 路名 + 门牌号 */
    private String addressDetail;

    /** 完整收货地址：后端按「省 市 区 门牌号」拼接 */
    private String receiverAddress;

    /** 状态：P 待付定金 / A 已付定金（待到货）/ B 待付尾款（货到）/ D 已完成 / X 已取消 */
    private String status;

    /** 定金收取时间（P → A） */
    private LocalDateTime depositTime;

    /** 到货时间（A → B） */
    private LocalDateTime arrivalTime;

    /** 尾款收取时间（B → D） */
    private LocalDateTime balanceTime;

    /** 完成时间（B → D） */
    private LocalDateTime finishTime;

    /** 取消时间（→ X） */
    private LocalDateTime cancelTime;

    /** 取消原因（→ X 时写入） */
    private String cancelReason;

    /** 经办人姓名 */
    private String operator;

    /** 备注（状态流转会追加留痕） */
    private String remark;
}
