package com.figureerp.module.customer.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/**
 * 新增 / 编辑大客户入参。
 * <p>
 * 只有姓名必填 —— 大客户往往先加微信、后补信息，卡在「手机号必填」上会让人干脆不录。
 * 生日、地址都可以后补；但一旦填了生日，生日提醒就能用上。
 * <p>
 * 编辑时传空字符串表示清空对应字段（手机号 / 地址 / 备注等）。
 * {@code status} 不传时：新增默认「维护中」，编辑保持原状态。
 */
@Data
@Schema(description = "大客户保存参数")
public class KeyCustomerSaveRequest {

    @Schema(description = "客户姓名 / 称呼", requiredMode = Schema.RequiredMode.REQUIRED, example = "沈亦舟")
    @NotBlank(message = "客户姓名不能为空")
    @Size(max = 80, message = "客户姓名最多 80 个字符")
    private String name;

    @Schema(description = "手机号", example = "13800138001")
    @Size(max = 30, message = "手机号最多 30 个字符")
    @Pattern(regexp = "^$|^[0-9+\\-\\s]{6,30}$", message = "手机号格式不正确（只接受数字、空格、+ 和 -）")
    private String phone;

    @Schema(description = "生日（含年份）", example = "1995-08-12")
    private LocalDate birthday;

    @Schema(description = "省 / 直辖市")
    @Size(max = 50, message = "省份最多 50 个字符")
    private String province;

    @Schema(description = "市")
    @Size(max = 50, message = "城市最多 50 个字符")
    private String city;

    @Schema(description = "区 / 县")
    @Size(max = 50, message = "区县最多 50 个字符")
    private String district;

    @Schema(description = "常用收货地址（街道 / 门牌）")
    @Size(max = 200, message = "详细地址最多 200 个字符")
    private String address;

    @Schema(description = "备注：偏好、送礼习惯等")
    @Size(max = 500, message = "备注最多 500 个字符")
    private String remark;

    @Schema(description = "1 维护中 / 0 停止维护；不传时新增默认 1，编辑保持原值")
    private Integer status;
}
