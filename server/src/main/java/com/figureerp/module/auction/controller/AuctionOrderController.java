package com.figureerp.module.auction.controller;

import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.Result;
import com.figureerp.module.auction.dto.AuctionOrderQuery;
import com.figureerp.module.auction.dto.AuctionOrderSaveRequest;
import com.figureerp.module.auction.dto.AuctionOrderStatusRequest;
import com.figureerp.module.auction.service.AuctionOrderService;
import com.figureerp.module.auction.vo.AuctionOrderVO;
import com.figureerp.module.auction.vo.AuctionSummaryVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 拍卖订单接口（订单管理 → 拍卖订单 / 新增拍卖订单）。
 * <p>
 * 直播间一口价成交的拍品订单：拍品可为二手（记成色）或全新；状态沿用销售订单
 * P 待发货 → S 已发货 → D 已完成，P / S 可取消成 X。
 * <p>
 * 查询对所有登录用户开放；新增 / 编辑 / 状态流转 / 删除只给销售岗与主管级及以上，
 * 权限校验在 {@link AuctionOrderService} 内部完成。
 */
@Tag(name = "拍卖订单", description = "直播间一口价拍品订单：拍品 / 二手成色 / 买家 / 成交金额 / 状态流转")
@RestController
@RequestMapping("/api/auction-orders")
@RequiredArgsConstructor
public class AuctionOrderController {

    private final AuctionOrderService auctionOrderService;

    @Operation(summary = "分页查询拍卖订单",
            description = "支持单号 / 拍品 / 买家 / 电话 / 直播场次模糊，按状态 / 是否二手 / 拍卖日期区间过滤，拍卖时间倒序")
    @GetMapping("/page")
    public Result<PageResult<AuctionOrderVO>> page(@Valid AuctionOrderQuery query) {
        return Result.success(auctionOrderService.page(query));
    }

    @Operation(summary = "拍卖订单统计", description = "总数 / 待发货 / 已完成单数 / 累计成交额（排除已取消）")
    @GetMapping("/summary")
    public Result<AuctionSummaryVO> summary() {
        return Result.success(auctionOrderService.summary());
    }

    @Operation(summary = "拍卖订单字典", description = "拍卖单状态（沿用销售订单）、拍品成色，供前端下拉使用")
    @GetMapping("/dicts")
    public Result<Map<String, Object>> dicts() {
        return Result.success(auctionOrderService.dicts());
    }

    @Operation(summary = "拍卖订单详情")
    @GetMapping("/{id}")
    public Result<AuctionOrderVO> detail(@PathVariable Long id) {
        return Result.success(auctionOrderService.detail(id));
    }

    @Operation(summary = "新增拍卖订单",
            description = "单号留空自动生成（AU + yyyyMMdd + 4 位）；成交金额 = 一口价 × 件数；初始状态「待发货」")
    @PostMapping
    public Result<Long> create(@Valid @RequestBody AuctionOrderSaveRequest req) {
        return Result.success("新增成功", auctionOrderService.create(req));
    }

    @Operation(summary = "编辑拍卖订单", description = "仅「待发货」可编辑；单号保留原值")
    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody AuctionOrderSaveRequest req) {
        auctionOrderService.update(id, req);
        return Result.success("保存成功", null);
    }

    @Operation(summary = "拍卖订单状态流转",
            description = "发货 P→S、完成 S→D、取消 P/S→X；单向不可回退，备注会追加留痕")
    @PutMapping("/{id}/status")
    public Result<Void> changeStatus(@PathVariable Long id, @Valid @RequestBody AuctionOrderStatusRequest req) {
        auctionOrderService.changeStatus(id, req);
        return Result.success("状态已更新", null);
    }

    @Operation(summary = "删除拍卖订单", description = "仅「待发货」与「已取消」可删；逻辑删除")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        auctionOrderService.delete(id);
        return Result.success("删除成功", null);
    }
}
