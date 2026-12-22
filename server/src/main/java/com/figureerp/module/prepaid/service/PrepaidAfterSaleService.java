package com.figureerp.module.prepaid.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.figureerp.common.constant.UserRole;
import com.figureerp.common.exception.BusinessException;
import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.ResultCode;
import com.figureerp.module.prepaid.constant.PrepaidCardStatus;
import com.figureerp.module.prepaid.constant.PrepaidFlowType;
import com.figureerp.module.prepaid.constant.PrepaidRefundType;
import com.figureerp.module.prepaid.converter.PrepaidOrderConverter;
import com.figureerp.module.prepaid.converter.PrepaidRefundCalculator;
import com.figureerp.module.prepaid.dto.PrepaidAfterSaleQuery;
import com.figureerp.module.prepaid.dto.PrepaidFlowRequest;
import com.figureerp.module.prepaid.dto.PrepaidRefundRequest;
import com.figureerp.module.prepaid.entity.PrepaidCardFlow;
import com.figureerp.module.prepaid.entity.PrepaidCardOrder;
import com.figureerp.module.prepaid.mapper.PrepaidCardFlowMapper;
import com.figureerp.module.prepaid.mapper.PrepaidCardOrderMapper;
import com.figureerp.module.prepaid.vo.PrepaidAfterSaleSummaryVO;
import com.figureerp.module.prepaid.vo.PrepaidCardFlowVO;
import com.figureerp.module.prepaid.vo.PrepaidOrderVO;
import com.figureerp.module.prepaid.vo.PrepaidRefundPreviewVO;
import com.figureerp.module.system.entity.SysUser;
import com.figureerp.module.system.service.CurrentUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 储值卡售后：消费登记、退货回退、退卡结算与流水查询。
 *
 * <p>退卡口径（与 {@link PrepaidRefundCalculator} 完全一致，试算与结算共用）：
 * <ul>
 *   <li><b>未消费全额退</b>：净消费（已消费 − 退货回退）为 0 → 全额退还实付金额；</li>
 *   <li><b>已消费按比例退</b>：储值卡本身打了折扣（折扣率 = 实付 ÷ 到账），
 *       已用掉的部分按原价扣、剩余部分只能按同一折扣折回现金：
 *       应退 = 剩余余额（到账 − 已消费 + 退货回退）× 折扣率；</li>
 *   <li><b>退货回退</b>：用卡消费的订单发生退货时，把消费金额退回卡内（returned_amount 增加），
 *       退卡试算按净消费重新计算（若全部回退则回到全额退）；</li>
 *   <li><b>限制</b>：已过期 / 已作废 / 已退卡 / 余额为 0 的卡不能退卡；退卡后 status = R 不可撤销。</li>
 * </ul>
 *
 * <p>权限：查询（列表 / 统计 / 流水 / 试算）对所有登录用户开放；
 * 消费登记 / 退货回退 / 退卡限销售岗或主管级及以上，与售卡订单写口径一致。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PrepaidAfterSaleService {

    private final PrepaidCardOrderMapper orderMapper;
    private final PrepaidCardFlowMapper flowMapper;
    private final CurrentUserService currentUserService;

    /* ================= 查询 ================= */

    /**
     * 售后列表：只列未作废的卡（生效中 / 已过期 / 长期有效 / 已退卡）。
     * 已作废的卡在「储值卡购买记录」里查。
     */
    public PageResult<PrepaidOrderVO> page(PrepaidAfterSaleQuery q) {
        SysUser me = currentUserService.require();
        boolean canWrite = canWrite(me);
        LocalDateTime now = LocalDateTime.now();

        LambdaQueryWrapper<PrepaidCardOrder> w = Wrappers.lambdaQuery();
        w.in(PrepaidCardOrder::getStatus, List.of(PrepaidCardStatus.ACTIVE, PrepaidCardStatus.REFUNDED));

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
                case PrepaidCardStatus.DISPLAY_REFUNDED -> w.eq(PrepaidCardOrder::getStatus, PrepaidCardStatus.REFUNDED);
                default -> {
                    // @Pattern 已限制 A/E/L/R，保持无过滤
                }
            }
        }
        if (StringUtils.hasText(q.getConsumeState())) {
            if ("UNUSED".equals(q.getConsumeState().trim())) {
                w.apply("consumed_amount <= returned_amount");
            } else if ("USED".equals(q.getConsumeState().trim())) {
                w.apply("consumed_amount > returned_amount");
            }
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
            case "consumedDesc" -> w.orderByDesc(PrepaidCardOrder::getConsumedAmount).orderByDesc(PrepaidCardOrder::getId);
            default -> w.orderByDesc(PrepaidCardOrder::getBuyTime).orderByDesc(PrepaidCardOrder::getId);
        }

        Page<PrepaidCardOrder> page = orderMapper.selectPage(new Page<>(q.getPage(), q.getSize()), w);
        return PageResult.of(page, o -> PrepaidOrderConverter.toVO(o, canWrite, now));
    }

    /** 售后顶部统计（未作废、未删除口径） */
    public PrepaidAfterSaleSummaryVO summary() {
        currentUserService.require();
        PrepaidAfterSaleSummaryVO vo = orderMapper.afterSaleSummary();
        if (vo == null) {
            vo = new PrepaidAfterSaleSummaryVO();
        }
        if (vo.getTotal() == null) {
            vo.setTotal(0L);
        }
        if (vo.getUnusedPending() == null) {
            vo.setUnusedPending(0L);
        }
        if (vo.getUsedPending() == null) {
            vo.setUsedPending(0L);
        }
        if (vo.getRefundedCount() == null) {
            vo.setRefundedCount(0L);
        }
        if (vo.getRefundedAmount() == null) {
            vo.setRefundedAmount(BigDecimal.ZERO);
        }
        return vo;
    }

    /** 某张卡的售后流水（消费 / 退货回退 / 退卡结算），按业务时间倒序 */
    public List<PrepaidCardFlowVO> flows(Long id) {
        currentUserService.require();
        PrepaidCardOrder order = getExisting(id);
        List<PrepaidCardFlow> rows = flowMapper.selectList(
                Wrappers.<PrepaidCardFlow>lambdaQuery()
                        .eq(PrepaidCardFlow::getCardId, order.getId())
                        .orderByDesc(PrepaidCardFlow::getFlowTime)
                        .orderByDesc(PrepaidCardFlow::getId));
        return rows.stream().map(PrepaidAfterSaleService::toFlowVO).toList();
    }

    /** 退卡试算：按当前消费 / 退货回退数据算出应退金额与计算过程 */
    public PrepaidRefundPreviewVO refundPreview(Long id) {
        currentUserService.require();
        PrepaidCardOrder o = getExisting(id);
        LocalDateTime now = LocalDateTime.now();
        BigDecimal pay = PrepaidRefundCalculator.num(o.getPayAmount());
        BigDecimal bonus = PrepaidRefundCalculator.num(o.getBonusAmount());
        BigDecimal consumed = PrepaidRefundCalculator.num(o.getConsumedAmount());
        BigDecimal returned = PrepaidRefundCalculator.num(o.getReturnedAmount());

        PrepaidRefundPreviewVO vo = new PrepaidRefundPreviewVO();
        vo.setCardId(o.getId());
        vo.setOrderNo(o.getOrderNo());
        vo.setCardNo(o.getCardNo());
        vo.setTemplateId(o.getTemplateId());
        vo.setTemplateName(o.getTemplateName());
        vo.setCustomerName(o.getCustomerName());
        vo.setCustomerPhone(o.getCustomerPhone());
        vo.setStatus(o.getStatus());
        String display = PrepaidCardStatus.displayOf(o.getStatus(), o.getExpireTime(), now);
        vo.setDisplayStatus(display);
        vo.setStatusText(PrepaidCardStatus.labelOfDisplay(display));

        vo.setPayAmount(PrepaidRefundCalculator.money(pay));
        vo.setBonusAmount(PrepaidRefundCalculator.money(bonus));
        vo.setTotalAmount(PrepaidRefundCalculator.total(pay, bonus));
        vo.setConsumedAmount(PrepaidRefundCalculator.money(consumed));
        vo.setReturnedAmount(PrepaidRefundCalculator.money(returned));
        vo.setNetConsumedAmount(PrepaidRefundCalculator.netConsumed(consumed, returned));
        vo.setBalanceAmount(PrepaidRefundCalculator.balance(pay, bonus, consumed, returned));
        BigDecimal rate = PrepaidRefundCalculator.discountRate(pay, bonus);
        vo.setDiscountRate(rate);
        vo.setDiscountText(PrepaidRefundCalculator.discountText(rate));

        String mode = PrepaidRefundCalculator.refundMode(consumed, returned);
        vo.setRefundMode(mode);
        vo.setRefundModeText(PrepaidRefundType.labelOf(mode));
        vo.setRefundableAmount(PrepaidRefundCalculator.refundable(pay, bonus, consumed, returned));
        vo.setRefundRuleText(PrepaidRefundCalculator.ruleText(pay, bonus, consumed, returned));

        String block = PrepaidRefundCalculator.refundBlockReason(o.getStatus(), o.getExpireTime(),
                pay, bonus, consumed, returned, now);
        vo.setBlockReason(block);
        vo.setCanRefund(block == null);

        vo.setRefundType(o.getRefundType());
        vo.setRefundTypeText(PrepaidRefundType.labelOf(o.getRefundType()));
        vo.setRefundAmount(o.getRefundAmount());
        vo.setRefundTime(o.getRefundTime());
        vo.setRefundReason(o.getRefundReason());
        vo.setRefundOperator(o.getRefundOperator());
        return vo;
    }

    /* ================= 写操作 ================= */

    /**
     * 登记消费：按面额从余额扣减（含赠送部分），amount ≤ 当前剩余余额。
     */
    @Transactional(rollbackFor = Exception.class)
    public void consume(Long id, PrepaidFlowRequest req) {
        SysUser me = currentUserService.require();
        requireWriter(me);
        PrepaidCardOrder existing = getExisting(id);
        LocalDateTime now = LocalDateTime.now().withNano(0);
        requireActiveUsable(existing, now, "登记消费");

        BigDecimal pay = PrepaidRefundCalculator.num(existing.getPayAmount());
        BigDecimal bonus = PrepaidRefundCalculator.num(existing.getBonusAmount());
        BigDecimal consumed = PrepaidRefundCalculator.num(existing.getConsumedAmount());
        BigDecimal returned = PrepaidRefundCalculator.num(existing.getReturnedAmount());
        BigDecimal balance = PrepaidRefundCalculator.balance(pay, bonus, consumed, returned);
        if (req.getAmount().compareTo(balance) > 0) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "消费金额超过卡内余额（当前余额 ¥" + balance.toPlainString() + "）");
        }
        LocalDateTime flowTime = resolveFlowTime(req.getFlowTime(), existing.getBuyTime(), now);

        BigDecimal newConsumed = PrepaidRefundCalculator.money(consumed.add(req.getAmount()));
        orderMapper.update(null, Wrappers.<PrepaidCardOrder>lambdaUpdate()
                .eq(PrepaidCardOrder::getId, id)
                .eq(PrepaidCardOrder::getStatus, PrepaidCardStatus.ACTIVE)
                .set(PrepaidCardOrder::getConsumedAmount, newConsumed)
                .set(PrepaidCardOrder::getUpdateTime, now));

        insertFlow(existing, PrepaidFlowType.CONSUME, req.getAmount(), flowTime,
                blankToNull(req.getRemark()), me, now);
        log.info("储值卡登记消费: id={} cardNo={} amount={} balanceAfter={} operator={}",
                id, existing.getCardNo(), req.getAmount(),
                PrepaidRefundCalculator.balance(pay, bonus, newConsumed, returned), me.getRealName());
    }

    /**
     * 登记退货回退：用卡消费的订单发生退货，把消费金额退回卡内（amount ≤ 已消费未回退金额）。
     * 退货回退不计入「再度消费」，而是让退卡试算按更小的净消费重新计算。
     */
    @Transactional(rollbackFor = Exception.class)
    public void rollback(Long id, PrepaidFlowRequest req) {
        SysUser me = currentUserService.require();
        requireWriter(me);
        PrepaidCardOrder existing = getExisting(id);
        LocalDateTime now = LocalDateTime.now().withNano(0);
        requireActiveUsable(existing, now, "登记退货回退");

        BigDecimal consumed = PrepaidRefundCalculator.num(existing.getConsumedAmount());
        BigDecimal returned = PrepaidRefundCalculator.num(existing.getReturnedAmount());
        BigDecimal net = PrepaidRefundCalculator.netConsumed(consumed, returned);
        if (net.signum() <= 0) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "当前没有已消费未回退的金额，无需退货回退");
        }
        if (req.getAmount().compareTo(net) > 0) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "退货回退金额不能超过已消费未回退金额（当前 ¥" + net.toPlainString() + "）");
        }
        LocalDateTime flowTime = resolveFlowTime(req.getFlowTime(), existing.getBuyTime(), now);

        BigDecimal newReturned = PrepaidRefundCalculator.money(returned.add(req.getAmount()));
        orderMapper.update(null, Wrappers.<PrepaidCardOrder>lambdaUpdate()
                .eq(PrepaidCardOrder::getId, id)
                .eq(PrepaidCardOrder::getStatus, PrepaidCardStatus.ACTIVE)
                .set(PrepaidCardOrder::getReturnedAmount, newReturned)
                .set(PrepaidCardOrder::getUpdateTime, now));

        insertFlow(existing, PrepaidFlowType.ROLLBACK, req.getAmount(), flowTime,
                blankToNull(req.getRemark()), me, now);
        log.info("储值卡退货回退: id={} cardNo={} amount={} netConsumedAfter={} operator={}",
                id, existing.getCardNo(), req.getAmount(),
                PrepaidRefundCalculator.netConsumed(consumed, newReturned), me.getRealName());
    }

    /**
     * 办理退卡：按规则试算并落库 —— status A→R，写 refund_type / refund_amount / refund_time /
     * refund_reason / refund_operator，同时记一条 F 退卡结算流水。
     * <p>退卡是终态，不可撤销；已退卡、已作废、已过期、余额为 0 的卡会被拒绝。
     */
    @Transactional(rollbackFor = Exception.class)
    public void refund(Long id, PrepaidRefundRequest req) {
        SysUser me = currentUserService.require();
        requireWriter(me);
        PrepaidCardOrder existing = getExisting(id);
        LocalDateTime now = LocalDateTime.now().withNano(0);
        BigDecimal pay = PrepaidRefundCalculator.num(existing.getPayAmount());
        BigDecimal bonus = PrepaidRefundCalculator.num(existing.getBonusAmount());
        BigDecimal consumed = PrepaidRefundCalculator.num(existing.getConsumedAmount());
        BigDecimal returned = PrepaidRefundCalculator.num(existing.getReturnedAmount());

        String block = PrepaidRefundCalculator.refundBlockReason(existing.getStatus(), existing.getExpireTime(),
                pay, bonus, consumed, returned, now);
        if (block != null) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, block);
        }
        String type = PrepaidRefundCalculator.refundMode(consumed, returned);
        BigDecimal refundAmount = PrepaidRefundCalculator.refundable(pay, bonus, consumed, returned);
        String reason = req == null ? null : blankToNull(req.getReason());

        int updated = orderMapper.update(null, Wrappers.<PrepaidCardOrder>lambdaUpdate()
                .eq(PrepaidCardOrder::getId, id)
                .eq(PrepaidCardOrder::getStatus, PrepaidCardStatus.ACTIVE)
                .set(PrepaidCardOrder::getStatus, PrepaidCardStatus.REFUNDED)
                .set(PrepaidCardOrder::getRefundType, type)
                .set(PrepaidCardOrder::getRefundAmount, refundAmount)
                .set(PrepaidCardOrder::getRefundTime, now)
                .set(PrepaidCardOrder::getRefundReason, reason)
                .set(PrepaidCardOrder::getRefundOperator, me.getRealName())
                .set(PrepaidCardOrder::getUpdateTime, now));
        if (updated == 0) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "储值卡状态已变化，请刷新后重试");
        }
        insertFlow(existing, PrepaidFlowType.REFUND, refundAmount, now, reason, me, now);
        log.info("储值卡退卡结算: id={} cardNo={} type={} refundAmount={} pay={} bonus={} consumed={} returned={} operator={}",
                id, existing.getCardNo(), type, refundAmount, pay, bonus, consumed, returned, me.getRealName());
    }

    /* ================= 内部方法 ================= */

    private boolean canWrite(SysUser me) {
        return UserRole.canManage(me.getRole()) || UserRole.isSales(me.getRole());
    }

    private void requireWriter(SysUser me) {
        if (!canWrite(me)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只有销售岗或主管级及以上可以维护储值卡售后");
        }
    }

    private PrepaidCardOrder getExisting(Long id) {
        PrepaidCardOrder o = orderMapper.selectById(id);
        if (o == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, "储值卡订单不存在或已被删除");
        }
        return o;
    }

    /** 消费 / 退货回退只允许在「生效可用（未作废、未退卡、未过期）」的卡上登记 */
    private void requireActiveUsable(PrepaidCardOrder o, LocalDateTime now, String action) {
        if (PrepaidCardStatus.REFUNDED.equals(o.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "已退卡的储值卡不能" + action);
        }
        if (!PrepaidCardStatus.ACTIVE.equals(o.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "已作废的储值卡不能" + action);
        }
        if (o.getExpireTime() != null && !o.getExpireTime().isAfter(now)) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "已过期的储值卡不能" + action);
        }
    }

    /** 业务发生时间：默认当前；不能晚于当前、不能早于购卡时间 */
    private LocalDateTime resolveFlowTime(LocalDateTime input, LocalDateTime buyTime, LocalDateTime now) {
        LocalDateTime t = input == null ? now : input;
        if (t.isAfter(now)) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "发生时间不能晚于当前时间");
        }
        if (buyTime != null && t.isBefore(buyTime)) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "发生时间不能早于购卡时间");
        }
        return t;
    }

    private void insertFlow(PrepaidCardOrder order, String type, BigDecimal amount, LocalDateTime flowTime,
                            String remark, SysUser me, LocalDateTime now) {
        PrepaidCardFlow f = new PrepaidCardFlow();
        f.setCardId(order.getId());
        f.setCardNo(order.getCardNo());
        f.setType(type);
        f.setAmount(PrepaidRefundCalculator.money(amount));
        f.setFlowTime(flowTime);
        f.setRemark(remark);
        f.setOperator(me.getRealName());
        f.setCreateTime(now);
        f.setUpdateTime(now);
        flowMapper.insert(f);
    }

    private static PrepaidCardFlowVO toFlowVO(PrepaidCardFlow f) {
        PrepaidCardFlowVO vo = new PrepaidCardFlowVO();
        vo.setId(f.getId());
        vo.setCardId(f.getCardId());
        vo.setCardNo(f.getCardNo());
        vo.setType(f.getType());
        vo.setTypeText(PrepaidFlowType.labelOf(f.getType()));
        vo.setAmount(f.getAmount());
        vo.setFlowTime(f.getFlowTime());
        vo.setRemark(f.getRemark());
        vo.setOperator(f.getOperator());
        vo.setCreateTime(f.getCreateTime());
        return vo;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
