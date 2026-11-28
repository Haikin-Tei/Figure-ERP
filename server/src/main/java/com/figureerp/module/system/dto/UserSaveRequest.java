package com.figureerp.module.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 新增 / 编辑员工。
 * <p>
 * 编辑时 username 不可改（它是登录身份，改了等于换人），password 也不在这里改，
 * 走单独的「重置密码」接口。
 */
@Data
@Schema(description = "员工保存参数")
public class UserSaveRequest {

    @Schema(description = "登录账号，仅新增时生效", example = "zhangsan")
    @Pattern(regexp = "^[a-zA-Z0-9_]{3,20}$", message = "账号只能由字母、数字、下划线组成，长度 3-20 位")
    private String username;

    @Schema(description = "员工姓名", example = "张三")
    @NotBlank(message = "请输入员工姓名")
    @Size(max = 50, message = "姓名不能超过 50 个字符")
    private String realName;

    @Schema(description = "登录密码，仅新增时生效，至少 6 位")
    @Size(max = 64, message = "密码不能超过 64 个字符")
    private String password;

    /* ---- 隐私信息：只有管理级可看明文；人事岗提交变更单时也走这些字段 ---- */
    @Schema(description = "性别：MALE 男 / FEMALE 女 / UNKNOWN 未知，可空")
    @Pattern(regexp = "^$|^(MALE|FEMALE|UNKNOWN)$", message = "性别只能是 MALE / FEMALE / UNKNOWN")
    private String gender;

    @Schema(description = "出生日期 yyyy-MM-dd，可空，不能晚于今天")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate birthDate;

    @Schema(description = "身份证号（15 位或 18 位，18 位校验位可为 X），可空；明文入库")
    @Size(max = 32, message = "身份证号不能超过 32 个字符")
    private String idCard;

    @Schema(description = "新身份证号：人事岗看不到原号时填写此项覆盖；留空表示保持原号不变（前端回传的掩码串不会被写入）",
            hidden = true)
    @Size(max = 32, message = "身份证号不能超过 32 个字符")
    private String idCardNew;

    @Schema(description = "籍贯，可空")
    @Size(max = 100, message = "籍贯不能超过 100 个字符")
    private String nativePlace;

    @Schema(description = "户籍地址，可空")
    @Size(max = 300, message = "户籍地址不能超过 300 个字符")
    private String householdAddress;

    @Schema(description = "角色编码，**必填**：ADMIN 管理员 / GM 总经理 / FINANCE_MANAGER 财务主管 / "
            + "FINANCE_STAFF 财务专员 / SALES_MANAGER 销售主管 / SALES_STAFF 销售专员 / "
            + "LOGISTICS_MANAGER 物流主管 / LOGISTICS_STAFF 物流专员 / HR_MANAGER 人事主管 / HR_STAFF 人事专员；"
            + "可选值以 GET /api/system/dicts 为准", example = "FINANCE_STAFF",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "请选择角色")
    @Size(max = 20, message = "角色编码不能超过 20 个字符")
    private String role;

    @Schema(description = "账号状态：1 启用，0 停用")
    @NotNull(message = "请选择账号状态")
    @Min(value = 0, message = "状态值只能是 0 或 1")
    @Max(value = 1, message = "状态值只能是 0 或 1")
    private Integer status;

    @Schema(description = "员工介绍")
    @Size(max = 500, message = "员工介绍不能超过 500 个字符")
    private String intro;

    @Schema(description = "备注")
    @Size(max = 500, message = "备注不能超过 500 个字符")
    private String remark;
}
