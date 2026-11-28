package com.figureerp.module.product.service;

import com.figureerp.module.product.mapper.FigureProductMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 商品 SKU 编码生成器：{@code FP} + 6 位流水号，如 {@code FP000001}。
 * <p>
 * 规则说明：
 * <ul>
 *   <li>取号基于库内已用的最大号 +1，<b>包含逻辑删除的商品</b>（{@code uk_code} 是物理唯一索引）；</li>
 *   <li>超过 6 位（100 万条）后自然进位成 7 位，不会截断；</li>
 *   <li>手填的非 {@code FP+数字} 编码（如老数据里的 {@code GSC-001}）不参与取号，互不影响。</li>
 * </ul>
 * 并发下极小概率取到同一个号，由 {@code uk_code} 兜住（调用方插入失败时重取一次即可）。
 */
@Component
@RequiredArgsConstructor
public class SkuCodeGenerator {

    /** 编码前缀；改这里会影响后续所有新商品的 SKU，历史编码不受影响 */
    public static final String PREFIX = "FP";

    /** 流水号位数，不足左补 0 */
    private static final int PAD = 6;

    private final FigureProductMapper productMapper;

    /** 取下一个可用 SKU */
    public String next() {
        int seq = productMapper.maxCodeSeq(PREFIX, PREFIX.length()) + 1;
        return PREFIX + String.format("%0" + PAD + "d", seq);
    }
}
