package com.figureerp.module.customer.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

/**
 * 大客户列表查询参数。
 * <p>
 * 生日相关有两个入口：
 * <ul>
 *   <li>{@code birthMonth}：只看某个月份过生日的客户，用来提前准备礼品；</li>
 *   <li>{@code sortBy=birthdayAsc}：按「距今天最近的生日」排序，
 *       跨年也对（12 月的客户排在 1 月前面靠的就是这个口径）。</li>
 * </ul>
 */
@Data
public class KeyCustomerQuery {

    @Min(value = 1, message = "页码从 1 开始")
    private Integer page = 1;

    @Min(value = 1, message = "每页至少 1 条")
    @Max(value = 100, message = "每页最多 100 条")
    private Integer size = 10;

    /** 关键字：姓名 / 手机号 / 备注 */
    private String keyword;

    /** 状态：1 维护中 / 0 停止维护，不传为全部 */
    private Integer status;

    /** 生日月份 1-12，用于筛「本月过生日的客户」 */
    @Min(value = 1, message = "月份从 1 开始")
    @Max(value = 12, message = "月份最大 12")
    private Integer birthMonth;

    /** 排序：createDesc（默认）/ birthdayAsc（生日临近）/ nameAsc */
    private String sortBy = "createDesc";
}
