package com.figureerp.module.system.util;

import com.figureerp.common.constant.UserRole;
import com.figureerp.common.exception.BusinessException;
import com.figureerp.common.result.ResultCode;
import com.figureerp.common.util.PrivacyUtil;
import com.figureerp.module.system.dto.UserSaveRequest;
import com.figureerp.module.system.entity.SysUser;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 员工可编辑字段的 JSON 快照。
 * <p>
 * 变更单用「整份快照对比」而不是逐字段 diff：一张单只改某几个字段，
 * 审批时把整份 after 写回去即可；同时 before 快照用于检测
 * 「提交后员工档案又被别人改过」，避免审批时覆盖新数据。
 */
public final class UserChangeSnapshot {

    /** 顺序固定，前端按这个顺序展示「修改前 → 修改后」 */
    public static final List<String> FIELDS = List.of(
            "realName", "role", "status", "gender", "birthDate",
            "idCard", "nativePlace", "householdAddress", "intro", "remark"
    );

    private UserChangeSnapshot() {
    }

    public static Map<String, String> from(SysUser user) {
        Map<String, String> data = new LinkedHashMap<>();
        data.put("realName", text(user.getRealName()));
        data.put("role", text(user.getRole()));
        data.put("status", user.getStatus() == null ? "" : String.valueOf(user.getStatus()));
        data.put("gender", text(user.getGender()));
        data.put("birthDate", user.getBirthDate() == null ? "" : user.getBirthDate().toString());
        data.put("idCard", text(user.getIdCard()));
        data.put("nativePlace", text(user.getNativePlace()));
        data.put("householdAddress", text(user.getHouseholdAddress()));
        data.put("intro", text(user.getIntro()));
        data.put("remark", text(user.getRemark()));
        return data;
    }

    public static Map<String, String> from(UserSaveRequest request) {
        Map<String, String> data = new LinkedHashMap<>();
        data.put("realName", text(request.getRealName()));
        data.put("role", text(request.getRole()));
        data.put("status", request.getStatus() == null ? "" : String.valueOf(request.getStatus()));
        data.put("gender", text(request.getGender()));
        data.put("birthDate", request.getBirthDate() == null ? "" : request.getBirthDate().toString());
        data.put("idCard", text(request.getIdCard()));
        data.put("nativePlace", text(request.getNativePlace()));
        data.put("householdAddress", text(request.getHouseholdAddress()));
        data.put("intro", text(request.getIntro()));
        data.put("remark", text(request.getRemark()));
        return data;
    }

    /** 把快照写回实体；空字符串表示清空（对应实体字段的 FieldStrategy.ALWAYS） */
    public static void apply(SysUser user, Map<String, String> data) {
        user.setRealName(data.get("realName"));
        user.setRole(data.get("role"));
        user.setStatus(StringUtils.hasText(data.get("status")) ? Integer.valueOf(data.get("status")) : null);
        user.setGender(blankToNull(data.get("gender")));
        user.setBirthDate(StringUtils.hasText(data.get("birthDate")) ? LocalDate.parse(data.get("birthDate")) : null);
        user.setIdCard(blankToNull(data.get("idCard")));
        user.setNativePlace(blankToNull(data.get("nativePlace")));
        user.setHouseholdAddress(blankToNull(data.get("householdAddress")));
        user.setIntro(data.get("intro") == null ? "" : data.get("intro"));
        user.setRemark(data.get("remark") == null ? "" : data.get("remark"));
    }

    /** 内容是否一致（用于审批时校验档案未被并发修改） */
    public static boolean same(Map<String, String> a, Map<String, String> b) {
        return FIELDS.stream().allMatch(k -> Objects.equals(a.get(k), b.get(k)));
    }

    /** 快照层面的业务校验：注解校验覆盖不到的校验位 / 未来日期在这里补 */
    public static void validate(Map<String, String> data) {
        String role = data.get("role");
        if (!UserRole.isValid(role)) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "角色不合法：" + role);
        }
        String status = data.get("status");
        if (!"0".equals(status) && !"1".equals(status)) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "状态值只能是 0 或 1");
        }
        if (!PrivacyUtil.isValidIdCard(data.get("idCard"))) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "身份证号校验位不正确");
        }
        if (StringUtils.hasText(data.get("birthDate"))
                && LocalDate.parse(data.get("birthDate")).isAfter(LocalDate.now())) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "出生日期不能晚于今天");
        }
        String gender = data.get("gender");
        if (StringUtils.hasText(gender) && !List.of("MALE", "FEMALE", "UNKNOWN").contains(gender)) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "性别只能是 MALE / FEMALE / UNKNOWN");
        }
    }

    /** 出参时把身份证号掩码，避免变更单详情把明文回给人事岗 */
    public static Map<String, String> masked(Map<String, String> data, boolean fullIdCard) {
        Map<String, String> copy = new LinkedHashMap<>(data);
        copy.put("idCard", PrivacyUtil.maskIdCard(data.get("idCard"), fullIdCard));
        return copy;
    }

    private static String text(String value) {
        return value == null ? "" : value.trim();
    }

    private static String blankToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
