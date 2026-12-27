package com.figureerp.module.recycle.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 回收单出参。
 * <p>
 * 状态中文、成色中文、以及当前用户能否操作（canEdit / canReceive / canInspect /
 * canCancel / canDelete）都由后端按状态与权限算好，前端照着渲染按钮，
 * 避免「按钮能点但接口 403」或「列表里有按钮、点进去不能用」。
 */
@Data
@Schema(description = "回收单信息")
public class RecycleOrderVO {

    private Long id;

    @Schema(description = "回收单号")
    private String recycleNo;

    @Schema(description = "展示图片 URL（可空；列表缩略图与详情共用）")
    private String imageUrl;

    @Schema(description = "关联大客户 id；散客为空")
    private Long customerId;

    @Schema(description = "客户姓名 / 称呼")
    private String customerName;

    @Schema(description = "完整客户电话：仅 REC-04 详情返回；REC-01 列表不下发，恒为 null")
    private String customerPhone;

    @Schema(description = "打码客户电话（保留前 3 后 4，如 138****8001），列表与详情都返回")
    private String customerPhoneMasked;

    @Schema(description = "回收商品名称 / 描述")
    private String itemName;

    @Schema(description = "成色编码：MISB / OPENED / DISPLAYED / DAMAGED")
    private String itemCondition;

    @Schema(description = "成色中文名")
    private String itemConditionText;

    @Schema(description = "回收件数")
    private Integer quantity;

    @Schema(description = "客户期望价（元）")
    private BigDecimal expectedAmount;

    @Schema(description = "我方初估报价（元）")
    private BigDecimal offerAmount;

    @Schema(description = "最终收购价 / 打款金额（元），验货通过时写入")
    private BigDecimal payAmount;

    @Schema(description = "客户寄回快递公司")
    private String expressCompany;

    @Schema(description = "客户寄回快递单号")
    private String trackingNo;

    @Schema(description = "状态：P 待收货 / R 待验货 / D 已收购 / J 已退回 / X 已取消")
    private String status;

    @Schema(description = "状态中文名")
    private String statusText;

    @Schema(description = "确认收货时间（P → R）")
    private LocalDateTime receivedTime;

    @Schema(description = "验货通过 / 收购时间（R → D）")
    private LocalDateTime purchasedTime;

    @Schema(description = "打款给客户时间（R → D）")
    private LocalDateTime payTime;

    @Schema(description = "验货未通过 / 退回原因（R → J）")
    private String rejectReason;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "建单人（经办人）")
    private String operator;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    @Schema(description = "当前用户能否编辑（仅待收货）")
    private Boolean canEdit;

    @Schema(description = "当前用户能否确认收货（仅待收货）")
    private Boolean canReceive;

    @Schema(description = "当前用户能否验货处理（仅待验货）")
    private Boolean canInspect;

    @Schema(description = "当前用户能否取消（仅待收货）")
    private Boolean canCancel;

    @Schema(description = "当前用户能否删除（仅已取消）")
    private Boolean canDelete;
}
