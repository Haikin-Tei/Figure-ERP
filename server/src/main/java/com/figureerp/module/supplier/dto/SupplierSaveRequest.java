package com.figureerp.module.supplier.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新增 / 编辑供应商入参。
 * <p>
 * 必填只有名称和类型；其余按类型选填：
 * <ul>
 *   <li>type=P（电商平台）：{@code platform} 必填，{@code shopName} 建议填；</li>
 *   <li>type=S（线下门店）：{@code purchasePlace} 必填；</li>
 *   <li>type=C / I：地址与联系人按实际情况填。</li>
 * </ul>
 * {@code buyerId} 不传时取当前登录用户。非主管级只能把自己设为责任人。
 * 编辑时传空字符串表示清空对应字段（platform / shopName / 地址 / 备注等）。
 */
@Data
@Schema(description = "供应商保存参数")
public class SupplierSaveRequest {

    @Schema(description = "名称：企业全称 / 个体户或店名 / 平台店铺名", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "供应商名称不能为空")
    @Size(max = 120, message = "供应商名称最多 120 个字符")
    private String name;

    @Schema(description = "渠道类型：C 企业合作 / I 个人商户 / P 电商平台 / S 线下门店", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "请选择渠道类型")
    @Pattern(regexp = "^[CIPS]$", message = "渠道类型只能是 C / I / P / S")
    private String type;

    @Schema(description = "电商平台，type=P 时必填", example = "PDD")
    @Size(max = 8, message = "平台编码过长")
    private String platform;

    @Schema(description = "平台店铺名，type=P 时使用")
    @Size(max = 120, message = "店铺名最多 120 个字符")
    private String shopName;

    @Schema(description = "购买地点：商场 / 门店 / 展会，type=P 或 S 时填写")
    @Size(max = 200, message = "购买地点最多 200 个字符")
    private String purchasePlace;

    @Schema(description = "责任人 sys_user.id，不传取当前登录用户")
    private Long buyerId;

    @Schema(description = "对方联系人")
    @Size(max = 60, message = "联系人最多 60 个字符")
    private String contactName;

    @Schema(description = "联系电话")
    @Size(max = 30, message = "联系电话最多 30 个字符")
    private String contactPhone;

    @Schema(description = "省 / 直辖市")
    @Size(max = 50, message = "省份最多 50 个字符")
    private String province;

    @Schema(description = "市")
    @Size(max = 50, message = "城市最多 50 个字符")
    private String city;

    @Schema(description = "区 / 县")
    @Size(max = 50, message = "区县最多 50 个字符")
    private String district;

    @Schema(description = "详细地址（门牌），对无权限用户隐藏")
    @Size(max = 200, message = "详细地址最多 200 个字符")
    private String address;

    @Schema(description = "纳税人识别号，企业合作可能需要")
    @Size(max = 50, message = "纳税人识别号最多 50 个字符")
    private String taxNo;

    @Schema(description = "备注")
    @Size(max = 500, message = "备注最多 500 个字符")
    private String remark;

    @Schema(description = "1 启用 / 0 停用，默认 1；编辑时不传保持原状态")
    private Integer status;
}
