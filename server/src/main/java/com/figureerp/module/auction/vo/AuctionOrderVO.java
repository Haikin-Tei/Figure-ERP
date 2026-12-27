package com.figureerp.module.auction.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 拍卖订单出参（列表 / 详情共用）。
 * <p>
 * 状态文案、产品状态中文列表、二手 / 全新文案以及操作开关（canEdit / canCancel / canDelete /
 * nextStatus）都由后端算好，前端照着渲染按钮，不重复写状态机。
 * <p>
 * 买家手机号脱敏：列表接口（AUC-01）不下发明文，{@code customerPhone} 恒为 null、
 * 只给 {@code customerPhoneMasked}；完整手机号只在详情接口（AUC-04）返回。
 */
@Data
@Schema(description = "拍卖订单信息")
public class AuctionOrderVO {

    private Long id;

    @Schema(description = "拍卖单号", example = "AU202612200001")
    private String auctionNo;

    @Schema(description = "拍品展示图片 URL（单张；可空）", example = "/uploads/products/xxx.jpg")
    private String imageUrl;

    @Schema(description = "直播场次 / 直播间名称")
    private String auctionSession;

    @Schema(description = "拍卖成交时间")
    private LocalDateTime auctionTime;

    @Schema(description = "关联手办商品 ID，可为空")
    private Long productId;

    @Schema(description = "拍品名称快照")
    private String productName;

    @Schema(description = "SKU / 货号快照")
    private String productCode;

    @Schema(description = "是否二手：true 二手 / false 全新")
    private Boolean secondHand;

    @Schema(description = "二手 / 全新文案")
    private String secondHandText;

    @Schema(description = "产品状态编码列表（多选，可空）：MISB / OPENED / DISPLAYED / DAMAGED")
    private List<String> productStatuses;

    @Schema(description = "产品状态中文名列表（顺序与编码一致）")
    private List<String> productStatusTexts;

    @Schema(description = "一口价（元）")
    private BigDecimal price;

    @Schema(description = "件数")
    private Integer quantity;

    @Schema(description = "成交金额（元）")
    private BigDecimal totalAmount;

    @Schema(description = "关联大客户 id；散客为空")
    private Long customerId;

    @Schema(description = "买家昵称 / 姓名")
    private String customerName;

    @Schema(description = "买家电话（仅 AUC-04 详情返回完整号码；AUC-01 列表不下发，恒为 null）")
    private String customerPhone;

    @Schema(description = "打码手机号，如 138****8001（列表与详情均返回）")
    private String customerPhoneMasked;

    @Schema(description = "发货仓库 id")
    private Long warehouseId;

    @Schema(description = "发货仓库名称")
    private String warehouseName;

    @Schema(description = "发货仓库地址")
    private String warehouseAddress;

    @Schema(description = "收货地址：省 / 直辖市")
    private String province;

    @Schema(description = "收货地址：市")
    private String city;

    @Schema(description = "收货地址：区 / 县")
    private String district;

    @Schema(description = "收货地址：街道 / 路名 + 门牌号")
    private String addressDetail;

    @Schema(description = "完整收货地址")
    private String receiverAddress;

    @Schema(description = "状态：P 待发货 / S 已发货 / D 已完成 / X 已取消")
    private String status;

    @Schema(description = "状态中文名")
    private String statusText;

    @Schema(description = "发货时间（P → S）")
    private LocalDateTime shipTime;

    @Schema(description = "完成时间（S → D）")
    private LocalDateTime finishTime;

    @Schema(description = "经办人")
    private String operator;

    @Schema(description = "备注")
    private String remark;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    @Schema(description = "当前用户能否编辑（有写权限 且 仅待发货）")
    private Boolean canEdit;

    @Schema(description = "当前用户能否取消（有写权限 且 待发货 / 已发货）")
    private Boolean canCancel;

    @Schema(description = "当前用户能否删除（有写权限 且 待发货 / 已取消）")
    private Boolean canDelete;

    @Schema(description = "下一站状态：P→S、S→D，终态为空")
    private String nextStatus;

    @Schema(description = "下一站按钮文案：发货 / 完成，终态为空")
    private String nextStatusText;
}
