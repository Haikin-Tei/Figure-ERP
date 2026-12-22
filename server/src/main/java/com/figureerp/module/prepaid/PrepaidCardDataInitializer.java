package com.figureerp.module.prepaid;

import com.figureerp.module.customer.entity.KeyCustomer;
import com.figureerp.module.customer.mapper.KeyCustomerMapper;
import com.figureerp.module.prepaid.constant.PrepaidCardStatus;
import com.figureerp.module.prepaid.constant.PrepaidFlowType;
import com.figureerp.module.prepaid.constant.PrepaidTemplateStatus;
import com.figureerp.module.prepaid.entity.PrepaidCardFlow;
import com.figureerp.module.prepaid.entity.PrepaidCardOrder;
import com.figureerp.module.prepaid.entity.PrepaidCardTemplate;
import com.figureerp.module.prepaid.mapper.PrepaidCardFlowMapper;
import com.figureerp.module.prepaid.mapper.PrepaidCardOrderMapper;
import com.figureerp.module.prepaid.mapper.PrepaidCardTemplateMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 首次启动时写入储值卡充值演示数据：
 * <ul>
 *   <li>4 个模板：充100送10（1 年 / 可延期 3 个月）、充200送50（2 年 / 可延期 6 个月）、
 *       充500送150（长期有效 / 不支持延期）、充1000送400（停用样本）；</li>
 *   <li>5 条购买记录：已过期未延期（可演示申请一次延期）、已延期（生效中、已延期过）、
 *       正常生效中、长期有效、已作废（可演示删除）；</li>
 *   <li>售后演示：苏晚棠（200送50）已消费 80、退货回退 20（净消费 60）；
 *       温以宁（500送150 长期有效）已消费 200。</li>
 * </ul>
 * {@code @Order(80)}：排在大客户初始化（{@code @Order(70)}）之后，按姓名把售卡记录挂到客户档案；
 * 档案不存在时按散客处理。各表独立判空，表里已有数据不会重复写。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@Order(80)
@ConditionalOnProperty(name = "app.init-prepaid-card.enabled", havingValue = "true", matchIfMissing = true)
public class PrepaidCardDataInitializer implements ApplicationRunner {

    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final String OPERATOR = "系统管理员";

    private final PrepaidCardTemplateMapper templateMapper;
    private final PrepaidCardOrderMapper orderMapper;
    private final PrepaidCardFlowMapper flowMapper;
    private final KeyCustomerMapper customerMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        try {
            seedTemplates();
            seedOrders();
        } catch (Exception e) {
            // 表没建时不影响应用启动，只提示怎么处理
            log.error("初始化储值卡充值演示数据失败，请确认已执行 db/schema.sql 建表: {}", e.getMessage());
        }
    }

    /* ================= 模板 ================= */

    private void seedTemplates() {
        Long count = templateMapper.selectCount(null);
        if (count != null && count > 0) {
            log.info("储值卡模板已有 {} 条记录，跳过初始化", count);
            return;
        }
        LocalDateTime now = LocalDateTime.now().withNano(0);

        templateMapper.insert(template("充100送10", "100.00", "10.00", 12, 3,
                PrepaidTemplateStatus.ENABLED, "入门体验卡：有效期 12 个月，可申请一次延期 3 个月（演示数据）", now));
        templateMapper.insert(template("充200送50", "200.00", "50.00", 24, 6,
                PrepaidTemplateStatus.ENABLED, "畅玩卡：有效期 24 个月，可申请一次延期 6 个月（演示数据）", now));
        templateMapper.insert(template("充500送150", "500.00", "150.00", null, 0,
                PrepaidTemplateStatus.ENABLED, "长期卡：不受时间限制，无到期日，不支持延期（演示数据）", now));
        templateMapper.insert(template("充1000送400", "1000.00", "400.00", 36, 6,
                PrepaidTemplateStatus.DISABLED, "旗舰档位（演示数据，已停用）", now));

        log.warn("已生成 4 个储值卡模板演示数据（含 1 个长期有效、1 个已停用）");
    }

    private PrepaidCardTemplate template(String name, String pay, String bonus,
                                         Integer validityMonths, int extendMonths,
                                         int status, String remark, LocalDateTime now) {
        PrepaidCardTemplate t = new PrepaidCardTemplate();
        t.setName(name);
        t.setPayAmount(new BigDecimal(pay));
        t.setBonusAmount(new BigDecimal(bonus));
        t.setValidityMonths(validityMonths);
        t.setExtendMonths(extendMonths);
        t.setStatus(status);
        t.setRemark(remark);
        t.setOperator(OPERATOR);
        t.setCreateTime(now);
        t.setUpdateTime(now);
        return t;
    }

    /* ================= 售卡订单 ================= */

    private void seedOrders() {
        Long count = orderMapper.selectCount(null);
        if (count != null && count > 0) {
            log.info("储值卡购买记录已有 {} 条记录，跳过初始化", count);
            return;
        }
        Map<String, PrepaidCardTemplate> templates = templateMapper.selectList(null).stream()
                .collect(Collectors.toMap(PrepaidCardTemplate::getName, Function.identity(), (a, b) -> a));
        Map<String, KeyCustomer> customers = customerMapper.selectList(null).stream()
                .collect(Collectors.toMap(KeyCustomer::getName, Function.identity(), (a, b) -> a));

        LocalDateTime now = LocalDateTime.now().withNano(0);
        int created = 0;

        // 1) 已过期且未延期：12 个月有效期，14 个月前买的 → 演示「申请一次延期」（已过期可从当前时间顺延）
        created += insert(1, now.minusMonths(14), "沈亦舟", customers, templates, "充100送10",
                false, null, PrepaidCardStatus.ACTIVE, null, null,
                "演示数据：已过期，可申请一次延期", now);

        // 2) 已延期一次：24 个月有效期，20 个月前买、2 个月前延期 6 个月 → 到期日顺延到 30 个月后（生效中）
        LocalDateTime buy2 = now.minusMonths(20);
        created += insert(2, buy2, "苏晚棠", customers, templates, "充200送50",
                true, now.minusMonths(2), PrepaidCardStatus.ACTIVE, null, null,
                "演示数据：已延期 6 个月，不能再申请延期", now);

        // 3) 正常生效中：12 个月有效期，3 个月前买，尚未延期
        created += insert(3, now.minusMonths(3), "陆星野", customers, templates, "充100送10",
                false, null, PrepaidCardStatus.ACTIVE, null, null,
                "演示数据：生效中，可申请一次延期 3 个月", now);

        // 4) 长期有效：无到期日，不支持延期
        created += insert(4, now.minusMonths(6), "温以宁", customers, templates, "充500送150",
                false, null, PrepaidCardStatus.ACTIVE, null, null,
                "演示数据：长期有效卡，无到期日", now);

        // 5) 已作废：可演示删除（仅已作废可删）
        created += insert(5, now.minusMonths(2), "江砚", customers, templates, "充100送10",
                false, null, PrepaidCardStatus.CANCELLED, now.minusMonths(1),
                "客户未使用，协商退款作废（演示数据）", "演示数据：已作废，可删除", now);

        if (created > 0) {
            seedAfterSaleDemo(now);
            log.warn("已生成 {} 条储值卡购买记录演示数据（覆盖生效中 / 已过期 / 长期有效 / 已作废 / 已延期）", created);
        }
    }

    /** 售后演示：给两张演示卡补消费 / 退货回退与对应流水，方便打开「储值卡售后」直接看到两种退卡场景 */
    private void seedAfterSaleDemo(LocalDateTime now) {
        Long flowCount = flowMapper.selectCount(null);
        if (flowCount != null && flowCount > 0) {
            return;
        }
        Map<String, PrepaidCardOrder> orders = orderMapper.selectList(null).stream()
                .collect(Collectors.toMap(PrepaidCardOrder::getCustomerName, Function.identity(), (a, b) -> a));

        // 苏晚棠（充200送50）：消费 80、随后退货回退 20 → 净消费 60，余额 190，按 8 折退 152
        PrepaidCardOrder su = orders.get("苏晚棠");
        if (su != null) {
            orderMapper.update(null, Wrappers.<PrepaidCardOrder>lambdaUpdate()
                    .eq(PrepaidCardOrder::getId, su.getId())
                    .set(PrepaidCardOrder::getConsumedAmount, new BigDecimal("80.00"))
                    .set(PrepaidCardOrder::getReturnedAmount, new BigDecimal("20.00"))
                    .set(PrepaidCardOrder::getUpdateTime, now));
            flow(su, PrepaidFlowType.CONSUME, "80.00", now.minusMonths(1), "演示数据：到店消费", now);
            flow(su, PrepaidFlowType.ROLLBACK, "20.00", now.minusDays(20), "演示数据：部分商品退货回退", now);
        }

        // 温以宁（充500送150，长期有效）：消费 200 → 净消费 200，余额 450，按 10/13 折退约 346.15
        PrepaidCardOrder wen = orders.get("温以宁");
        if (wen != null) {
            orderMapper.update(null, Wrappers.<PrepaidCardOrder>lambdaUpdate()
                    .eq(PrepaidCardOrder::getId, wen.getId())
                    .set(PrepaidCardOrder::getConsumedAmount, new BigDecimal("200.00"))
                    .set(PrepaidCardOrder::getReturnedAmount, BigDecimal.ZERO)
                    .set(PrepaidCardOrder::getUpdateTime, now));
            flow(wen, PrepaidFlowType.CONSUME, "200.00", now.minusMonths(2), "演示数据：到店消费", now);
        }
    }

    private void flow(PrepaidCardOrder o, String type, String amount, LocalDateTime flowTime,
                      String remark, LocalDateTime now) {
        PrepaidCardFlow f = new PrepaidCardFlow();
        f.setCardId(o.getId());
        f.setCardNo(o.getCardNo());
        f.setType(type);
        f.setAmount(new BigDecimal(amount));
        f.setFlowTime(flowTime);
        f.setRemark(remark);
        f.setOperator(OPERATOR);
        f.setCreateTime(now);
        f.setUpdateTime(now);
        flowMapper.insert(f);
    }

    /**
     * 插入一条演示售卡订单（不含主键）。
     *
     * @param seq       序号（拼订单号 / 卡号流水，不同日期的日期段天然不同）
     * @param buyTime   购买时间
     * @param extended  是否已延期；已延期时到期时间在有效期基础上再加 extendMonths
     * @param extendTime 延期时间（未延期传 null）
     * @return 1 成功 / 0 对应模板缺失跳过
     */
    private int insert(int seq, LocalDateTime buyTime, String customerName,
                       Map<String, KeyCustomer> customers, Map<String, PrepaidCardTemplate> templates,
                       String templateName, boolean extended, LocalDateTime extendTime,
                       String status, LocalDateTime cancelTime, String cancelReason,
                       String remark, LocalDateTime now) {
        PrepaidCardTemplate t = templates.get(templateName);
        if (t == null) {
            return 0;
        }
        KeyCustomer customer = customers.get(customerName);
        PrepaidCardOrder o = new PrepaidCardOrder();
        String datePart = buyTime.format(NO_DATE);
        o.setOrderNo("PC" + datePart + String.format("%04d", seq));
        o.setCardNo("CD" + datePart + String.format("%04d", seq));
        o.setTemplateId(t.getId());
        o.setTemplateName(t.getName());
        o.setPayAmount(t.getPayAmount());
        o.setBonusAmount(t.getBonusAmount());
        o.setValidityMonths(t.getValidityMonths());
        o.setExtendMonths(t.getExtendMonths());
        o.setCustomerId(customer == null ? null : customer.getId());
        o.setCustomerName(customerName);
        o.setCustomerPhone(customer == null ? null : customer.getPhone());
        o.setBuyTime(buyTime);
        if (t.getValidityMonths() == null) {
            o.setExpireTime(null);
        } else {
            int months = t.getValidityMonths() + (extended ? t.getExtendMonths() : 0);
            o.setExpireTime(buyTime.plusMonths(months));
        }
        o.setExtended(extended ? 1 : 0);
        o.setExtendTime(extended ? extendTime : null);
        o.setStatus(status);
        o.setCancelTime(cancelTime);
        o.setCancelReason(cancelReason);
        o.setRemark(remark);
        o.setOperator(OPERATOR);
        o.setCreateTime(now);
        o.setUpdateTime(now);
        orderMapper.insert(o);
        return 1;
    }
}
