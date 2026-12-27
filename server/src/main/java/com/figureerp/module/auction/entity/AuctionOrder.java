package com.figureerp.module.auction.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.figureerp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 拍卖订单（订单管理 → 拍卖订单 / 新增拍卖订单）。
 * <p>
 * 一条记录 = 一件拍品在直播间按「一口价」成交的订单（不设竞价过程，成交价即 price）。
 * 拍品多为二手闲置手办：{@code secondHand} 区分二手 / 全新（分类与筛选）；
 * 产品状态 {@code productStatus} 为多选（逗号分隔的编码，二手 / 全新均可选、可空）；
 * 展示图片 {@code imageUrl} 记录拍品图片，方便列表辨认是哪一件。
 * <p>
 * 与销售订单同一口径：只记交易事实、<b>不扣库存</b>；金额由后端重算
 * （{@code totalAmount = price × quantity}），状态沿用销售订单状态机
 * （P 待发货 → S 已发货 → D 已完成，P / S 可取消成 X）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("auction_order")
public class AuctionOrder extends BaseEntity {

    /** 拍卖单号：手填或自动生成 AU + yyyyMMdd + 4 位 */
    private String auctionNo;

    /** 拍品展示图片 URL（单张；/uploads/... 或外链），可空 */
    private String imageUrl;

    /** 直播场次 / 直播间名称 */
    private String auctionSession;

    /** 拍卖成交时间 */
    private LocalDateTime auctionTime;

    /** 关联手办商品 figure_product.id，可空（二手 / 未建档拍品） */
    private Long productId;

    /** 拍品名称快照 */
    private String productName;

    /** SKU / 货号快照 */
    private String productCode;

    /** 是否二手：true 二手（闲置）/ false 全新 */
    private Boolean secondHand;

    /** 产品状态（多选，逗号分隔）：MISB / OPENED / DISPLAYED / DAMAGED */
    private String productStatus;

    /** 一口价（成交单价，元） */
    private BigDecimal price;

    /** 件数 */
    private Integer quantity;

    /** 成交金额（元）= 一口价 × 件数，后端重算 */
    private BigDecimal totalAmount;

    /** 大客户 key_customer.id，可空：散客不挂档案 */
    private Long customerId;

    /** 买家昵称 / 姓名（成交时快照） */
    private String customerName;

    /** 买家电话（成交时快照） */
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

    /** 状态：P 待发货 / S 已发货 / D 已完成 / X 已取消 */
    private String status;

    /** 发货时间（P → S） */
    private LocalDateTime shipTime;

    /** 完成时间（S → D） */
    private LocalDateTime finishTime;

    /** 经办人姓名 */
    private String operator;

    /** 备注（状态流转会追加留痕） */
    private String remark;
}
