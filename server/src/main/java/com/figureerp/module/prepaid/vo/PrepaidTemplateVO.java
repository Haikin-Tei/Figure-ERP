package com.figureerp.module.prepaid.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 储值卡模板出参。
 * <p>
 * totalAmount = payAmount + bonusAmount（到账金额，后端算好）；validityText / longTerm /
 * extendable 也是后端算好的展示辅助，前端不重复算规则；usedCount 为引用该模板的未删除售卡订单数，
 * 决定 canDelete。
 */
@Data
@Schema(description = "储值卡模板信息")
public class PrepaidTemplateVO {

    private Long id;

    @Schema(description = "模板名称")
    private String name;

    @Schema(description = "充值金额（客户实付，元）")
    private BigDecimal payAmount;

    @Schema(description = "赠送金额（元）")
    private BigDecimal bonusAmount;

    @Schema(description = "到账金额（= 充值 + 赠送，元）")
    private BigDecimal totalAmount;

    @Schema(description = "有效期（月）；null = 长期有效")
    private Integer validityMonths;

    @Schema(description = "有效期文案：如「24 个月」/「长期有效」")
    private String validityText;

    @Schema(description = "是否长期有效（无到期日）")
    private Boolean longTerm;

    @Schema(description = "一次延期可延长的月数；0 = 不支持延期")
    private Integer extendMonths;

    @Schema(description = "是否支持申请一次延期（非长期有效且 extendMonths > 0）")
    private Boolean extendable;

    @Schema(description = "状态：1 启用 / 0 停用")
    private Integer status;

    @Schema(description = "状态中文名：启用 / 停用")
    private String statusText;

    @Schema(description = "备注 / 使用说明")
    private String remark;

    @Schema(description = "创建人姓名")
    private String operator;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    @Schema(description = "已售出的未删除售卡订单数")
    private Long usedCount;

    @Schema(description = "当前用户能否编辑（主管级及以上）")
    private Boolean canEdit;

    @Schema(description = "当前用户能否启用 / 停用（主管级及以上）")
    private Boolean canToggle;

    @Schema(description = "当前用户能否删除（主管级及以上且暂无售卡记录）")
    private Boolean canDelete;
}
