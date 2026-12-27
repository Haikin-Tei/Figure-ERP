package com.figureerp.module.auction;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.figureerp.module.auction.constant.AuctionItemCondition;
import com.figureerp.module.auction.entity.AuctionOrder;
import com.figureerp.module.auction.mapper.AuctionOrderMapper;
import com.figureerp.module.customer.entity.KeyCustomer;
import com.figureerp.module.customer.mapper.KeyCustomerMapper;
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
 * 首次启动时写入 4 条拍卖订单演示数据（覆盖待发货 / 已发货 / 已完成 / 已取消，
 * 含二手 / 全新与多选产品状态：待发货那条选了两种状态，全新那条选了「全新未拆」）。
 * 待发货那条如有商品图片会带上展示图（没有则留空，后续可手动上传）。
 * <p>
 * {@code @Order(85)}：排在大客户初始化（{@code @Order(70)}）之后，
 * 按姓名把演示单挂到客户档案上（customer_id）；档案不存在时按散客处理。
 * 只在表为空时执行；表没建时只记日志，不影响应用启动。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@Order(85)
@ConditionalOnProperty(name = "app.init-auction-order.enabled", havingValue = "true", matchIfMissing = true)
public class AuctionOrderDataInitializer implements ApplicationRunner {

    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final AuctionOrderMapper auctionOrderMapper;
    private final KeyCustomerMapper customerMapper;
    private final WarehouseMapper warehouseMapper;
    private final FigureProductMapper productMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        try {
            Long count = auctionOrderMapper.selectCount(null);
            if (count != null && count > 0) {
                log.info("拍卖订单已有 {} 条记录，跳过初始化", count);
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

            // 1) 待发货：二手 · 多选产品状态（已拆未摆 + 有损 / 缺件），直播间拍下一口价成交
            AuctionOrder pending = base(1, now.minusHours(2), "抖音直播 · 12月20日晚场（演示）",
                    "初音未来 雪未来 1/7 手办", productId,
                    true, AuctionItemCondition.OPENED + "," + AuctionItemCondition.DAMAGED, "680.00", 1,
                    "沈亦舟", customers, warehouseId,
                    "上海市 浦东新区 张江路 88 号",
                    "演示数据 · 二手拍品，盒说齐，直播间已展示", "系统管理员");
            pending.setImageUrl(firstProductImage(products));
            auctionOrderMapper.insert(pending);

            // 2) 已发货：二手 · 已摆无盒
            AuctionOrder shipped = base(2, now.minusDays(2), "抖音直播 · 12月18日晚场（演示）",
                    "明日方舟 阿米娅 1/7 手办", null,
                    true, AuctionItemCondition.DISPLAYED, "420.00", 1,
                    "苏晚棠", customers, warehouseId,
                    "浙江省 杭州市 西湖区 文三路 90 号",
                    "演示数据 · 已发出，快递单号待补", "系统管理员");
            shipped.setStatus("S");
            shipped.setShipTime(now.minusDays(1));
            auctionOrderMapper.insert(shipped);

            // 3) 已完成：全新拍品（关联商品档案；产品状态多选，全新也可选「全新未拆」）
            AuctionOrder finished = base(3, now.minusDays(6), "抖音直播 · 12月14日晚场（演示）",
                    "原神 雷电将军 1/7 手办", productId,
                    false, AuctionItemCondition.MISB, "899.00", 1,
                    "温以宁", customers, warehouseId,
                    "江苏省 南京市 鼓楼区 中山北路 12 号",
                    "演示数据 · 全新未拆封", "系统管理员");
            finished.setStatus("D");
            finished.setShipTime(now.minusDays(5));
            finished.setFinishTime(now.minusDays(3));
            auctionOrderMapper.insert(finished);

            // 4) 已取消：二手 · 有损缺件，拍下后未付款协商取消（可删除样本）
            AuctionOrder cancelled = base(4, now.minusDays(9), "抖音直播 · 12月11日晚场（演示）",
                    "EVA 明日香 景品手办", null,
                    true, AuctionItemCondition.DAMAGED, "120.00", 1,
                    "江砚", customers, warehouseId,
                    "四川省 成都市 武侯区 天府大道 666 号",
                    "演示数据 · 买家拍下后未付款，协商取消", "系统管理员");
            cancelled.setStatus("X");
            auctionOrderMapper.insert(cancelled);

            log.warn("已生成 4 条拍卖订单演示数据（覆盖待发货 / 已发货 / 已完成 / 已取消，含二手 / 全新与多选产品状态）");
        } catch (Exception e) {
            // 表没建时不影响应用启动，只提示怎么处理
            log.error("初始化拍卖订单演示数据失败，请确认已执行 server/db/schema.sql 建表: {}", e.getMessage());
        }
    }

    /** 组装一条演示拍卖单（不含主键），按状态写常规字段 */
    private AuctionOrder base(int seq, LocalDateTime auctionTime, String session,
                              String productName, Long productId,
                              boolean secondHand, String productStatus,
                              String price, int quantity,
                              String customerName, Map<String, KeyCustomer> customers,
                              Long warehouseId, String receiverAddress,
                              String remark, String operator) {
        AuctionOrder o = new AuctionOrder();
        o.setAuctionNo("AU" + auctionTime.format(NO_DATE) + String.format("%04d", seq));
        o.setAuctionSession(session);
        o.setAuctionTime(auctionTime);
        o.setProductId(productId);
        o.setProductName(productName);
        o.setSecondHand(secondHand);
        o.setProductStatus(productStatus);
        BigDecimal unitPrice = new BigDecimal(price);
        o.setPrice(unitPrice);
        o.setQuantity(quantity);
        o.setTotalAmount(unitPrice.multiply(BigDecimal.valueOf(quantity)));
        KeyCustomer customer = customers.get(customerName);
        if (customer != null) {
            o.setCustomerId(customer.getId());
            o.setCustomerPhone(customer.getPhone());
        }
        o.setCustomerName(customerName);
        o.setWarehouseId(warehouseId);
        o.setReceiverAddress(receiverAddress);
        o.setStatus("P");
        o.setOperator(operator);
        o.setRemark(remark);
        return o;
    }

    /** 取首个演示商品的第一张已上传图片（/uploads/...），没有则返回 null */
    private static String firstProductImage(List<FigureProduct> products) {
        if (products == null || products.isEmpty() || products.get(0).getImages() == null) {
            return null;
        }
        for (String url : products.get(0).getImages().split(",")) {
            String value = url == null ? null : url.trim();
            if (value != null && value.startsWith("/uploads/")) {
                return value;
            }
        }
        return null;
    }
}
