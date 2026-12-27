package com.figureerp.module.order.converter;

import com.figureerp.common.util.PrivacyUtil;
import com.figureerp.module.order.constant.SalesChannel;
import com.figureerp.module.order.constant.SalesOrderStatus;
import com.figureerp.module.order.entity.SalesOrder;
import com.figureerp.module.order.entity.SalesOrderItem;
import com.figureerp.module.order.vo.SalesOrderItemVO;
import com.figureerp.module.order.vo.SalesOrderVO;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * 订单实体 → 出参。
 * <p>
 * 渠道名、状态文案、按钮开关的判定都集中在这里，
 * 列表、详情抽屉、导出用的都是同一套文案，不会出现「列表写已发货、详情写运输中」。
 */
public final class SalesOrderConverter {

    /** 摘要里最多显示几款商品名，超过的部分用「等 N 款」概括 */
    private static final int SUMMARY_NAME_LIMIT = 2;

    private SalesOrderConverter() {
    }

    /**
     * 列表出参：客户电话只给掩码，明文不下发（避免列表接口一抓一大把完整手机号）。
     */
    public static SalesOrderVO toVO(SalesOrder order) {
        return toVO(order, false);
    }

    /**
     * 实体 → 出参。
     *
     * @param exposePhone true 仅详情接口使用：返回完整客户电话；false 时 customerPhone 为 null
     */
    public static SalesOrderVO toVO(SalesOrder order, boolean exposePhone) {
        SalesOrderVO vo = new SalesOrderVO();
        vo.setId(order.getId());
        vo.setOrderNo(order.getOrderNo());
        vo.setChannel(order.getChannel());
        vo.setChannelText(SalesChannel.labelOf(order.getChannel()));
        vo.setStatus(order.getStatus());
        vo.setStatusText(SalesOrderStatus.labelOf(order.getStatus()));

        vo.setCustomerName(order.getCustomerName());
        vo.setCustomerPhone(exposePhone ? order.getCustomerPhone() : null);
        vo.setCustomerPhoneMasked(PrivacyUtil.maskPhone(order.getCustomerPhone()));
        vo.setCustomerId(order.getCustomerId());
        vo.setWarehouseId(order.getWarehouseId());
        vo.setProvince(order.getProvince());
        vo.setCity(order.getCity());
        vo.setDistrict(order.getDistrict());
        vo.setAddressDetail(order.getAddressDetail());
        vo.setReceiverAddress(order.getReceiverAddress());
        vo.setOrderTime(order.getOrderTime());

        vo.setTotalQuantity(order.getTotalQuantity());
        vo.setItemAmount(money(order.getItemAmount()));
        vo.setFreightAmount(money(order.getFreightAmount()));
        vo.setDiscountAmount(money(order.getDiscountAmount()));
        vo.setPayAmount(money(order.getPayAmount()));

        vo.setShipTime(order.getShipTime());
        vo.setFinishTime(order.getFinishTime());
        vo.setApproveUserId(order.getApproveUserId());
        vo.setApproveUserName(order.getApproveUserName());
        vo.setApproveTime(order.getApproveTime());
        vo.setApproveRemark(order.getApproveRemark());
        vo.setOperator(order.getOperator());
        vo.setRemark(order.getRemark());
        vo.setCreateTime(order.getCreateTime());
        vo.setUpdateTime(order.getUpdateTime());

        // 按钮开关与 Service 的写操作判定同源：这里亮着的按钮，接口一定放行
        String status = order.getStatus();
        vo.setCanEdit(SalesOrderStatus.isEditable(status));
        vo.setCanDelete(SalesOrderStatus.isDeletable(status));
        vo.setCanCancel(SalesOrderStatus.isCancelable(status));
        vo.setBelowRetail(false);
        // 默认不可审批：只有待审批单 + Service 判定的主管级及以上才置 true
        vo.setCanApprove(false);
        String next = SalesOrderStatus.nextOf(status);
        vo.setNextStatus(next);
        vo.setNextStatusText(next == null ? null : actionTextOf(next));
        return vo;
    }

    public static SalesOrderItemVO toItemVO(SalesOrderItem item) {
        SalesOrderItemVO vo = new SalesOrderItemVO();
        vo.setId(item.getId());
        vo.setProductId(item.getProductId());
        vo.setProductName(item.getProductName());
        vo.setProductCode(item.getProductCode());
        vo.setUnitPrice(money(item.getUnitPrice()));
        vo.setRetailPrice(item.getRetailPrice() == null ? null : money(item.getRetailPrice()));
        vo.setBelowRetail(isBelowRetail(item));
        vo.setQuantity(item.getQuantity());
        vo.setAmount(money(item.getAmount()));
        vo.setRemark(item.getRemark());
        return vo;
    }

    /**
     * 明细是否低于建议零售价。
     * <p>
     * 口径：商品有建议零售价（&gt; 0）且成交单价严格小于它才算低价；
     * 未关联商品 / 商品未设零售价（null）不参与判定，避免历史单和未建档款被误判需审批。
     */
    public static boolean isBelowRetail(SalesOrderItem item) {
        if (item == null || item.getRetailPrice() == null || item.getUnitPrice() == null) {
            return false;
        }
        return item.getRetailPrice().signum() > 0
                && item.getUnitPrice().compareTo(item.getRetailPrice()) < 0;
    }

    /**
     * 列表里的商品摘要：「初音未来 雪未来、Saber 等 3 款」。
     * <p>
     * 只取前两款的名字，避免宽度被撑爆；件数另有一列单独显示。
     */
    public static String summaryOf(List<SalesOrderItem> items) {
        if (items == null || items.isEmpty()) {
            return "—";
        }
        List<String> names = items.stream()
                .map(SalesOrderItem::getProductName)
                .filter(n -> n != null && !n.isBlank())
                .toList();
        if (names.isEmpty()) {
            return "—";
        }
        if (names.size() <= SUMMARY_NAME_LIMIT) {
            return String.join("、", names);
        }
        String head = String.join("、", names.subList(0, SUMMARY_NAME_LIMIT));
        return head + " 等 " + names.size() + " 款";
    }

    /** 目标状态对应的操作按钮文案 */
    public static String actionTextOf(String targetStatus) {
        if (SalesOrderStatus.SHIPPED.equals(targetStatus)) {
            return "发货";
        }
        if (SalesOrderStatus.FINISHED.equals(targetStatus)) {
            return "标记完成";
        }
        if (SalesOrderStatus.CANCELLED.equals(targetStatus)) {
            return "取消";
        }
        return "更新状态";
    }

    /** 金额统一两位小数；空值按 0 显示，避免前端出现「undefined 元」 */
    public static BigDecimal money(BigDecimal value) {
        if (value == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
