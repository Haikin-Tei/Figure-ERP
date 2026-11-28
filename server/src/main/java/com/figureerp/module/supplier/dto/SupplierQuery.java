package com.figureerp.module.supplier.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

/**
 * 供应商列表查询参数。
 * <p>
 * {@code keyword} 的匹配范围会随当前用户权限变化：
 * 主管级及以上匹配名称 / 联系人 / 电话 / 店铺 / 购买地点；
 * 其他人只匹配名称 / 店铺 / 购买地点，避免「按电话片段搜得到」这种侧信道泄露。
 */
@Data
public class SupplierQuery {

    @Min(value = 1, message = "页码从 1 开始")
    private Integer page = 1;

    @Min(value = 1, message = "每页至少 1 条")
    @Max(value = 100, message = "每页最多 100 条")
    private Integer size = 10;

    /** 关键字：名称 / 联系人 / 电话 / 店铺 / 购买地点（按权限收窄） */
    private String keyword;

    /** 渠道类型：C 企业合作 / I 个人商户 / P 电商平台 / S 线下门店 */
    private String type;

    /** 电商平台：PDD / DY / TB / TM / XY / OTHER */
    private String platform;

    /** 状态：1 启用 / 0 停用 */
    private Integer status;

    /** 责任人 sys_user.id，用于筛「我负责的渠道」 */
    private Long buyerId;

    /** 排序：createDesc（默认）/ nameAsc / typeAsc */
    private String sortBy = "createDesc";
}
