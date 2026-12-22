package com.figureerp.module.customer.vo;

/**
 * 大客户统计卡（列表页顶部）。
 * <p>
 * 四个数各自回答一个动作：
 * <ul>
 *   <li>{@code total} / {@code maintaining}：这个盘子有多大、多少还在维护；</li>
 *   <li>{@code birthdayThisMonth}：本月要发祝福 / 备礼的对象有多少，直接对应「生日」这一列；</li>
 *   <li>{@code withOrders}：有真实成交的客户数 —— 和 {@code total} 的差值就是「只加了档案没下过单」的人。</li>
 * </ul>
 * 统计口径是<b>全量</b>（含停止维护），停没停维护在列表里用标签区分。
 */
public record KeyCustomerSummaryVO(
        long total,
        long maintaining,
        long stopped,
        long birthdayThisMonth,
        long withOrders
) {
}
