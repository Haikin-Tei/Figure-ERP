package com.figureerp.module.product;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.figureerp.module.product.entity.FigureProduct;
import com.figureerp.module.product.mapper.FigureProductMapper;
import com.figureerp.module.product.service.SkuCodeGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 启动时为「没有 SKU 的历史商品」补编码。
 * <p>
 * 背景：SKU 早期是选填项，库里存在 {@code code IS NULL} 的商品，页面上编辑时是空的。
 * v2.16 起 SKU 改为系统唯一标识，新增自动生成，老数据在这里一次性补齐。
 * <p>
 * 与 {@link ProductDataInitializer} 的区别：那个受 {@code app.init-product.enabled} 开关控制
 * （只在表为空时灌演示数据），补齐 SKU 是数据修复，不应该被这个开关关掉，所以独立成类。
 * 幂等：没有空编码的商品时什么都不做，每次启动都可以安全跑。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@Order(29)
public class ProductSkuBackfillRunner implements ApplicationRunner {

    private final FigureProductMapper productMapper;
    private final SkuCodeGenerator skuCodeGenerator;

    @Override
    public void run(ApplicationArguments args) {
        try {
            List<FigureProduct> missing = productMapper.selectList(
                    Wrappers.<FigureProduct>lambdaQuery()
                            .select(FigureProduct::getId, FigureProduct::getName)
                            .and(w -> w.isNull(FigureProduct::getCode).or().eq(FigureProduct::getCode, "")));
            if (missing.isEmpty()) {
                return;
            }
            int fixed = 0;
            for (FigureProduct p : missing) {
                // 必须走 LambdaUpdateWrapper：实体上 manufacturerId / brand / workId 是 ALWAYS 策略，
                // 拿空实体 updateById 会把这三列一起清成 NULL
                productMapper.update(null,
                        Wrappers.<FigureProduct>lambdaUpdate()
                                .eq(FigureProduct::getId, p.getId())
                                .set(FigureProduct::getCode, skuCodeGenerator.next()));
                fixed++;
            }
            log.info("历史商品补齐 SKU：{} 条", fixed);
        } catch (Exception e) {
            // 表还没建 / 数据库暂不可用时不要让整个应用起不来，下次启动会再试
            log.warn("历史商品 SKU 补齐失败（不影响启动）：{}", e.getMessage());
        }
    }
}
