package com.figureerp.module.presale;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.figureerp.module.customer.entity.KeyCustomer;
import com.figureerp.module.customer.mapper.KeyCustomerMapper;
import com.figureerp.module.presale.constant.PresaleStatus;
import com.figureerp.module.presale.entity.PresaleOrder;
import com.figureerp.module.presale.mapper.PresaleOrderMapper;
import com.figureerp.module.product.entity.FigureProduct;
import com.figureerp.module.product.mapper.FigureProductMapper;
import com.figureerp.module.stock.entity.Warehouse;
import com.figureerp.module.stock.mapper.WarehouseMapper;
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
 * 首次启动时写入 5 条预售订单演示数据（覆盖待付定金 / 已付定金 / 待付尾款 / 已完成 / 已取消）。
 * <p>
 * {@code @Order(86)}：排在大客户初始化（{@code @Order(70)}）之后，
 * 按姓名把演示单挂到客户档案上（customer_id）；档案不存在时按散客处理。
 * 只在表为空时执行；表没建时只记日志，不影响应用启动。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@Order(86)
@ConditionalOnProperty(name = "app.init-presale-order.enabled", havingValue = "true", matchIfMissing = true)
public class PresaleOrderDataInitializer implements ApplicationRunner {

    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final PresaleOrderMapper presaleOrderMapper;
    private final KeyCustomerMapper customerMapper;
    private final WarehouseMapper warehouseMapper;
    private final FigureProductMapper productMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        try {
            Long count = presaleOrderMapper.selectCount(null);
            if (count != null && count > 0) {
                log.info("预售订单已有 {} 条记录，跳过初始化", count);
                return;
            }

            Map<String, KeyCustomer> customers = customerMapper.selectList(null).stream()
                    .collect(Collectors.toMap(KeyCustomer::getName, Function.identity(), (a, b) -> a));
            List<Warehouse> warehouses = warehouseMapper.selectList(Wrappers.<Warehouse>lambdaQuery()
                    .eq(Warehouse::getIsReturn, "N")
                    .eq(Warehouse::getStatus, "A")
                    .orderByAsc(Warehouse::getSortNo)
                    .orderByAsc(Warehouse::getId)
                    .last("LIMIT 1"));
            Long warehouseId = warehouses.isEmpty() ? null : warehouses.get(0).getId();
            List<FigureProduct> products = productMapper.selectList(Wrappers.<FigureProduct>lambdaQuery()
                    .eq(FigureProduct::getStatus, 1)
                    .orderByAsc(FigureProduct::getId)
                    .last("LIMIT 1"));
            Long productId = products.isEmpty() ? null : products.get(0).getId();
            LocalDateTime now = LocalDateTime.now().withNano(0);

            // 1) 待付定金：新货预告，定金还没收
            PresaleOrder pending = base(1, now.minusDays(1), "初音未来 2027 春季交响乐 1/7 手办", null,
                    "1099.00", 1, "300.00", "沈亦舟", customers, warehouseId,
                    "上海市 浦东新区 张江路 88 号",
                    "预计 2027 年 3 月到货，以实际到货为准", "演示数据 · 新货预告，交期不定不设时效",
                    PresaleStatus.PENDING_DEPOSIT);
            presaleOrderMapper.insert(pending);

            // 2) 已付定金（待到货）：交期不定，等新货到货
            PresaleOrder depositPaid = base(2, now.minusDays(3), "明日方舟 阿米娅 庆典 1/7 手办（再版）", null,
                    "899.00", 1, "200.00", "苏晚棠", customers, warehouseId,
                    "浙江省 杭州市 西湖区 文三路 90 号",
                    "预计 2027 年 4 月到货，以实际到货为准", "演示数据 · 已收定金，到货后通知补尾款",
                    PresaleStatus.DEPOSIT_PAID);
            depositPaid.setDepositTime(now.minusDays(2));
            presaleOrderMapper.insert(depositPaid);

            // 3) 待付尾款：新货已到，等客户补尾款
            PresaleOrder pendingBalance = base(3, now.minusDays(15), "原神 芙宁娜 1/7 手办", productId,
                    "1299.00", 1, "400.00", "温以宁", customers, warehouseId,
                    "江苏省 南京市 鼓楼区 中山北路 12 号",
                    "已到货，待客户补尾款", "演示数据 · 已到货并通知补尾款",
                    PresaleStatus.PENDING_BALANCE);
            pendingBalance.setDepositTime(now.minusDays(14));
            pendingBalance.setArrivalTime(now.minusDays(1));
            presaleOrderMapper.insert(pendingBalance);

            // 4) 已完成：定金 + 尾款已收齐
            PresaleOrder finished = base(4, now.minusDays(30), "EVA 绫波丽 1/7 手办", null,
                    "799.00", 1, "200.00", "江砚", customers, warehouseId,
                    "四川省 成都市 武侯区 天府大道 666 号",
                    "2026 年 12 月到货", "演示数据 · 定金与尾款均已收齐",
                    PresaleStatus.FINISHED);
            finished.setDepositTime(now.minusDays(29));
            finished.setArrivalTime(now.minusDays(7));
            finished.setBalanceTime(now.minusDays(5));
            finished.setFinishTime(now.minusDays(5));
            presaleOrderMapper.insert(finished);

            // 5) 已取消：客户取消预购（可删除样本）
            PresaleOrder cancelled = base(5, now.minusDays(20), "孤独摇滚 后藤独 1/7 手办", null,
                    "699.00", 1, "200.00", "陆星野", customers, warehouseId,
                    "广东省 深圳市 南山区 科技园南路 5 号",
                    "预计 2027 年 5 月到货，以实际到货为准", "演示数据 · 客户取消预购",
                    PresaleStatus.CANCELLED);
            cancelled.setCancelTime(now.minusDays(19));
            cancelled.setCancelReason("客户取消预购（演示数据）");
            presaleOrderMapper.insert(cancelled);

            log.warn("已生成 5 条预售订单演示数据（覆盖待付定金 / 已付定金 / 待付尾款 / 已完成 / 已取消）");
        } catch (Exception e) {
            // 表没建时不影响应用启动，只提示怎么处理
            log.error("初始化预售订单演示数据失败，请确认已执行 server/db/schema.sql 建表: {}", e.getMessage());
        }
    }

    /** 组装一条演示预售单（不含主键），按状态写常规字段 */
    private PresaleOrder base(int seq, LocalDateTime presaleTime, String productName, Long productId,
                              String unitPrice, int quantity, String depositAmount,
                              String customerName, Map<String, KeyCustomer> customers,
                              Long warehouseId, String receiverAddress, String arrivalNote,
                              String remark, String status) {
        PresaleOrder o = new PresaleOrder();
        o.setPresaleNo("PS" + presaleTime.format(NO_DATE) + String.format("%04d", seq));
        o.setPresaleTime(presaleTime);
        o.setProductId(productId);
        o.setProductName(productName);
        BigDecimal unit = new BigDecimal(unitPrice);
        BigDecimal total = unit.multiply(BigDecimal.valueOf(quantity));
        BigDecimal deposit = new BigDecimal(depositAmount);
        o.setQuantity(quantity);
        o.setUnitPrice(unit);
        o.setTotalAmount(total);
        o.setDepositAmount(deposit);
        o.setBalanceAmount(total.subtract(deposit));
        o.setArrivalNote(arrivalNote);
        KeyCustomer customer = customers.get(customerName);
        if (customer != null) {
            o.setCustomerId(customer.getId());
            o.setCustomerPhone(customer.getPhone());
        }
        o.setCustomerName(customerName);
        o.setWarehouseId(warehouseId);
        o.setReceiverAddress(receiverAddress);
        o.setStatus(status);
        o.setOperator("系统管理员");
        o.setRemark(remark);
        return o;
    }
}
