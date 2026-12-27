package com.figureerp.module.presale.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 预售订单出参（列表 / 详情共用）。
 * <p>
 * 状态文案、金额（总额 / 定金 / 尾款）与操作开关（canEdit / canCancel / canDelete /
 * nextStatus / nextStatusText）都由后端算好，前端照着渲染按钮，不重复写状态机。
 * <p>
 * 客户电话脱敏：列表接口（PRS-01）不下发明文，{@code customerPhone} 恒为 {@code null}、
 * 只给 {@code customerPhoneMasked}（如 {@code 138****8001}）；详情接口（PRS-04）返回完整号码，
 * 供列表「眼睛」按需查看与编辑页回填。
 */
@Data
@Schema(description = "预售订单信息")
public class PresaleOrderVO {

    private Long id;

    @Schema(description = "预售单号", example = "PS202612200001")
    private String presaleNo;

    @Schema(description = "预售下单时间")
    private LocalDateTime presaleTime;

    @Schema(description = "关联手办商品 ID，可为空")
    private Long productId;

    @Schema(description = "预售商品名称快照")
    private String productName;

    @Schema(description = "SKU / 货号快照")
    private String productCode;

    @Schema(description = "件数")
    private Integer quantity;

    @Schema(description = "预售价（单价，元）")
    private BigDecimal unitPrice;

    @Schema(description = "订单总额（元）")
    private BigDecimal totalAmount;

    @Schema(description = "定金（元）")
    private BigDecimal depositAmount;

    @Schema(description = "尾款（元）")
    private BigDecimal balanceAmount;

    @Schema(description = "到货说明（交期不定，不设时效）")
    private String arrivalNote;

    @Schema(description = "关联大客户 id；散客为空")
    private Long customerId;

    @Schema(description = "客户姓名 / 昵称")
    private String customerName;

    @Schema(description = "完整客户电话：仅 PRS-04 详情返回；PRS-01 列表不下发，恒为 null", example = "13800138001")
    private String customerPhone;

    @Schema(description = "客户电话掩码（保留前 3 后 4，如 138****8001；列表用于展示，点眼睛调详情看完整号码）", example = "138****8001")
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

    @Schema(description = "状态：P 待付定金 / A 已付定金 / B 待付尾款 / D 已完成 / X 已取消")
    private String status;

    @Schema(description = "状态中文名")
    private String statusText;

    @Schema(description = "定金收取时间（P → A）")
    private LocalDateTime depositTime;

    @Schema(description = "到货时间（A → B）")
    private LocalDateTime arrivalTime;

    @Schema(description = "尾款收取时间（B → D）")
    private LocalDateTime balanceTime;

    @Schema(description = "完成时间（B → D）")
    private LocalDateTime finishTime;

    @Schema(description = "取消时间（→ X）")
    private LocalDateTime cancelTime;

    @Schema(description = "取消原因（→ X 时写入）")
    private String cancelReason;

    @Schema(description = "经办人")
    private String operator;

    @Schema(description = "备注")
    private String remark;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    @Schema(description = "当前用户能否编辑（有写权限 且 待付定金 / 已付定金 / 待付尾款）")
    private Boolean canEdit;

    @Schema(description = "当前用户能否取消（有写权限 且 未完成）")
    private Boolean canCancel;

    @Schema(description = "当前用户能否删除（有写权限 且 待付定金 / 已取消）")
    private Boolean canDelete;

    @Schema(description = "下一站状态：P→A、A→B、B→D，终态为空")
    private String nextStatus;

    @Schema(description = "下一站按钮文案：确认收定金 / 确认到货 / 确认收尾款，终态为空")
    private String nextStatusText;
}
