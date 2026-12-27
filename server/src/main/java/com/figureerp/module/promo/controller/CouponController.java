package com.figureerp.module.promo.controller;

import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.Result;
import com.figureerp.module.promo.dto.CouponCreateRequest;
import com.figureerp.module.promo.dto.CouponIssueQuery;
import com.figureerp.module.promo.dto.CouponRedeemRequest;
import com.figureerp.module.promo.dto.CouponVoidRequest;
import com.figureerp.module.promo.service.CouponService;
import com.figureerp.module.promo.vo.CouponCreateResultVO;
import com.figureerp.module.promo.vo.CouponIssueSummaryVO;
import com.figureerp.module.promo.vo.CouponIssueVO;
import com.figureerp.module.promo.vo.CouponRedeemResultVO;
import com.figureerp.module.promo.vo.CustomerGroupVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 优惠管理接口（左侧菜单「优惠管理」→ 创建优惠券 / 优惠券列表）。
 * <p>
 * 权限口径（校验在 {@link CouponService} 内）：
 * <ul>
 *   <li>查询列表 / 详情 / 统计 / 客群 / 字典：所有登录用户；</li>
 *   <li>创建并发放、作废：主管级及以上；</li>
 *   <li>核销：销售岗或主管级及以上。</li>
 * </ul>
 */
@Tag(name = "优惠券", description = "优惠管理：满减券 / 折扣券的创建、按客户或客群发放、发放与核销记录、核销、作废")
@RestController
@RequestMapping("/api/promo")
@RequiredArgsConstructor
public class CouponController {

    private final CouponService couponService;

    @Operation(summary = "预设客群列表",
            description = "按大客户档案与有效销售订单实时圈定：全部维护中 / 未成交 / 有成交 / 近30天成交 / 沉睡 / 本月生日，含人数与示例客户")
    @GetMapping("/customer-groups")
    public Result<List<CustomerGroupVO>> customerGroups() {
        return Result.success(couponService.customerGroups());
    }

    @Operation(summary = "优惠券字典", description = "券类型 / 有效期类型 / 券状态 / 发放方式，供前端下拉使用")
    @GetMapping("/coupons/dicts")
    public Result<Map<String, Object>> dicts() {
        return Result.success(couponService.dicts());
    }

    @Operation(summary = "创建优惠券并发放",
            description = "主管级及以上；一次完成建规则 + 发放：满减券填门槛与减免金额，折扣券填折扣率与最高优惠；"
                    + "有效期支持固定时间或发放后 N 天；发放对象为指定客户或预设客群，每人可发多张；单次最多 500 张")
    @PostMapping("/coupons")
    public Result<CouponCreateResultVO> create(@Valid @RequestBody CouponCreateRequest req) {
        CouponCreateResultVO result = couponService.create(req);
        return Result.success("创建成功，已发放 " + result.getIssuedCount() + " 张优惠券", result);
    }

    @Operation(summary = "分页查询优惠券",
            description = "支持券码 / 券名称 / 客户姓名 / 手机号 / 核销订单号关键字，按券类型、展示状态（未使用/已核销/已过期/已作废）、"
                    + "发放方式、券规则 id 过滤；按发放时间倒序；列表不下发明文手机号")
    @GetMapping("/coupons/page")
    public Result<PageResult<CouponIssueVO>> page(@Valid CouponIssueQuery query) {
        return Result.success(couponService.page(query));
    }

    @Operation(summary = "优惠券统计",
            description = "发放总数 / 未使用 / 已核销 / 已过期 / 已作废 / 累计核销优惠金额")
    @GetMapping("/coupons/summary")
    public Result<CouponIssueSummaryVO> summary() {
        return Result.success(couponService.summary());
    }

    @Operation(summary = "优惠券详情", description = "返回完整客户手机号与全部发放 / 核销 / 作废信息")
    @GetMapping("/coupons/{id}")
    public Result<CouponIssueVO> detail(@PathVariable Long id) {
        return Result.success(couponService.detail(id));
    }

    @Operation(summary = "核销优惠券",
            description = "销售岗或主管级及以上；校验未使用、在有效期内、订单金额达到使用门槛；"
                    + "优惠金额由后端按券规则计算（满减券固定减免；折扣券按折扣率计算并受最高优惠封顶），记录订单号 / 金额 / 优惠 / 核销人")
    @PutMapping("/coupons/{id}/redeem")
    public Result<CouponRedeemResultVO> redeem(@PathVariable Long id,
                                               @Valid @RequestBody CouponRedeemRequest req) {
        CouponRedeemResultVO result = couponService.redeem(id, req);
        return Result.success("核销成功，本次优惠 ¥" + formatMoney(result.getDiscountAmount()), result);
    }

    @Operation(summary = "作废优惠券",
            description = "主管级及以上；仅未使用且未过期的券可作废，记录作废人 / 时间 / 原因")
    @PutMapping("/coupons/{id}/void")
    public Result<Void> voidIssue(@PathVariable Long id,
                                  @RequestBody(required = false) @Valid CouponVoidRequest req) {
        couponService.voidIssue(id, req);
        return Result.success("优惠券已作废", null);
    }

    private static String formatMoney(BigDecimal value) {
        return value == null ? "0.00" : value.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }
}
