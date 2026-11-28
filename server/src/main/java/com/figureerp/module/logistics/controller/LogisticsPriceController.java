package com.figureerp.module.logistics.controller;

import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.Result;
import com.figureerp.module.logistics.dto.LogisticsPriceQuery;
import com.figureerp.module.logistics.dto.QuoteQuery;
import com.figureerp.module.logistics.service.LogisticsPriceService;
import com.figureerp.module.logistics.vo.LogisticsPriceVO;
import com.figureerp.module.logistics.vo.QuoteResultVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 物流价格查询接口：列表 / 详情 / 运费报价 / 字典。
 * <p>
 * <b>本控制器不再提供任何写接口。</b>价格改动一律走
 * {@link LogisticsPriceChangeController} 的变更单，审批通过才落库 ——
 * 只要还留着「直接改价」的口子，审批流就是摆设。
 * <p>
 * 查询沿用「任意登录用户可看」：价格是公共信息，销售报价、客服核对都要用；
 * 真正需要收紧的是「物流价格维护」页面的入口与变更单接口，不是这里。
 */
@Tag(name = "物流价格查询", description = "物流价格列表、详情、运费比价、字典（写操作见变更单接口）")
@RestController
@RequestMapping("/api/logistics")
@RequiredArgsConstructor
public class LogisticsPriceController {

    private final LogisticsPriceService logisticsPriceService;

    @Operation(summary = "分页查询物流价格",
            description = "返回结果里 pendingChangeNo 不为空表示这条价格的改动还在等审批（此时状态会被临时置为停用）")
    @GetMapping("/prices")
    public Result<PageResult<LogisticsPriceVO>> page(@Valid LogisticsPriceQuery query) {
        return Result.success(logisticsPriceService.page(query));
    }

    @Operation(summary = "价格详情")
    @GetMapping("/prices/{id}")
    public Result<LogisticsPriceVO> detail(@PathVariable Long id) {
        return Result.success(logisticsPriceService.detail(id));
    }

    @Operation(summary = "运费报价查询", description = "给定出发地、目的地和重量，返回各供应商价格对比（按总价升序）")
    @GetMapping("/quote")
    public Result<QuoteResultVO> quote(@Valid QuoteQuery query) {
        return Result.success(logisticsPriceService.quote(query));
    }

    @Operation(summary = "物流字典", description = "供应商、省份（含城市与运费区域）、已配置的出发地，供前端下拉使用")
    @GetMapping("/dicts")
    public Result<Map<String, Object>> dicts() {
        return Result.success(logisticsPriceService.dicts());
    }
}
