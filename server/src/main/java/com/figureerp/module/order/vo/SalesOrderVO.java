package com.figureerp.module.order.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 订单出参（列表 / 详情共用）。
 * <p>
 * 列表只填主表 + 摘要字段（itemCount / productSummary），{@code items} 为空；
 * 详情才带完整明细，避免一页 20 单拉回几百行明细。
 * <p>
 * {@code canEdit / canCancel / canDelete / nextStatus} 是给前端按钮用的开关，
 * 判定与 Service 的写操作同源，前端不用再抄一遍状态机。
 */
@Data
@Schema(description = "销售订单")
public class SalesOrderVO {

    private Long id;

    @Schema(description = "订单号", example = "SO202612010001")
    private String orderNo;

    @Schema(description = "渠道编码", example = "PDD")
    private String channel;

    @Schema(description = "渠道名称", example = "拼多多")
    private String channelText;

    @Schema(description = "状态：P 待发货 / S 已发货 / D 已完成 / X 已取消")
    private String status;

    @Schema(description = "状态文案")
    private String statusText;

    @Schema(description = "客户昵称 / 姓名")
    private String customerName;

    @Schema(description = "客户电话")
    private String customerPhone;

    @Schema(description = "关联的大客户 id，为空表示散客下单")
    private Long customerId;

    @Schema(description = "发货仓库 id（warehouse.id，即发货地址），老订单可为空", example = "1")
    private Long warehouseId;

    @Schema(description = "发货仓库名称，如「上海库」", example = "上海库")
    private String warehouseName;

    @Schema(description = "发货仓库地址，如「上海市浦东新区新川路180号」")
    private String warehouseAddress;

    @Schema(description = "收货地址：省 / 直辖市")
    private String province;

    @Schema(description = "收货地址：市（直辖市为「市辖区」）")
    private String city;

    @Schema(description = "收货地址：区 / 县")
    private String district;

    @Schema(description = "收货地址：街道 / 路名 + 门牌号")
    private String addressDetail;

    @Schema(description = "完整收货地址：后端按「省 市 区 门牌号」拼好，编辑回填时优先用上面三段")
    private String receiverAddress;

    @Schema(description = "下单时间")
    private LocalDateTime orderTime;

    @Schema(description = "件数合计")
    private Integer totalQuantity;

    @Schema(description = "商品金额合计（元）")
    private BigDecimal itemAmount;

    @Schema(description = "运费（元）")
    private BigDecimal freightAmount;

    @Schema(description = "优惠金额（元）")
    private BigDecimal discountAmount;

    @Schema(description = "实付金额（元）")
    private BigDecimal payAmount;

    @Schema(description = "发货时间")
    private LocalDateTime shipTime;

    @Schema(description = "完成时间")
    private LocalDateTime finishTime;

    @Schema(description = "经办人")
    private String operator;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "明细行数（几款手办）")
    private Integer itemCount;

    @Schema(description = "商品摘要，如「初音未来 雪未来 等 3 款」")
    private String productSummary;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    @Schema(description = "商品明细，仅详情接口返回")
    private List<SalesOrderItemVO> items;

    @Schema(description = "能否编辑：仅「待发货」")
    private Boolean canEdit;

    @Schema(description = "能否取消：待发货 / 已发货")
    private Boolean canCancel;

    @Schema(description = "能否删除：仅「待发货」")
    private Boolean canDelete;

    @Schema(description = "下一站状态：P→S、S→D，终态为空")
    private String nextStatus;

    @Schema(description = "下一站按钮文案：发货 / 完成，终态为空")
    private String nextStatusText;
}
