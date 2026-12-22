package com.figureerp.module.prepaid.converter;

import com.figureerp.module.prepaid.constant.PrepaidTemplateStatus;
import com.figureerp.module.prepaid.entity.PrepaidCardTemplate;
import com.figureerp.module.prepaid.vo.PrepaidTemplateOptionVO;
import com.figureerp.module.prepaid.vo.PrepaidTemplateVO;

import java.math.BigDecimal;

/**
 * 储值卡模板实体 → 出参。
 * <p>
 * 到账金额、有效期文案、是否长期有效 / 可延期、操作标识全部在这里算好，
 * 前端只显示不重复推导，避免两边口径漂移。
 */
public final class PrepaidTemplateConverter {

    private PrepaidTemplateConverter() {
    }

    /**
     * @param t         模板实体
     * @param canManage 当前用户能否维护模板（主管级及以上）
     * @param usedCount 引用该模板的未删除售卡订单数
     */
    public static PrepaidTemplateVO toVO(PrepaidCardTemplate t, boolean canManage, long usedCount) {
        PrepaidTemplateVO vo = new PrepaidTemplateVO();
        vo.setId(t.getId());
        vo.setName(t.getName());
        BigDecimal pay = nvl(t.getPayAmount());
        BigDecimal bonus = nvl(t.getBonusAmount());
        vo.setPayAmount(pay);
        vo.setBonusAmount(bonus);
        vo.setTotalAmount(pay.add(bonus));
        vo.setValidityMonths(t.getValidityMonths());
        boolean longTerm = t.getValidityMonths() == null;
        vo.setLongTerm(longTerm);
        vo.setValidityText(validityText(t.getValidityMonths()));
        int extend = t.getExtendMonths() == null ? 0 : t.getExtendMonths();
        vo.setExtendMonths(extend);
        vo.setExtendable(!longTerm && extend > 0);
        vo.setStatus(t.getStatus());
        vo.setStatusText(PrepaidTemplateStatus.labelOf(t.getStatus()));
        vo.setRemark(t.getRemark());
        vo.setOperator(t.getOperator());
        vo.setCreateTime(t.getCreateTime());
        vo.setUpdateTime(t.getUpdateTime());
        vo.setUsedCount(usedCount);
        vo.setCanEdit(canManage);
        vo.setCanToggle(canManage);
        // 已有售卡记录的模板不能删（历史订单还指着它），只能停用
        vo.setCanDelete(canManage && usedCount == 0);
        return vo;
    }

    /** 模板下拉选项（售卡表单 / 筛选下拉） */
    public static PrepaidTemplateOptionVO toOption(PrepaidCardTemplate t) {
        PrepaidTemplateOptionVO vo = new PrepaidTemplateOptionVO();
        vo.setId(t.getId());
        vo.setName(t.getName());
        BigDecimal pay = nvl(t.getPayAmount());
        BigDecimal bonus = nvl(t.getBonusAmount());
        vo.setPayAmount(pay);
        vo.setBonusAmount(bonus);
        vo.setTotalAmount(pay.add(bonus));
        vo.setValidityMonths(t.getValidityMonths());
        boolean longTerm = t.getValidityMonths() == null;
        vo.setLongTerm(longTerm);
        vo.setValidityText(validityText(t.getValidityMonths()));
        int extend = t.getExtendMonths() == null ? 0 : t.getExtendMonths();
        vo.setExtendMonths(extend);
        vo.setExtendable(!longTerm && extend > 0);
        return vo;
    }

    /** 有效期文案：月数 / 长期有效（两个 VO 与订单快照共用） */
    public static String validityText(Integer validityMonths) {
        return validityMonths == null ? "长期有效" : validityMonths + " 个月";
    }

    private static BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
