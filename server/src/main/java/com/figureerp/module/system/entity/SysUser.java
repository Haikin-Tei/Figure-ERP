package com.figureerp.module.system.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.figureerp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 系统用户（员工）。
 * <p>
 * 一个账号对应一名员工，登录用 username + password，
 * 其余字段（姓名、介绍、备注）用于展示。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_user")
public class SysUser extends BaseEntity {

    /** 登录账号 */
    private String username;

    /** 员工姓名 */
    private String realName;

    /** BCrypt 加密后的密码，任何接口都不得返回 */
    private String password;

    /** 角色（使用权限）：ADMIN 管理员 / MANAGER 主管 / STAFF 员工，见 UserRole */
    private String role;

    /** 头像地址 */
    private String avatar;

    /* ---- 隐私信息：管理员看明文，人事岗看掩码后的身份证号，其他角色不下发 ---- */
    /** 性别：MALE 男 / FEMALE 女 / UNKNOWN 未知 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String gender;

    /** 出生日期 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private java.time.LocalDate birthDate;

    /** 身份证号：数据库存明文，任何出参都必须经过 PrivacyUtil.maskIdCard 判断 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String idCard;

    /** 籍贯 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String nativePlace;

    /** 户籍地址：ALWAYS 保证清空时能写 null，不受 MyBatis-Plus 默认 NOT_NULL 策略影响 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String householdAddress;

    /** 员工介绍 */
    private String intro;

    /** 备注 */
    private String remark;

    /** 状态：1 启用，0 禁用（禁用后不能登录，但数据保留） */
    private Integer status;

    /** 最后登录时间 */
    private LocalDateTime lastLoginTime;
}
