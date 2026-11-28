package com.figureerp.module.supplier.vo;

/**
 * 下拉选项：入库单等业务表单选供应商时用的精简结构。
 * <p>
 * 同样经过脱敏：执行级员工只看得到自己负责的渠道是明文，别人的名称会打码，
 * 因此不会出现「下拉里全是完整供应商名」这种绕过列表脱敏的漏洞。
 */
public record SupplierOptionVO(
        Long id,
        String name,
        String type,
        String typeText,
        Boolean masked
) {
}
