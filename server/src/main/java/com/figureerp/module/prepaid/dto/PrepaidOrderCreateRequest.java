package com.figureerp.module.prepaid.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 客户购买储值卡（售卡下单）入参。
 * <p>
 * 只选模板 + 客户 + 购买时间：金额、有效期、可延期月数都按模板快照落库，前端不传也不参与计算；
 * 订单号（PC + yyyyMMdd + 4 位）与卡号（CD + yyyyMMdd + 4 位）一律后端生成。
 */
@Data
@Schema(description = "客户购买储值卡入参")
public class PrepaidOrderCreateRequest {

    @Schema(description = "储值卡模板 id（必须是启用中的模板）", requiredMode = Schema.RequiredMode.REQUIRED, example = "2")
    @NotNull(message = "请选择储值卡模板")
    private Long templateId;

    @Schema(description = "关联大客户 id（key_customer.id），可空；散客不挂档案", example = "1")
    private Long customerId;

    @Schema(description = "客户姓名 / 称呼", requiredMode = Schema.RequiredMode.REQUIRED, example = "沈亦舟")
    @NotBlank(message = "客户姓名不能为空")
    @Size(max = 80, message = "客户姓名最多 80 个字符")
    private String customerName;

    @Schema(description = "客户电话；可空，关联大客户且未填时用档案电话补齐", example = "13800138001")
    @Size(max = 30, message = "客户电话最多 30 个字符")
    @Pattern(regexp = "^$|^[0-9+\\-\\s]{6,30}$", message = "客户电话格式不正确（只接受数字、空格、+ 和 -）")
    private String customerPhone;

    @Schema(description = "购买时间（有效期起算点）", requiredMode = Schema.RequiredMode.REQUIRED, example = "2026-12-20 12:30:00")
    @NotNull(message = "请选择购买时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime buyTime;

    @Schema(description = "备注", example = "客户到店购买，已当面说明有效期规则")
    @Size(max = 500, message = "备注最多 500 个字符")
    private String remark;
}
