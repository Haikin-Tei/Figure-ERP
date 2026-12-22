package com.figureerp.module.prepaid.controller;

import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.Result;
import com.figureerp.module.prepaid.dto.PrepaidAfterSaleQuery;
import com.figureerp.module.prepaid.dto.PrepaidFlowRequest;
import com.figureerp.module.prepaid.dto.PrepaidRefundRequest;
import com.figureerp.module.prepaid.service.PrepaidAfterSaleService;
import com.figureerp.module.prepaid.vo.PrepaidAfterSaleSummaryVO;
import com.figureerp.module.prepaid.vo.PrepaidCardFlowVO;
import com.figureerp.module.prepaid.vo.PrepaidOrderVO;
import com.figureerp.module.prepaid.vo.PrepaidRefundPreviewVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 储值卡售后接口（储值卡充值 → 储值卡售后）。
 * <p>
 * 退卡口径：未消费全额退实付；已消费按折扣比例退（剩余余额 × 实付/到账）；
 * 消费的退货把消费金额回退卡内后按净消费重新计算。
 * 查询对所有登录用户开放；消费登记 / 退货回退 / 退卡限销售岗或主管级及以上。
 */
@Tag(name = "储值卡售后", description = "储值卡消费登记 / 退货回退 / 退卡试算与结算 / 流水")
@RestController
@RequestMapping("/api/prepaid/aftersale")
@RequiredArgsConstructor
public class PrepaidAfterSaleController {

    private final PrepaidAfterSaleService afterSaleService;

    @Operation(summary = "分页查询售后卡列表",
            description = "只列未作废的卡（A生效中 E已过期 L长期有效 R已退卡）；按关键字、显示状态、消费情况（UNUSED未消费 / USED已消费）过滤")
    @GetMapping("/page")
    public Result<PageResult<PrepaidOrderVO>> page(@Valid PrepaidAfterSaleQuery query) {
        return Result.success(afterSaleService.page(query));
    }

    @Operation(summary = "售后统计",
            description = "售后卡总数 / 未消费待退（全额退）/ 已消费待退（按比例退）/ 已退卡 / 累计退卡金额")
    @GetMapping("/summary")
    public Result<PrepaidAfterSaleSummaryVO> summary() {
        return Result.success(afterSaleService.summary());
    }

    @Operation(summary = "退卡试算", description = "按当前消费与退货回退数据算出退卡方式、应退金额与计算过程（不落库）")
    @GetMapping("/{id}/refund-preview")
    public Result<PrepaidRefundPreviewVO> refundPreview(@PathVariable Long id) {
        return Result.success(afterSaleService.refundPreview(id));
    }

    @Operation(summary = "售后流水", description = "该卡的消费扣款 / 退货回退 / 退卡结算流水，按业务时间倒序")
    @GetMapping("/{id}/flows")
    public Result<List<PrepaidCardFlowVO>> flows(@PathVariable Long id) {
        return Result.success(afterSaleService.flows(id));
    }

    @Operation(summary = "登记消费",
            description = "销售岗或主管级及以上；按面额从余额扣减（含赠送部分），金额不能超过当前余额；生效可用卡才能登记")
    @PostMapping("/{id}/consume")
    public Result<Void> consume(@PathVariable Long id, @Valid @RequestBody PrepaidFlowRequest req) {
        afterSaleService.consume(id, req);
        return Result.success("消费已登记", null);
    }

    @Operation(summary = "登记退货回退",
            description = "销售岗或主管级及以上；消费的订单发生退货时把消费金额退回卡内，金额不能超过已消费未回退金额")
    @PostMapping("/{id}/rollback")
    public Result<Void> rollback(@PathVariable Long id, @Valid @RequestBody PrepaidFlowRequest req) {
        afterSaleService.rollback(id, req);
        return Result.success("退货回退已登记", null);
    }

    @Operation(summary = "办理退卡",
            description = "销售岗或主管级及以上；未消费全额退实付，已消费按折扣比例退（剩余余额 × 实付/到账）；退卡后 status = R 不可撤销")
    @PostMapping("/{id}/refund")
    public Result<Void> refund(@PathVariable Long id,
                               @Valid @RequestBody(required = false) PrepaidRefundRequest req) {
        afterSaleService.refund(id, req);
        return Result.success("退卡成功", null);
    }
}
