package com.figureerp.module.prepaid.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.figureerp.common.constant.UserRole;
import com.figureerp.common.exception.BusinessException;
import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.ResultCode;
import com.figureerp.module.customer.entity.KeyCustomer;
import com.figureerp.module.customer.mapper.KeyCustomerMapper;
import com.figureerp.module.prepaid.constant.PrepaidCardStatus;
import com.figureerp.module.prepaid.constant.PrepaidTemplateStatus;
import com.figureerp.module.prepaid.converter.PrepaidOrderConverter;
import com.figureerp.module.prepaid.dto.PrepaidOrderCancelRequest;
import com.figureerp.module.prepaid.dto.PrepaidOrderCreateRequest;
import com.figureerp.module.prepaid.dto.PrepaidOrderQuery;
import com.figureerp.module.prepaid.entity.PrepaidCardOrder;
import com.figureerp.module.prepaid.entity.PrepaidCardTemplate;
import com.figureerp.module.prepaid.mapper.PrepaidCardOrderMapper;
import com.figureerp.module.prepaid.mapper.PrepaidCardTemplateMapper;
import com.figureerp.module.prepaid.vo.PrepaidOrderSummaryVO;
import com.figureerp.module.prepaid.vo.PrepaidOrderVO;
import com.figureerp.module.system.entity.SysUser;
import com.figureerp.module.system.service.CurrentUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 储值卡充值购买记录 / 客户购买储值卡（售卡下单）。
 * <p>
 * 客户买一张卡 = 一条记录（订单与卡 1:1）：
 * <ul>
 *   <li><b>快照</b>：模板名称、实付 / 赠送金额、有效期、可延期月数都在售卡时拍快照，
 *       模板后来改档位、改有效期不影响已售出的卡；</li>
 *   <li><b>到期时间</b>：{@code expire_time = buy_time + validity_months 个月}，长期有效为 null；
 *       展示状态（生效中 / 已过期 / 长期有效 / 已作废）由到期时间与当前时间推导；</li>
 *   <li><b>一次延期</b>：每张可延期的卡只能办一次，按快照的 {@code extendMonths} 顺延到期时间 ——
 *       未到期的从原到期日顺延，已过期的从当前时间顺延（相当于重新激活到期日）；</li>
 *   <li><b>作废 / 删除</b>：作废后不可恢复（记录作废时间与原因），仅已作废的订单可逻辑删除；</li>
 *   <li><b>权限</b>：查询对所有登录用户开放；售卡 / 延期 / 作废 / 删除限销售岗
 *       （{@code SALES_STAFF}/{@code SALES_MANAGER}）或主管级及以上，与销售订单、回收单同口径。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PrepaidCardOrderService {

    /** 售卡订单号前缀：Prepaid Card Order */
    private static final String ORDER_NO_PREFIX = "PC";
    /** 卡号前缀：Card */
    private static final String CARD_NO_PREFIX = "CD";
    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final PrepaidCardOrderMapper orderMapper;
    private final PrepaidCardTemplateMapper templateMapper;
    private final CurrentUserService currentUserService;
    /** 只用来校验 customer_id 是否存在 / 补齐电话；单向依赖「储值卡 → 大客户」，无循环 */
    private final KeyCustomerMapper keyCustomerMapper;

    /* ================= 查询 ================= */

    /**
     * 分页查询购买记录。
     * <p>
     * keyword 同时匹配订单号、卡号、客户姓名、客户电话、模板名称；
     * status 为显示状态（A 生效中 / E 已过期 / L 长期有效 / C 已作废 / R 已退卡），
     * 筛选条件与列表展示口径一致（用同一个当前时间点推导）。
     */
    public PageResult<PrepaidOrderVO> page(PrepaidOrderQuery q) {
        SysUser me = currentUserService.require();
        boolean canWrite = canWrite(me);
        LocalDateTime now = LocalDateTime.now();

        LambdaQueryWrapper<PrepaidCardOrder> w = Wrappers.lambdaQuery();
        if (StringUtils.hasText(q.getStatus())) {
            switch (q.getStatus().trim()) {
                case PrepaidCardStatus.DISPLAY_ACTIVE -> w.eq(PrepaidCardOrder::getStatus, PrepaidCardStatus.ACTIVE)
                        .isNotNull(PrepaidCardOrder::getExpireTime)
                        .gt(PrepaidCardOrder::getExpireTime, now);
                case PrepaidCardStatus.DISPLAY_EXPIRED -> w.eq(PrepaidCardOrder::getStatus, PrepaidCardStatus.ACTIVE)
                        .isNotNull(PrepaidCardOrder::getExpireTime)
                        .le(PrepaidCardOrder::getExpireTime, now);
                case PrepaidCardStatus.DISPLAY_LONG_TERM -> w.eq(PrepaidCardOrder::getStatus, PrepaidCardStatus.ACTIVE)
                        .isNull(PrepaidCardOrder::getExpireTime);
                case PrepaidCardStatus.DISPLAY_CANCELLED -> w.eq(PrepaidCardOrder::getStatus, PrepaidCardStatus.CANCELLED);
                case PrepaidCardStatus.DISPLAY_REFUNDED -> w.eq(PrepaidCardOrder::getStatus, PrepaidCardStatus.REFUNDED);
                default -> {
                    // 理论上不会到这里（@Pattern 已限制 A/E/L/C/R），保持无过滤
                }
            }
        }
        if (q.getTemplateId() != null) {
            w.eq(PrepaidCardOrder::getTemplateId, q.getTemplateId());
        }
        if (q.getStartDate() != null) {
            w.ge(PrepaidCardOrder::getBuyTime, q.getStartDate().atStartOfDay());
        }
        if (q.getEndDate() != null) {
            // 用「次日零点前」而不是 <= 当天零点，否则最后一天的购买记录会被漏掉
            w.lt(PrepaidCardOrder::getBuyTime, q.getEndDate().plusDays(1).atStartOfDay());
        }
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(PrepaidCardOrder::getOrderNo, kw)
                    .or().like(PrepaidCardOrder::getCardNo, kw)
                    .or().like(PrepaidCardOrder::getCustomerName, kw)
                    .or().like(PrepaidCardOrder::getCustomerPhone, kw)
                    .or().like(PrepaidCardOrder::getTemplateName, kw));
        }

        switch (q.getSortBy() == null ? "buyTimeDesc" : q.getSortBy()) {
            case "buyTimeAsc" -> w.orderByAsc(PrepaidCardOrder::getBuyTime).orderByAsc(PrepaidCardOrder::getId);
            case "payAmountDesc" -> w.orderByDesc(PrepaidCardOrder::getPayAmount).orderByDesc(PrepaidCardOrder::getId);
            default -> w.orderByDesc(PrepaidCardOrder::getBuyTime).orderByDesc(PrepaidCardOrder::getId);
        }

        Page<PrepaidCardOrder> page = orderMapper.selectPage(new Page<>(q.getPage(), q.getSize()), w);
        return PageResult.of(page, o -> PrepaidOrderConverter.toVO(o, canWrite, now));
    }

    /** 顶部统计卡：总数 / 生效中 / 已过期 / 长期有效 / 已作废 / 累计实收 / 累计赠送 / 已退卡 / 累计退卡金额 */
    public PrepaidOrderSummaryVO summary() {
        currentUserService.require();
        PrepaidOrderSummaryVO vo = orderMapper.summary();
        if (vo == null) {
            vo = new PrepaidOrderSummaryVO();
        }
        if (vo.getTotal() == null) {
            vo.setTotal(0L);
        }
        if (vo.getActiveCount() == null) {
            vo.setActiveCount(0L);
        }
        if (vo.getExpiredCount() == null) {
            vo.setExpiredCount(0L);
        }
        if (vo.getLongTermCount() == null) {
            vo.setLongTermCount(0L);
        }
        if (vo.getCancelledCount() == null) {
            vo.setCancelledCount(0L);
        }
        if (vo.getTotalPayAmount() == null) {
            vo.setTotalPayAmount(BigDecimal.ZERO);
        }
        if (vo.getTotalBonusAmount() == null) {
            vo.setTotalBonusAmount(BigDecimal.ZERO);
        }
        if (vo.getRefundedCount() == null) {
            vo.setRefundedCount(0L);
        }
        if (vo.getRefundedAmount() == null) {
            vo.setRefundedAmount(BigDecimal.ZERO);
        }
        return vo;
    }

    /** 显示状态字典（A 生效中 / E 已过期 / L 长期有效 / C 已作废 / R 已退卡），供筛选下拉使用 */
    public Map<String, Object> dicts() {
        currentUserService.require();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("statuses", PrepaidCardStatus.dict());
        return data;
    }

    /** 购买记录详情 */
    public PrepaidOrderVO detail(Long id) {
        SysUser me = currentUserService.require();
        return PrepaidOrderConverter.toVO(getExisting(id), canWrite(me), LocalDateTime.now());
    }

    /* ================= 维护 ================= */

    /**
     * 客户购买储值卡（售卡下单）。
     * <p>
     * 只能选启用中的模板；金额 / 有效期 / 可延期月数按模板当前规则拍快照；
     * 到期时间由购买时间加有效期月数算出（长期有效为 null）；
     * 订单号 PC + yyyyMMdd + 4 位、卡号 CD + yyyyMMdd + 4 位均由后端生成（含已删除记录取号防重）。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long create(PrepaidOrderCreateRequest req) {
        SysUser me = currentUserService.require();
        requireWriter(me);

        PrepaidCardTemplate template = templateMapper.selectById(req.getTemplateId());
        if (template == null || !Integer.valueOf(PrepaidTemplateStatus.ENABLED).equals(template.getStatus())) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "所选储值卡模板不存在或已停用");
        }
        KeyCustomer customer = resolveCustomer(req.getCustomerId());

        PrepaidCardOrder o = new PrepaidCardOrder();
        o.setOrderNo(nextNo(ORDER_NO_PREFIX, false));
        o.setCardNo(nextNo(CARD_NO_PREFIX, true));
        o.setTemplateId(template.getId());
        o.setTemplateName(template.getName());
        o.setPayAmount(template.getPayAmount());
        o.setBonusAmount(template.getBonusAmount());
        o.setValidityMonths(template.getValidityMonths());
        int extend = template.getValidityMonths() == null || template.getExtendMonths() == null
                ? 0 : template.getExtendMonths();
        o.setExtendMonths(extend);
        o.setCustomerId(customer == null ? null : customer.getId());
        o.setCustomerName(req.getCustomerName().trim());
        // 入参电话优先，没填时用大客户档案里的兜底
        o.setCustomerPhone(phoneOf(req.getCustomerPhone(), customer));
        LocalDateTime buyTime = req.getBuyTime();
        o.setBuyTime(buyTime);
        o.setExpireTime(template.getValidityMonths() == null ? null : buyTime.plusMonths(template.getValidityMonths()));
        o.setExtended(0);
        o.setConsumedAmount(BigDecimal.ZERO);
        o.setReturnedAmount(BigDecimal.ZERO);
        o.setStatus(PrepaidCardStatus.ACTIVE);
        o.setRemark(blankToNull(req.getRemark()));
        o.setOperator(me.getRealName());
        orderMapper.insert(o);

        log.info("售出储值卡: id={} orderNo={} cardNo={} template={} customer={} pay={} bonus={} expireTime={} operator={}",
                o.getId(), o.getOrderNo(), o.getCardNo(), o.getTemplateName(), o.getCustomerName(),
                o.getPayAmount(), o.getBonusAmount(), o.getExpireTime(), me.getRealName());
        return o.getId();
    }

    /**
     * 申请一次延期：每张卡只能办一次。
     * <p>
     * 仅支持「未作废 + 有到期时间（非长期有效）+ 模板可延期月数 &gt; 0 + 尚未延期」的卡；
     * 未到期的从原到期日顺延，已过期的从当前时间顺延（重新获得完整延期时长）。
     */
    @Transactional(rollbackFor = Exception.class)
    public void extend(Long id) {
        SysUser me = currentUserService.require();
        requireWriter(me);
        PrepaidCardOrder existing = getExisting(id);
        if (PrepaidCardStatus.REFUNDED.equals(existing.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "已退卡的储值卡不能申请延期");
        }
        if (!PrepaidCardStatus.ACTIVE.equals(existing.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "已作废的储值卡不能申请延期");
        }
        if (existing.getExpireTime() == null) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "长期有效的储值卡没有到期日，无需延期");
        }
        int extendMonths = existing.getExtendMonths() == null ? 0 : existing.getExtendMonths();
        if (extendMonths <= 0) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "该储值卡不支持延期（可延期月数为 0）");
        }
        if (Integer.valueOf(1).equals(existing.getExtended())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "每张储值卡只能申请一次延期，该卡已延期过");
        }

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime base = existing.getExpireTime().isAfter(now) ? existing.getExpireTime() : now;
        LocalDateTime newExpire = base.plusMonths(extendMonths);
        orderMapper.update(null, Wrappers.<PrepaidCardOrder>lambdaUpdate()
                .eq(PrepaidCardOrder::getId, id)
                .eq(PrepaidCardOrder::getStatus, PrepaidCardStatus.ACTIVE)
                .eq(PrepaidCardOrder::getExtended, 0)
                .set(PrepaidCardOrder::getExpireTime, newExpire)
                .set(PrepaidCardOrder::getExtended, 1)
                .set(PrepaidCardOrder::getExtendTime, now)
                .set(PrepaidCardOrder::getUpdateTime, now));

        log.info("储值卡申请延期: id={} cardNo={} {}个月 {} -> {} operator={}",
                id, existing.getCardNo(), extendMonths, existing.getExpireTime(), newExpire, me.getRealName());
    }

    /** 作废储值卡：仅生效卡可作废，记录作废时间与原因；作废后不可恢复，仅已作废可删除 */
    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long id, PrepaidOrderCancelRequest req) {
        SysUser me = currentUserService.require();
        requireWriter(me);
        PrepaidCardOrder existing = getExisting(id);
        if (PrepaidCardStatus.CANCELLED.equals(existing.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "该储值卡已作废，无需重复操作");
        }
        if (PrepaidCardStatus.REFUNDED.equals(existing.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "该储值卡已退卡，不能作废");
        }

        LocalDateTime now = LocalDateTime.now();
        orderMapper.update(null, Wrappers.<PrepaidCardOrder>lambdaUpdate()
                .eq(PrepaidCardOrder::getId, id)
                .eq(PrepaidCardOrder::getStatus, PrepaidCardStatus.ACTIVE)
                .set(PrepaidCardOrder::getStatus, PrepaidCardStatus.CANCELLED)
                .set(PrepaidCardOrder::getCancelTime, now)
                .set(PrepaidCardOrder::getCancelReason, req == null ? null : blankToNull(req.getReason()))
                .set(PrepaidCardOrder::getUpdateTime, now));

        log.info("储值卡作废: id={} orderNo={} cardNo={} operator={}",
                id, existing.getOrderNo(), existing.getCardNo(), me.getRealName());
    }

    /** 删除售卡订单：仅「已作废」可删，逻辑删除；生效 / 过期的卡是已发生交易要留档 */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        SysUser me = currentUserService.require();
        requireWriter(me);
        PrepaidCardOrder existing = getExisting(id);
        if (!PrepaidCardStatus.CANCELLED.equals(existing.getStatus())) {
            String display = PrepaidCardStatus.displayOf(existing.getStatus(), existing.getExpireTime(), LocalDateTime.now());
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "只有「已作废」的储值卡订单可以删除，当前状态：" + PrepaidCardStatus.labelOfDisplay(display));
        }
        orderMapper.deleteById(id);
        log.info("删除售卡订单: id={} orderNo={} cardNo={} operator={}",
                id, existing.getOrderNo(), existing.getCardNo(), me.getRealName());
    }

    /* ================= 内部方法 ================= */

    /** 销售岗（销售专员 / 主管）或主管级及以上可以维护售卡订单 */
    private boolean canWrite(SysUser me) {
        return UserRole.canManage(me.getRole()) || UserRole.isSales(me.getRole());
    }

    private void requireWriter(SysUser me) {
        if (!canWrite(me)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只有销售岗或主管级及以上可以维护储值卡订单");
        }
    }

    private PrepaidCardOrder getExisting(Long id) {
        PrepaidCardOrder o = orderMapper.selectById(id);
        if (o == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, "储值卡订单不存在或已被删除");
        }
        return o;
    }

    /** 关联大客户：传了就必须存在（逻辑删除的查不到），返回档案用于补电话 */
    private KeyCustomer resolveCustomer(Long customerId) {
        if (customerId == null) {
            return null;
        }
        KeyCustomer customer = keyCustomerMapper.selectById(customerId);
        if (customer == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "关联的大客户不存在或已被删除");
        }
        return customer;
    }

    /** 客户电话：入参优先，没填时用档案里的兜底 */
    private String phoneOf(String input, KeyCustomer customer) {
        if (StringUtils.hasText(input)) {
            return input.trim();
        }
        return customer == null ? null : blankToNull(customer.getPhone());
    }

    /**
     * 生成当日流水号：订单号 PC + yyyyMMdd + 4 位 / 卡号 CD + yyyyMMdd + 4 位。
     * 取最大号时包含已删除记录，已用过的号不再复用。
     */
    private String nextNo(String prefix, boolean cardNo) {
        String head = prefix + LocalDate.now().format(NO_DATE);
        int seq = (cardNo ? orderMapper.maxCardNoSeq(head, head.length())
                : orderMapper.maxOrderNoSeq(head, head.length())) + 1;
        return head + String.format("%04d", seq);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
