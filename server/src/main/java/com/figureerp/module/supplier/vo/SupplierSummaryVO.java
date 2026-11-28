package com.figureerp.module.supplier.vo;

/**
 * 供应商统计卡（列表页顶部）。
 * <p>
 * 按渠道结构分组而不是「启用 / 停用」：用户更关心「我的货是从哪几类渠道来的」，
 * 企业合作代表稳定供货，个人商户、平台和门店代表零散补货。
 * 统计口径是<b>全量</b>（含停用），停用与否在列表里用标签区分。
 */
public record SupplierSummaryVO(
        long total,
        long enabled,
        long companyCount,
        long individualCount,
        long platformCount,
        long storeCount
) {
}
