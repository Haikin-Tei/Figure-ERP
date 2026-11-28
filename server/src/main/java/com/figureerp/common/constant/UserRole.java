package com.figureerp.common.constant;

import lombok.Getter;

import java.util.Arrays;
import java.util.List;

/**
 * 员工角色（使用权限 + 部门归属）。
 * <p>
 * 角色决定「能操作什么」以及「能看哪些数据」。
 * <p>
 * 每个角色带两个附加信息：
 * <ul>
 *   <li>{@code group}：所属板块，前端下拉按它分组（系统 / 管理层 / 财务 / 销售 / 物流 / 人事 / 通用）；</li>
 *   <li>{@code level}：权限层级，后端所有权限判断只认这个值，不再逐个角色写 if：
 *     <ul>
 *       <li>{@link #LEVEL_ADMIN} 管理级——管理员、总经理：可维护员工账号 + 全部业务；</li>
 *       <li>{@link #LEVEL_MANAGER} 主管级——各部门主管：可维护业务数据（商品、仓库、货架、物流价格、ACG、发消息）；</li>
 *       <li>{@link #LEVEL_STAFF} 执行级——各部门专员：只读业务数据。</li>
 *     </ul>
 *   </li>
 * </ul>
 * 新增角色时只要在下面加一行并指定 group / level，字典接口和前端下拉会自动带上，
 * 不用改表（role 是 varchar），也不用改权限代码。
 * <p>
 * {@code MANAGER} / {@code STAFF} 是旧版通用角色，保留是为了兼容已经建好的账号，
 * 新录入一律从具体角色里选。
 */
@Getter
public enum UserRole {

    /** 管理员：系统维护者，全部功能，含员工账号增删改 */
    ADMIN("ADMIN", "管理员", "系统", 3),

    /** 总经理：公司管理层，权限与管理员同级，但没有「系统管理员」这个身份标签 */
    GM("GM", "总经理", "管理层", 3),

    FINANCE_MANAGER("FINANCE_MANAGER", "财务主管", "财务", 2),
    FINANCE_STAFF("FINANCE_STAFF", "财务专员", "财务", 1),

    SALES_MANAGER("SALES_MANAGER", "销售主管", "销售", 2),
    SALES_STAFF("SALES_STAFF", "销售专员", "销售", 1),

    LOGISTICS_MANAGER("LOGISTICS_MANAGER", "物流主管", "物流", 2),
    LOGISTICS_STAFF("LOGISTICS_STAFF", "物流专员", "物流", 1),

    HR_MANAGER("HR_MANAGER", "人事主管", "人事", 2),
    HR_STAFF("HR_STAFF", "人事专员", "人事", 1),

    /** 主管（通用）：旧版角色，权限等同主管级，仅用于兼容存量账号 */
    MANAGER("MANAGER", "主管（通用）", "通用", 2),

    /** 员工（通用）：旧版角色，权限等同执行级，仅用于兼容存量账号 */
    STAFF("STAFF", "员工（通用）", "通用", 1);

    /** 管理级：可维护员工账号 */
    public static final int LEVEL_ADMIN = 3;
    /** 主管级：可维护业务数据 */
    public static final int LEVEL_MANAGER = 2;
    /** 执行级：只读业务数据 */
    public static final int LEVEL_STAFF = 1;

    private final String code;
    private final String label;
    private final String group;
    private final int level;

    UserRole(String code, String label, String group, int level) {
        this.code = code;
        this.label = label;
        this.group = group;
        this.level = level;
    }

    public static String labelOf(String code) {
        UserRole role = of(code);
        return role == null ? "未知" : role.label;
    }

    /** 按编码找角色，找不到返回 null（历史脏数据或前端传错） */
    public static UserRole of(String code) {
        if (code == null) {
            return null;
        }
        for (UserRole role : values()) {
            if (role.code.equals(code)) {
                return role;
            }
        }
        return null;
    }

    public static boolean isValid(String code) {
        return of(code) != null;
    }

    /** 权限层级，未知角色按执行级处理（宁可少给权限） */
    public static int levelOf(String code) {
        UserRole role = of(code);
        return role == null ? LEVEL_STAFF : role.level;
    }

    /** 管理级：管理员、总经理 —— 可维护员工账号 */
    public static boolean isAdmin(String code) {
        return levelOf(code) >= LEVEL_ADMIN;
    }

    /** 主管级及以上 —— 可维护业务数据 */
    public static boolean canManage(String code) {
        return levelOf(code) >= LEVEL_MANAGER;
    }

    /**
     * 销售岗：销售主管 / 销售专员。
     * <p>
     * 考勤上只录上班时间，下班卡免打（外勤、跑客户，下班时间不固定）。
     */
    public static boolean isSales(String code) {
        return SALES_MANAGER.code.equals(code) || SALES_STAFF.code.equals(code);
    }

    /**
     * 人事岗：人事主管 / 人事专员。
     * <p>
     * 人事专员是执行级（level 1），但考勤、请假、加班这些单据本来就归人事管，
     * 所以「能不能看全部员工的数据」对他们单独放行 —— 只放开查看，增删改仍按各自规则的权限走。
     */
    public static boolean isHr(String code) {
        return HR_MANAGER.code.equals(code) || HR_STAFF.code.equals(code);
    }

    /** 人事主管：人事专员提交的员工档案变更由他审批，也可直接编辑员工 */
    public static boolean isHrManager(String code) {
        return HR_MANAGER.code.equals(code);
    }

    /** 人事专员：员工档案变更的发起人，本人不能直接改员工档案 */
    public static boolean isHrStaff(String code) {
        return HR_STAFF.code.equals(code);
    }

    /**
     * 物流岗：物流主管 / 物流专员。
     * <p>
     * 物流价格维护是「发起变更」而不是直接改价，执行级的物流专员也要能提交，
     * 所以不能用 {@link #canManage} 挡人 —— 那个会把他挡在门外。
     */
    public static boolean isLogistics(String code) {
        return LOGISTICS_MANAGER.code.equals(code) || LOGISTICS_STAFF.code.equals(code);
    }

    /** 物流主管：物流专员提交的变更由他审批 */
    public static boolean isLogisticsManager(String code) {
        return LOGISTICS_MANAGER.code.equals(code);
    }

    /** 所有管理级角色编码，用于「至少保留一个管理级账号」这类查询 */
    public static List<String> adminCodes() {
        return Arrays.stream(values())
                .filter(role -> role.level >= LEVEL_ADMIN)
                .map(UserRole::getCode)
                .toList();
    }

    /* ================= 请假 / 加班审批链 ================= */

    /**
     * 申请人角色 → 应该由哪一级角色审批。
     * <p>
     * 专员找本部门主管，各部门主管找总经理，总经理找管理员。
     * 通用角色 {@code STAFF} 归通用主管 {@code MANAGER} 管，保证存量账号也能走通。
     * <p>
     * 这是用角色编码推导的「部门」关系，不是真正的组织架构；等 sys_user 有了部门 /
     * 汇报关系字段，应改成按实际主管查询。
     */
    public static String approverRoleOf(String applicantRole) {
        return switch (applicantRole == null ? "" : applicantRole) {
            case "SALES_STAFF" -> SALES_MANAGER.code;
            case "FINANCE_STAFF" -> FINANCE_MANAGER.code;
            case "LOGISTICS_STAFF" -> LOGISTICS_MANAGER.code;
            case "HR_STAFF" -> HR_MANAGER.code;
            case "STAFF" -> MANAGER.code;
            case "SALES_MANAGER", "FINANCE_MANAGER", "LOGISTICS_MANAGER", "HR_MANAGER", "MANAGER" -> GM.code;
            default -> ADMIN.code;
        };
    }

    /** 应审批角色的中文名，用于提示「这张单应由销售主管审批」 */
    public static String approverLabelOf(String applicantRole) {
        return labelOf(approverRoleOf(applicantRole));
    }

    /**
     * 某主管能管到的下属角色，用于列表 / 统计的数据范围。
     * <p>
     * 与 {@link #approverRoleOf} 互为反向映射。返回空列表表示「不按下属圈定」：
     * 管理级看全部、执行级只看自己，由调用方分别处理。
     */
    public static List<String> subordinateRolesOf(String managerRole) {
        return switch (managerRole == null ? "" : managerRole) {
            case "SALES_MANAGER" -> List.of(SALES_STAFF.code);
            case "FINANCE_MANAGER" -> List.of(FINANCE_STAFF.code);
            case "LOGISTICS_MANAGER" -> List.of(LOGISTICS_STAFF.code);
            case "HR_MANAGER" -> List.of(HR_STAFF.code);
            case "MANAGER" -> List.of(STAFF.code);
            default -> List.of();
        };
    }

    /**
     * 当前角色能不能审批这张单。
     * <ul>
     *   <li>任何角色都不能审批自己提交的单，避免自批自过；</li>
     *   <li>管理员是超级审批人，可以审批所有单；</li>
     *   <li>管理级之间可以互审：总经理的单由管理员审，管理员的单由总经理审；</li>
     *   <li>其余情况必须正好命中 {@link #approverRoleOf} 算出的那一级。</li>
     * </ul>
     */
    public static boolean canApproveApply(String approverRole, String applicantRole, boolean isSelf) {
        if (isSelf) {
            return false;
        }
        if (ADMIN.code.equals(approverRole)) {
            return true;
        }
        if (isAdmin(approverRole) && isAdmin(applicantRole)) {
            return true;
        }
        return approverRoleOf(applicantRole).equals(approverRole);
    }
}
