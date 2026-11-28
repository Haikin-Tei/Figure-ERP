package com.figureerp.module.supplier.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 供应商出参。
 * <p>
 * <b>敏感字段已按当前登录用户处理过</b>：主管级及以上、以及该记录的责任人本人看到明文，
 * 其余人拿到的是打码后的值（{@code masked=true}）。脱敏在 Service 出口统一做，
 * 前端不需要也不应该自己再遮一次 —— 前端遮罩挡不住 F12 看响应。
 * <p>
 * {@code canEdit} / {@code canDelete} 由后端算好，前端照着渲染按钮，
 * 避免「按钮能点但接口 403」。
 */
@Data
@Schema(description = "供应商信息（敏感字段已按权限脱敏）")
public class SupplierVO {

    private Long id;

    @Schema(description = "名称，无权限时打码，如「深圳****」")
    private String name;

    @Schema(description = "渠道类型：C / I / P / S")
    private String type;

    @Schema(description = "渠道类型文案：企业合作 / 个人商户 / 电商平台 / 线下门店")
    private String typeText;

    @Schema(description = "电商平台编码，仅 type=P")
    private String platform;

    @Schema(description = "电商平台文案，仅 type=P")
    private String platformText;

    @Schema(description = "平台店铺名，仅 type=P")
    private String shopName;

    @Schema(description = "购买地点，type=P 或 S")
    private String purchasePlace;

    @Schema(description = "渠道摘要：如「拼多多 · XX模玩店」「上海 · 南京东路」")
    private String channelText;

    @Schema(description = "责任人 sys_user.id")
    private Long buyerId;

    @Schema(description = "责任人姓名")
    private String buyerName;

    @Schema(description = "对方联系人，无权限时保姓打码")
    private String contactName;

    @Schema(description = "联系电话，无权限时保前 3 后 4")
    private String contactPhone;

    private String province;

    private String city;

    private String district;

    @Schema(description = "详细地址，无权限时为 ****")
    private String address;

    @Schema(description = "完整地址（省市区 + 详细地址），无权限时只到区县")
    private String fullAddress;

    @Schema(description = "纳税人识别号，无权限时为 ****")
    private String taxNo;

    private String remark;

    private Integer status;

    @Schema(description = "启用 / 停用")
    private String statusText;

    @Schema(description = "本次返回的数据是否被打码")
    private Boolean masked;

    @Schema(description = "当前用户能否编辑这条记录")
    private Boolean canEdit;

    @Schema(description = "当前用户能否删除这条记录")
    private Boolean canDelete;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
