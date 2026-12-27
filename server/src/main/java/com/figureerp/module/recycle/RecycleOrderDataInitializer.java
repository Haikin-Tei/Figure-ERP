package com.figureerp.module.recycle;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.figureerp.module.customer.entity.KeyCustomer;
import com.figureerp.module.customer.mapper.KeyCustomerMapper;
import com.figureerp.module.product.entity.FigureProduct;
import com.figureerp.module.product.mapper.FigureProductMapper;
import com.figureerp.module.recycle.constant.RecycleItemCondition;
import com.figureerp.module.recycle.constant.RecycleStatus;
import com.figureerp.module.recycle.entity.RecycleOrder;
import com.figureerp.module.recycle.mapper.RecycleOrderMapper;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 首次启动时写入 5 条回收单演示数据（覆盖待收货 / 待验货 / 已收购 / 已退回 / 已取消）。
 * <p>
 * {@code @Order(75)}：排在大客户初始化（{@code @Order(70)}）之后，
 * 这样能按姓名把演示单挂到客户档案上（customer_id）；档案不存在时也能建单（散客）。
 * <p>
 * 只在回收单表为空时执行，之后页面上的新增 / 编辑 / 流转都直接写库，重启不会还原。
 * 单号按各自的建单日期拼 {@code RC + yyyyMMdd + 4 位}，不同日期互不重复。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@Order(75)
@ConditionalOnProperty(name = "app.init-recycle-order.enabled", havingValue = "true", matchIfMissing = true)
public class RecycleOrderDataInitializer implements ApplicationRunner {

    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final RecycleOrderMapper recycleMapper;
    private final KeyCustomerMapper customerMapper;
    private final FigureProductMapper productMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        try {
            Long count = recycleMapper.selectCount(null);
            if (count != null && count > 0) {
                log.info("回收单已有 {} 条记录，跳过初始化", count);
                return;
            }

            // 客户档案按姓名建索引，用于挂 customer_id；表为空或没有演示客户时按散客处理
            Map<String, KeyCustomer> customers = customerMapper.selectList(null).stream()
                    .collect(Collectors.toMap(KeyCustomer::getName, Function.identity(), (a, b) -> a));

            // 从启用的演示商品里各取一张已上传图片，给演示回收单配展示图；没有则留空
            List<String> demoImages = new ArrayList<>();
            for (FigureProduct product : productMapper.selectList(Wrappers.<FigureProduct>lambdaQuery()
                    .eq(FigureProduct::getStatus, 1)
                    .orderByAsc(FigureProduct::getId))) {
                if (demoImages.size() >= 5) {
                    break;
                }
                String image = firstUploadImage(product.getImages());
                if (image != null && !demoImages.contains(image)) {
                    demoImages.add(image);
                }
            }
            LocalDateTime now = LocalDateTime.now().withNano(0);

            // 1) 待收货：客户已同意寄回，还没填快递单号
            RecycleOrder pending = base(1, now.minusDays(2), "沈亦舟", customers,
                    "初音未来 1/7 手办 日版初版（带特典）", RecycleItemCondition.MISB, 1,
                    "650.00", "600.00", null, null, "客户微信确认寄回，等快递单号（演示数据）",
                    RecycleStatus.PENDING);
            pending.setImageUrl(imageAt(demoImages, 0));
            recycleMapper.insert(pending);

            // 2) 待验货：货已到工作室，等验货
            RecycleOrder received = base(2, now.minusDays(1), "苏晚棠", customers,
                    "Saber 阿尔托莉雅 1/7 手办 初版", RecycleItemCondition.OPENED, 1,
                    "800.00", "750.00", "顺丰速运", "SF1234567890", "客户说仅开盒检查过（演示数据）",
                    RecycleStatus.RECEIVED);
            received.setReceivedTime(now.minusHours(3));
            received.setImageUrl(imageAt(demoImages, 1));
            recycleMapper.insert(received);

            // 3) 已收购：验货通过并已打款
            RecycleOrder purchased = base(3, now.minusDays(5), "陆星野", customers,
                    "高达 MG 1/100 自由高达 2.0", RecycleItemCondition.DISPLAYED, 2,
                    "900.00", "850.00", "圆通速递", "YT1234567890", "两件均已验货，盒说齐（演示数据）",
                    RecycleStatus.PURCHASED);
            purchased.setPayAmount(new BigDecimal("860.00"));
            purchased.setReceivedTime(now.minusDays(4));
            purchased.setPurchasedTime(now.minusDays(3));
            purchased.setPayTime(now.minusDays(3));
            purchased.setImageUrl(imageAt(demoImages, 2));
            recycleMapper.insert(purchased);

            // 4) 已退回：验货未达收购标准
            RecycleOrder rejected = base(4, now.minusDays(6), "温以宁", customers,
                    "绫波丽 景品手办", RecycleItemCondition.DAMAGED, 1,
                    "220.00", "80.00", "中通快递", "ZT1234567890", "客户寄来时未加固（演示数据）",
                    RecycleStatus.REJECTED);
            rejected.setReceivedTime(now.minusDays(5));
            rejected.setRejectReason("盒体严重压损、配件缺失，未达收购标准，已寄回客户");
            rejected.setImageUrl(imageAt(demoImages, 3));
            recycleMapper.insert(rejected);

            // 5) 已取消：建单后客户反悔，可删除的样本
            RecycleOrder cancelled = base(5, now.minusDays(8), "江砚", customers,
                    "明日香 粘土人 再版", RecycleItemCondition.MISB, 1,
                    "300.00", "260.00", null, null, "客户临时决定不卖了（演示数据）",
                    RecycleStatus.CANCELLED);
            cancelled.setImageUrl(imageAt(demoImages, 4));
            recycleMapper.insert(cancelled);

            log.warn("已生成 5 条回收单演示数据（覆盖待收货 / 待验货 / 已收购 / 已退回 / 已取消）");
        } catch (Exception e) {
            // 表没建时不影响应用启动，只提示怎么处理
            log.error("初始化回收单演示数据失败，请确认已执行 db/schema.sql 建表: {}", e.getMessage());
        }
    }

    /** 组装一条演示回收单（不含主键），并按状态写常规字段 */
    private RecycleOrder base(int seq, LocalDateTime createTime, String customerName,
                              Map<String, KeyCustomer> customers,
                              String itemName, String condition, int quantity,
                              String expectedAmount, String offerAmount,
                              String expressCompany, String trackingNo,
                              String remark, String status) {
        RecycleOrder o = new RecycleOrder();
        o.setRecycleNo("RC" + createTime.format(NO_DATE) + String.format("%04d", seq));
        KeyCustomer customer = customers.get(customerName);
        if (customer != null) {
            o.setCustomerId(customer.getId());
            o.setCustomerPhone(customer.getPhone());
        }
        o.setCustomerName(customerName);
        o.setItemName(itemName);
        o.setItemCondition(condition);
        o.setQuantity(quantity);
        o.setExpectedAmount(new BigDecimal(expectedAmount));
        o.setOfferAmount(new BigDecimal(offerAmount));
        o.setExpressCompany(expressCompany);
        o.setTrackingNo(trackingNo);
        o.setRemark(remark);
        o.setStatus(status);
        o.setOperator("系统管理员");
        o.setCreateTime(createTime);
        return o;
    }

    /** 取商品 images 中首个已上传图片（/uploads/...），没有则返回 null */
    private static String firstUploadImage(String images) {
        if (images == null || images.isBlank()) {
            return null;
        }
        for (String url : images.split(",")) {
            String value = url == null ? null : url.trim();
            if (value != null && value.startsWith("/uploads/")) {
                return value;
            }
        }
        return null;
    }

    /** 演示图按序号取（不足时循环，空列表返回 null） */
    private static String imageAt(List<String> images, int index) {
        if (images == null || images.isEmpty()) {
            return null;
        }
        return images.get(index % images.size());
    }
}
