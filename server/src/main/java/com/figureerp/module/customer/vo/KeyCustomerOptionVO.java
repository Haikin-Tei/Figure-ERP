package com.figureerp.module.customer.vo;

/**
 * 大客户下拉选项：录销售订单时选客户用。
 * <p>
 * 只给 id / 姓名 / 手机号三项 —— 录入时要的是「确认是哪个人」，
 * 地址、生日这些对录单没用，多给反而让下拉变慢。
 */
public record KeyCustomerOptionVO(
        Long id,
        String name,
        String phone
) {
}
