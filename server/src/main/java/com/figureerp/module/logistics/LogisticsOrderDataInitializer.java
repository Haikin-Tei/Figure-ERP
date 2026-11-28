package com.figureerp.module.logistics;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.figureerp.module.logistics.constant.LogisticsOrderStatus;
import com.figureerp.module.logistics.entity.LogisticsOrder;
import com.figureerp.module.logistics.entity.LogisticsOrderItem;
import com.figureerp.module.logistics.mapper.LogisticsOrderItemMapper;
import com.figureerp.module.logistics.mapper.LogisticsOrderMapper;
import com.figureerp.module.product.entity.FigureProduct;
import com.figureerp.module.product.mapper.FigureProductMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 首次启动时生成 4 条物流单演示数据（已创建 / 运输中 / 已到达 / 已取消各一条）。
 * <p>
 * 只在物流单表为空时执行，之后页面上的增删改都直接写库，重启不会还原 ——
 * 与价格、仓库、商品等模块的初始化器保持同一套约定。
 * <p>
 * 演示单的商品取自商品档案里前 4 个启用商品；商品表为空时直接跳过，
 * 不为了凑数据去创建商品（那是商品初始化器的事）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.init-logistics-order.enabled", havingValue = "true", matchIfMissing = true)
public class LogisticsOrderDataInitializer implements ApplicationRunner {

    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final LogisticsOrderMapper orderMapper;
    private final LogisticsOrderItemMapper itemMapper;
    private final FigureProductMapper productMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        Long count = orderMapper.selectCount(null);
        if (count != null && count > 0) {
            log.info("物流单已有 {} 条记录，跳过初始化", count);
            return;
        }

        List<FigureProduct> products = productMapper.selectList(Wrappers.<FigureProduct>lambdaQuery()
                .eq(FigureProduct::getStatus, 1)
                .orderByAsc(FigureProduct::getId)
                .last("LIMIT 4"));
        if (products.isEmpty()) {
            log.info("商品档案为空，跳过物流单初始化");
            return;
        }

        LocalDateTime now = LocalDateTime.now().withNano(0);
        int seq = 1;

        // 1) 已创建：刚录单，还没交给快递
        createDemo(LogisticsOrderStatus.CREATED, "SF", null,
                "广东省", "深圳市", "南山区", "科技园南路 8 号 3 栋 1201",
                "林晓", "13800001111", new BigDecimal("18.00"),
                now.minusHours(2), null, null,
                "客户备注：周末送到即可", products, new int[][]{{0, 2}}, seq++);

        // 2) 运输中：已揽收，两张手办
        createDemo(LogisticsOrderStatus.IN_TRANSIT, "JD", "JD" + LocalDate.now().format(NO_DATE) + "8891",
                "北京市", "北京市", "朝阳区", "建国路 88 号 SOHO 现代城 B 座 1503",
                "王磊", "13900002222", new BigDecimal("22.00"),
                now.minusDays(2), now.minusDays(1).withHour(14).withMinute(20), null,
                null, products, new int[][]{{0, 1}, {1, 2}}, seq++);

        // 3) 已到达：完整走完 创建 → 运输 → 到达
        createDemo(LogisticsOrderStatus.ARRIVED, "ZTO", "ZTO7734" + LocalDate.now().format(NO_DATE),
                "浙江省", "杭州市", "西湖区", "文三路 259 号昌地火炬大厦 2 号楼 601",
                "陈悦", "13700003333", new BigDecimal("12.00"),
                now.minusDays(5), now.minusDays(4).withHour(10).withMinute(5),
                now.minusDays(1).withHour(16).withMinute(40),
                null, products, new int[][]{{2, 1}}, seq++);

        // 4) 已取消：客户临时改地址，留一条取消原因
        createDemo(LogisticsOrderStatus.CANCELLED, "YTO", null,
                "四川省", "成都市", "武侯区", "天府大道北段 1700 号环球中心 E2 区",
                "赵敏", "13600004444", null,
                now.minusDays(3), null, null,
                "客户临时改地址，原单取消重开", products, new int[][]{{3 % products.size(), 1}}, seq);

        log.info("物流单初始化完成：4 条演示单（已创建 / 运输中 / 已到达 / 已取消）");
    }

    /**
     * 写一条演示单 + 明细。
     * <p>
     * 时间字段按传入值落库：MyBatis-Plus 的 strictInsertFill 只在字段为 null 时填充，
     * 这里手动给了 createTime，不会被自动填充覆盖，所以演示单能呈现「几天前创建」的真实感。
     *
     * @param specs 明细规格：每项 [商品下标, 件数]
     */
    private void createDemo(String status, String supplierCode, String waybillNo,
                            String destProvince, String destCity, String destDistrict, String destAddress,
                            String receiverName, String receiverPhone, BigDecimal freight,
                            LocalDateTime createTime, LocalDateTime shipTime, LocalDateTime arriveTime,
                            String remark, List<FigureProduct> products, int[][] specs, int seq) {
        LogisticsOrder order = new LogisticsOrder();
        order.setOrderNo("LO" + LocalDate.now().format(NO_DATE) + String.format("%04d", seq));
        order.setSupplierCode(supplierCode);
        order.setWaybillNo(waybillNo);
        order.setStatus(status);
        order.setOriginProvince("上海市");
        order.setOriginCity("上海市");
        order.setOriginDistrict("浦东新区");
        order.setDestProvince(destProvince);
        order.setDestCity(destCity);
        order.setDestDistrict(destDistrict);
        order.setDestAddress(destAddress);
        order.setReceiverName(receiverName);
        order.setReceiverPhone(receiverPhone);
        order.setFreightAmount(freight);
        order.setShipTime(shipTime);
        order.setArriveTime(arriveTime);
        order.setOperator("物流专员");
        order.setRemark(remark);
        order.setCreateTime(createTime);

        List<LogisticsOrderItem> items = new ArrayList<>(specs.length);
        int totalQuantity = 0;
        int totalWeight = 0;
        for (int i = 0; i < specs.length; i++) {
            FigureProduct product = products.get(Math.floorMod(specs[i][0], products.size()));
            int quantity = specs[i][1];
            int unitWeight = product.getWeightWithBox() == null ? 0 : product.getWeightWithBox();

            LogisticsOrderItem item = new LogisticsOrderItem();
            item.setProductId(product.getId());
            item.setProductName(product.getName());
            item.setProductCode(product.getCode());
            item.setQuantity(quantity);
            item.setUnitWeight(unitWeight);
            item.setSortNo(i);
            items.add(item);

            totalQuantity += quantity;
            totalWeight += quantity * unitWeight;
        }
        order.setTotalQuantity(totalQuantity);
        order.setTotalWeight(totalWeight);

        orderMapper.insert(order);
        for (LogisticsOrderItem item : items) {
            item.setLogisticsId(order.getId());
            itemMapper.insert(item);
        }
    }
}
