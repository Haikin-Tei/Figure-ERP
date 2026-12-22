package com.figureerp.module.order;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.figureerp.module.order.constant.SalesChannel;
import com.figureerp.module.order.constant.SalesOrderStatus;
import com.figureerp.module.order.entity.SalesOrder;
import com.figureerp.module.order.entity.SalesOrderItem;
import com.figureerp.module.order.mapper.SalesOrderItemMapper;
import com.figureerp.module.order.mapper.SalesOrderMapper;
import com.figureerp.module.product.entity.FigureProduct;
import com.figureerp.module.product.mapper.FigureProductMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 首次启动时生成 6 条订单演示数据（覆盖各销售渠道与各状态）。
 * <p>
 * 只在订单表为空时执行，之后页面上的增删改都直接写库，重启不会还原 ——
 * 与物流单、商品、仓库等模块的初始化器保持同一套约定。
 * <p>
 * 演示单的商品取自商品档案里前 4 个启用商品；商品表为空时直接跳过，
 * 不为凑数据去创建商品（那是商品初始化器的事）。
 * <p>
 * {@code @Order(62)}：大客户初始化器（{@link com.figureerp.module.customer.KeyCustomerDataInitializer}，
 * {@code @Order(70)}）要按手机号把这批演示订单挂到客户档案上，必须排在它前面。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@Order(62)
@ConditionalOnProperty(name = "app.init-sales-order.enabled", havingValue = "true", matchIfMissing = true)
public class SalesOrderDataInitializer implements ApplicationRunner {

    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    /** 演示单价（元），按商品下标取；商品档案本身不带售价 */
    private static final BigDecimal[] PRICES = {
            new BigDecimal("699.00"),
            new BigDecimal("529.00"),
            new BigDecimal("899.00"),
            new BigDecimal("359.00")
    };

    private final SalesOrderMapper orderMapper;
    private final SalesOrderItemMapper itemMapper;
    private final FigureProductMapper productMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        Long count = orderMapper.selectCount(null);
        if (count != null && count > 0) {
            log.info("订单已有 {} 条记录，跳过初始化", count);
            return;
        }

        List<FigureProduct> products = productMapper.selectList(Wrappers.<FigureProduct>lambdaQuery()
                .eq(FigureProduct::getStatus, 1)
                .orderByAsc(FigureProduct::getId)
                .last("LIMIT 4"));
        if (products.isEmpty()) {
            log.info("商品档案为空，跳过订单演示数据初始化");
            return;
        }

        // 渠道 / 客户 / 电话 / 地址 / 几天前下单 / 状态 / 运费 / 优惠 / 商品下标 / 件数
        seed(products, SalesChannel.PDD, "小林", "13800138001", "浙江省 杭州市 西湖区 文三路 90 号",
                0, SalesOrderStatus.PENDING, "8.00", "0.00", new int[]{0}, new int[]{1});
        seed(products, SalesChannel.DOUYIN, "直播间-阿哲", "13900139002", "江苏省 南京市 鼓楼区 中山北路 12 号",
                1, SalesOrderStatus.PENDING, "0.00", "50.00", new int[]{1}, new int[]{2});
        seed(products, SalesChannel.MINIAPP, "微信用户_8521", "13700137003", "上海市 浦东新区 张江路 88 号",
                3, SalesOrderStatus.SHIPPED, "0.00", "0.00", new int[]{2}, new int[]{1});
        seed(products, SalesChannel.TAOBAO, "tb_ymm", "13600136004", "广东省 深圳市 南山区 科技园南路 5 号",
                6, SalesOrderStatus.FINISHED, "12.00", "30.00", new int[]{0, 3}, new int[]{1, 1});
        seed(products, SalesChannel.XHS, "小红书-图图", "13500135005", "四川省 成都市 武侯区 天府大道 666 号",
                9, SalesOrderStatus.FINISHED, "0.00", "0.00", new int[]{1}, new int[]{1});
        seed(products, SalesChannel.OFFLINE, "展会现场-张先生", "13400134006", "上海市 国家会展中心 现场自提",
                12, SalesOrderStatus.CANCELLED, "0.00", "0.00", new int[]{2}, new int[]{1});

        log.info("已生成 6 条订单演示数据（覆盖拼多多 / 抖音直播 / 小程序 / 淘宝 / 小红书 / 线下）");
    }

    private void seed(List<FigureProduct> products, String channel, String customer, String phone, String address,
                      int daysAgo, String status, String freight, String discount,
                      int[] productIndexes, int[] quantities) {
        LocalDateTime orderTime = LocalDateTime.now().minusDays(daysAgo).withNano(0);

        SalesOrder order = new SalesOrder();
        order.setOrderNo("SO" + orderTime.format(NO_DATE) + String.format("%04d", daysAgo + 1));
        order.setChannel(channel);
        order.setStatus(status);
        order.setCustomerName(customer);
        order.setCustomerPhone(phone);
        order.setReceiverAddress(address);
        order.setOrderTime(orderTime);
        order.setFreightAmount(new BigDecimal(freight));
        order.setDiscountAmount(new BigDecimal(discount));
        order.setOperator("系统管理员");
        order.setRemark("演示数据，可直接编辑或删除");
        // 先插主表拿到自增 id，明细才有 order_id 可挂
        orderMapper.insert(order);

        BigDecimal itemAmount = BigDecimal.ZERO;
        int totalQty = 0;
        for (int i = 0; i < productIndexes.length; i++) {
            FigureProduct product = products.get(productIndexes[i] % products.size());
            BigDecimal price = PRICES[productIndexes[i] % PRICES.length];
            int qty = quantities[i];

            itemMapper.insert(buildItem(order.getId(), product, price, qty));
            itemAmount = itemAmount.add(price.multiply(BigDecimal.valueOf(qty)));
            totalQty += qty;
        }

        BigDecimal pay = itemAmount.add(new BigDecimal(freight)).subtract(new BigDecimal(discount));
        if (pay.signum() < 0) {
            pay = BigDecimal.ZERO;
        }
        order.setTotalQuantity(totalQty);
        order.setItemAmount(itemAmount.setScale(2, RoundingMode.HALF_UP));
        order.setPayAmount(pay.setScale(2, RoundingMode.HALF_UP));
        if (SalesOrderStatus.SHIPPED.equals(status) || SalesOrderStatus.FINISHED.equals(status)) {
            order.setShipTime(orderTime.plusHours(6));
        }
        if (SalesOrderStatus.FINISHED.equals(status)) {
            order.setFinishTime(orderTime.plusDays(2));
        }
        orderMapper.updateById(order);
    }

    private SalesOrderItem buildItem(Long orderId, FigureProduct product, BigDecimal price, int qty) {
        SalesOrderItem item = new SalesOrderItem();
        item.setOrderId(orderId);
        item.setProductId(product.getId());
        item.setProductName(product.getName());
        item.setProductCode(product.getCode());
        item.setUnitPrice(price);
        item.setQuantity(qty);
        item.setAmount(price.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP));
        return item;
    }
}
