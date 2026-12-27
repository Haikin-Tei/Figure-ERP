package com.figureerp.module.logistics.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 退货单 / 回收单确认接收参数（物流单列表 → 待接收行 → 「确认接收」）。
 * <p>
 * 两个字段都可空：回收单上原本可能已填好快递公司 / 单号，这里只是给收货时补录的机会；
 * 传了空字符串表示清掉原值。
 */
@Data
@Schema(description = "回收单确认接收参数")
public class LogisticsReceiveRequest {

    @Schema(description = "客户寄回快递公司，可空")
    @Size(max = 50, message = "快递公司不能超过 50 个字符")
    private String expressCompany;

    @Schema(description = "客户寄回快递单号，可空")
    @Size(max = 60, message = "快递单号不能超过 60 个字符")
    private String trackingNo;
}
