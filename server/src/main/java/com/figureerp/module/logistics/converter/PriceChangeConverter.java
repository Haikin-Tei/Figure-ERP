package com.figureerp.module.logistics.converter;

import com.figureerp.common.constant.ApplyStatus;
import com.figureerp.common.constant.ChinaRegions;
import com.figureerp.common.constant.LogisticsSupplier;
import com.figureerp.common.constant.UserRole;
import com.figureerp.module.logistics.constant.PriceChangeAction;
import com.figureerp.module.logistics.constant.PriceChangeType;
import com.figureerp.module.logistics.entity.LogisticsPriceChange;
import com.figureerp.module.logistics.entity.LogisticsPriceChangeItem;
import com.figureerp.module.logistics.vo.PriceChangeItemVO;
import com.figureerp.module.logistics.vo.PriceChangeVO;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 物流价格变更单 → 出参。
 * <p>
 * 差异行（{@code changes}）在这里统一拼：五种动作该显示哪几行、用「→」怎么表达前后，
 * 如果散到前端各处，「页面显示改了什么」和「审批通过实际落库什么」很容易对不上。
 */
public final class PriceChangeConverter {

    private PriceChangeConverter() {
    }

    /**
     * 单头（不含明细）。
     *
     * @param canApprove 当前用户能否审批，由 Service 判定
     * @param canCancel  当前用户能否撤销，由 Service 判定
     */
    public static PriceChangeVO toVO(LogisticsPriceChange c, boolean canApprove, boolean canCancel) {
        PriceChangeVO vo = new PriceChangeVO();
        vo.setId(c.getId());
        vo.setChangeNo(c.getChangeNo());
        vo.setChangeType(c.getChangeType());
        vo.setChangeTypeText(PriceChangeType.labelOf(c.getChangeType()));
        vo.setTitle(c.getTitle());
        vo.setSupplierCode(c.getSupplierCode());
        vo.setSupplierName(StringUtils.hasText(c.getSupplierCode())
                ? LogisticsSupplier.labelOf(c.getSupplierCode()) : null);
        vo.setOriginLabel(buildOriginLabel(c.getOriginProvince(), c.getOriginCity(), c.getOriginDistrict()));
        vo.setItemCount(c.getItemCount());
        vo.setReason(c.getReason());
        vo.setStatus(c.getStatus());
        vo.setStatusText(ApplyStatus.labelOf(c.getStatus()));
        vo.setRequiredLevel(c.getRequiredLevel());
        vo.setRequiredLevelText(requiredLevelText(c.getRequiredLevel()));
        vo.setApplyUserId(c.getApplyUserId());
        vo.setApplyUserName(c.getApplyUserName());
        vo.setApplyRole(c.getApplyRole());
        vo.setApplyRoleLabel(StringUtils.hasText(c.getApplyRole())
                ? UserRole.labelOf(c.getApplyRole()) : null);
        vo.setApplyTime(c.getApplyTime());
        vo.setApproveUserId(c.getApproveUserId());
        vo.setApproveUserName(c.getApproveUserName());
        vo.setApproveTime(c.getApproveTime());
        vo.setApproveRemark(c.getApproveRemark());
        vo.setCanApprove(canApprove);
        vo.setCanCancel(canCancel);
        vo.setCreateTime(c.getCreateTime());
        vo.setUpdateTime(c.getUpdateTime());
        return vo;
    }

    /** 明细：改前 / 改后 + 差异行 */
    public static PriceChangeItemVO toItemVO(LogisticsPriceChangeItem i) {
        PriceChangeItemVO vo = new PriceChangeItemVO();
        vo.setId(i.getId());
        vo.setPriceId(i.getPriceId());
        vo.setAction(i.getAction());
        vo.setActionText(PriceChangeAction.labelOf(i.getAction()));
        vo.setSceneText(sceneText(i));
        vo.setSupplierCode(i.getSupplierCode());
        vo.setSupplierName(StringUtils.hasText(i.getSupplierCode())
                ? LogisticsSupplier.labelOf(i.getSupplierCode()) : null);
        vo.setOriginLabel(buildOriginLabel(i.getOriginProvince(), i.getOriginCity(), i.getOriginDistrict()));
        vo.setDestProvince(i.getDestProvince());
        vo.setDestCity(i.getDestCity());
        vo.setDestLabel(LogisticsPriceConverter.destLabel(i.getDestProvince(), i.getDestCity()));
        vo.setZoneLabel(StringUtils.hasText(i.getDestProvince())
                ? ChinaRegions.zoneLabelOf(i.getDestProvince()) : null);

        vo.setFirstWeight(i.getFirstWeight());
        vo.setFirstPrice(i.getFirstPrice());
        vo.setAdditionalWeight(i.getAdditionalWeight());
        vo.setAdditionalPrice(i.getAdditionalPrice());
        vo.setEstimatedDays(i.getEstimatedDays());
        vo.setStatus(i.getStatus());
        vo.setStatusText(statusText(i.getStatus()));
        vo.setPriceLabel(PriceChangeAction.DELETE.equals(i.getAction()) ? null
                : LogisticsPriceConverter.priceLabel(i.getFirstWeight(), i.getFirstPrice(),
                i.getAdditionalWeight(), i.getAdditionalPrice()));
        vo.setRemark(i.getRemark());

        vo.setBeforeFirstWeight(i.getBeforeFirstWeight());
        vo.setBeforeFirstPrice(i.getBeforeFirstPrice());
        vo.setBeforeAdditionalWeight(i.getBeforeAdditionalWeight());
        vo.setBeforeAdditionalPrice(i.getBeforeAdditionalPrice());
        vo.setBeforeEstimatedDays(i.getBeforeEstimatedDays());
        vo.setBeforeStatus(i.getBeforeStatus());
        vo.setBeforeStatusText(statusText(i.getBeforeStatus()));
        vo.setBeforePriceLabel(i.getBeforeFirstPrice() == null ? null
                : LogisticsPriceConverter.priceLabel(i.getBeforeFirstWeight(), i.getBeforeFirstPrice(),
                i.getBeforeAdditionalWeight(), i.getBeforeAdditionalPrice()));
        vo.setBeforeRemark(i.getBeforeRemark());

        vo.setChanges(buildChanges(i));
        return vo;
    }

    /** 审批层级文案：2 → 物流主管审批；3 → 总经理审批 */
    public static String requiredLevelText(Integer level) {
        if (level == null) {
            return "—";
        }
        return level >= UserRole.LEVEL_ADMIN ? "总经理审批" : "物流主管审批";
    }

    private static String statusText(Integer status) {
        if (status == null) {
            return null;
        }
        return status == 1 ? "启用" : "停用";
    }

    /** 明细在界面上的场景文案：删价 / 启用 / 停用比「删除」「启停」更直白 */
    private static String sceneText(LogisticsPriceChangeItem i) {
        String action = i.getAction();
        if (PriceChangeAction.DELETE.equals(action)) {
            return "删价";
        }
        if (PriceChangeAction.STATUS.equals(action)) {
            return Integer.valueOf(1).equals(i.getStatus()) ? "启用" : "停用";
        }
        return PriceChangeAction.labelOf(action);
    }

    /** 出发地文案：直辖市省市同名只显示一次，与价格列表口径一致 */
    private static String buildOriginLabel(String province, String city, String district) {
        if (!StringUtils.hasText(province) && !StringUtils.hasText(city)) {
            return null;
        }
        return LogisticsPriceConverter.originLabel(province, city, district);
    }

    /**
     * 差异行。
     * <p>
     * 新增只描述结果（没有旧值可比）；删除只描述被删掉的旧值；
     * 修改逐字段比对，只列真正变了的字段，避免「保存了一次什么都没改」也刷一屏。
     */
    private static List<String> buildChanges(LogisticsPriceChangeItem i) {
        List<String> changes = new ArrayList<>();
        String action = i.getAction();

        if (PriceChangeAction.CREATE.equals(action)) {
            changes.add("新增价格：" + LogisticsPriceConverter.priceLabel(
                    i.getFirstWeight(), i.getFirstPrice(), i.getAdditionalWeight(), i.getAdditionalPrice()));
            if (i.getEstimatedDays() != null) {
                changes.add("预计时效 " + i.getEstimatedDays() + " 天");
            }
            if (Integer.valueOf(0).equals(i.getStatus())) {
                changes.add("初始状态：停用（不会立即参与报价）");
            }
            return changes;
        }

        if (PriceChangeAction.DELETE.equals(action)) {
            changes.add("删除原价格：" + LogisticsPriceConverter.priceLabel(
                    i.getBeforeFirstWeight(), i.getBeforeFirstPrice(),
                    i.getBeforeAdditionalWeight(), i.getBeforeAdditionalPrice()));
            return changes;
        }

        if (PriceChangeAction.STATUS.equals(action)) {
            changes.add("状态 " + statusText(i.getBeforeStatus()) + " → " + statusText(i.getStatus()));
            return changes;
        }

        // UPDATE：逐字段比对
        if (!Objects.equals(trim(i.getBeforeDestProvince()), trim(i.getDestProvince()))
                || !Objects.equals(trim(i.getBeforeDestCity()), trim(i.getDestCity()))) {
            changes.add("目的地 " + LogisticsPriceConverter.destLabel(i.getBeforeDestProvince(), i.getBeforeDestCity())
                    + " → " + LogisticsPriceConverter.destLabel(i.getDestProvince(), i.getDestCity()));
        }
        if (changed(i.getBeforeFirstPrice(), i.getFirstPrice())) {
            changes.add("首重价 " + LogisticsPriceConverter.money(i.getBeforeFirstPrice())
                    + " 元 → " + LogisticsPriceConverter.money(i.getFirstPrice()) + " 元");
        }
        if (changed(i.getBeforeAdditionalPrice(), i.getAdditionalPrice())) {
            changes.add("续重价 " + LogisticsPriceConverter.money(i.getBeforeAdditionalPrice())
                    + " 元 → " + LogisticsPriceConverter.money(i.getAdditionalPrice()) + " 元");
        }
        if (changed(i.getBeforeFirstWeight(), i.getFirstWeight())) {
            changes.add("首重 " + LogisticsPriceConverter.weight(i.getBeforeFirstWeight())
                    + "kg → " + LogisticsPriceConverter.weight(i.getFirstWeight()) + "kg");
        }
        if (changed(i.getBeforeAdditionalWeight(), i.getAdditionalWeight())) {
            changes.add("续重单位 " + LogisticsPriceConverter.weight(i.getBeforeAdditionalWeight())
                    + "kg → " + LogisticsPriceConverter.weight(i.getAdditionalWeight()) + "kg");
        }
        if (!Objects.equals(i.getBeforeEstimatedDays(), i.getEstimatedDays())) {
            changes.add("时效 " + days(i.getBeforeEstimatedDays()) + " → " + days(i.getEstimatedDays()));
        }
        if (!Objects.equals(i.getBeforeStatus(), i.getStatus())) {
            changes.add("状态 " + statusText(i.getBeforeStatus()) + " → " + statusText(i.getStatus()));
        }
        if (!Objects.equals(trim(i.getBeforeRemark()), trim(i.getRemark()))) {
            changes.add("备注「" + nullToDash(i.getBeforeRemark()) + "」→「" + nullToDash(i.getRemark()) + "」");
        }
        if (changes.isEmpty()) {
            changes.add("未修改任何字段");
        }
        return changes;
    }

    private static boolean changed(BigDecimal before, BigDecimal after) {
        if (before == null && after == null) {
            return false;
        }
        if (before == null || after == null) {
            return true;
        }
        return before.compareTo(after) != 0;
    }

    private static String days(Integer value) {
        return value == null ? "未知" : value + " 天";
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    private static String nullToDash(String value) {
        return StringUtils.hasText(value) ? value.trim() : "空";
    }
}
