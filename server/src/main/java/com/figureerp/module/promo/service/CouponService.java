package com.figureerp.module.promo.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.figureerp.common.constant.UserRole;
import com.figureerp.common.exception.BusinessException;
import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.ResultCode;
import com.figureerp.module.customer.constant.CustomerStatus;
import com.figureerp.module.customer.entity.KeyCustomer;
import com.figureerp.module.customer.mapper.KeyCustomerMapper;
import com.figureerp.module.promo.constant.CouponIssueStatus;
import com.figureerp.module.promo.constant.CouponSourceType;
import com.figureerp.module.promo.constant.CouponType;
import com.figureerp.module.promo.constant.CouponValidityType;
import com.figureerp.module.promo.constant.CustomerGroup;
import com.figureerp.module.promo.converter.CouponConverter;
import com.figureerp.module.promo.dto.CouponCreateRequest;
import com.figureerp.module.promo.dto.CouponIssueQuery;
import com.figureerp.module.promo.dto.CouponRedeemRequest;
import com.figureerp.module.promo.dto.CouponVoidRequest;
import com.figureerp.module.promo.entity.PromoCoupon;
import com.figureerp.module.promo.entity.PromoCouponIssue;
import com.figureerp.module.promo.mapper.CouponGroupMapper;
import com.figureerp.module.promo.mapper.PromoCouponIssueMapper;
import com.figureerp.module.promo.mapper.PromoCouponMapper;
import com.figureerp.module.promo.vo.CouponCreateResultVO;
import com.figureerp.module.promo.vo.CouponIssueSummaryVO;
import com.figureerp.module.promo.vo.CouponIssueVO;
import com.figureerp.module.promo.vo.CouponRedeemResultVO;
import com.figureerp.module.promo.vo.CustomerGroupVO;
import com.figureerp.module.system.entity.SysUser;
import com.figureerp.module.system.service.CurrentUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 优惠管理（优惠券）核心服务。
 * <p>
 * 业务口径：
 * <ul>
 *   <li><b>券类型</b>：满减券（门槛 + 满减金额）与折扣券（折扣率 + 最高优惠封顶）；</li>
 *   <li><b>有效期</b>：固定起止时间，或发放后 N 天有效（每张券发放时换算成自己的 valid_start / valid_end）；</li>
 *   <li><b>发放</b>：创建券时一次完成，可发给指定大客户，也可按预设客群批量发放；每位客户发放 perUserCount 张，
 *       每张券一行（唯一券码）；规则与客户资料全部快照落库；</li>
 *   <li><b>状态</b>：库里只存 U 未使用 / D 已核销 / V 已作废，已过期由 valid_end 实时推导；</li>
 *   <li><b>核销</b>：校验未使用、在有效期内、订单金额达到门槛，然后按快照规则算优惠金额落库
 *       （满减券减免固定金额，不超过订单金额；折扣券 = 订单金额 × (1 - 折扣率)，四舍五入到分后受最高优惠封顶）；</li>
 *   <li><b>权限</b>：查询全员开放；创建并发放、作废限主管级及以上；核销限销售岗或主管级及以上。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CouponService {

    /** 单次发放上限（客户数 × 每人张数），避免误选大客群生成过多券 */
    private static final int MAX_BATCH_ISSUE = 500;

    private static final DateTimeFormatter CODE_DAY = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter BATCH_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final PromoCouponMapper couponMapper;
    private final PromoCouponIssueMapper issueMapper;
    private final CouponGroupMapper groupMapper;
    private final KeyCustomerMapper customerMapper;
    private final CurrentUserService currentUserService;

    /* ================= 客群 / 字典 ================= */

    /** 预设客群列表（实时圈人计数 + 示例客户，供创建页选择发放对象） */
    public List<CustomerGroupVO> customerGroups() {
        currentUserService.require();
        LocalDate today = LocalDate.now();
        List<CustomerGroupVO> list = new ArrayList<>();
        for (CustomerGroup g : CustomerGroup.values()) {
            List<KeyCustomer> members = membersOf(g, today);
            CustomerGroupVO vo = new CustomerGroupVO();
            vo.setCode(g.getCode());
            vo.setName(g.getName());
            vo.setDescription(g.getDescription());
            vo.setCustomerCount((long) members.size());
            vo.setSampleNames(members.stream().limit(5).map(KeyCustomer::getName).toList());
            list.add(vo);
        }
        return list;
    }

    /** 字典：券类型 / 有效期类型 / 券状态 / 发放方式 */
    public Map<String, Object> dicts() {
        currentUserService.require();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("types", CouponType.dict());
        data.put("validityTypes", CouponValidityType.dict());
        data.put("statuses", CouponIssueStatus.dict());
        data.put("sourceTypes", CouponSourceType.dict());
        return data;
    }

    /* ================= 创建并发放 ================= */

    /**
     * 创建优惠券规则并立即向所选客户 / 客群发放；整个动作在一个事务内完成。
     */
    @Transactional(rollbackFor = Exception.class)
    public CouponCreateResultVO create(CouponCreateRequest req) {
        SysUser me = currentUserService.require();
        if (!UserRole.canManage(me.getRole())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只有主管级及以上可以创建并发放优惠券");
        }

        String name = req.getName().trim();
        CouponType type = CouponType.of(req.getType());
        if (type == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "券类型只能是满减券（FULL_REDUCTION）或折扣券（DISCOUNT）");
        }
        CouponValidityType validityType = CouponValidityType.of(req.getValidityType());
        if (validityType == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "有效期类型只能是固定时间（FIXED）或发放后 N 天有效（DAYS）");
        }
        CouponSourceType targetType = CouponSourceType.of(req.getTargetType());
        if (targetType == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "发放对象方式只能是 指定客户（USER）或 客群（GROUP）");
        }

        BigDecimal threshold = nvl(req.getThresholdAmount());
        DecimalRule rule = buildRule(type, threshold, req.getReduceAmount(), req.getDiscountRate(), req.getMaxDiscount());

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime validStart;
        LocalDateTime validEnd;
        Integer validDays;
        if (validityType == CouponValidityType.FIXED) {
            if (req.getValidStart() == null || req.getValidEnd() == null) {
                throw new BusinessException(ResultCode.PARAM_INVALID, "固定有效期请填写开始时间与结束时间");
            }
            if (!req.getValidEnd().isAfter(req.getValidStart())) {
                throw new BusinessException(ResultCode.PARAM_INVALID, "有效期结束时间必须晚于开始时间");
            }
            if (!req.getValidEnd().isAfter(now)) {
                throw new BusinessException(ResultCode.PARAM_INVALID, "有效期结束时间必须晚于当前时间");
            }
            validStart = req.getValidStart();
            validEnd = req.getValidEnd();
            validDays = null;
        } else {
            Integer days = req.getValidDays();
            if (days == null || days < 1 || days > 3650) {
                throw new BusinessException(ResultCode.PARAM_INVALID, "发放后有效天数必须在 1~3650 之间");
            }
            validDays = days;
            validStart = null;
            validEnd = null;
        }

        Integer perUserCount = req.getPerUserCount();
        if (perUserCount == null || perUserCount < 1 || perUserCount > 99) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "每人发放张数必须在 1~99 之间");
        }

        List<KeyCustomer> recipients = resolveRecipients(targetType, req.getCustomerIds(), req.getGroupCode(), now.toLocalDate());
        int total = recipients.size() * perUserCount;
        if (total > MAX_BATCH_ISSUE) {
            throw new BusinessException(ResultCode.PARAM_INVALID,
                    "单次发放数量不能超过 " + MAX_BATCH_ISSUE + " 张（本次 " + total + " 张），请缩小发放范围或减少每人张数");
        }

        String ruleText = ruleText(type, threshold, rule.reduceAmount(), rule.discountRate(), rule.maxDiscount());
        String remark = blankToNull(req.getRemark());
        String batchNo = "GB" + now.format(BATCH_TIME) + UUID.randomUUID().toString().replace("-", "").substring(0, 4).toUpperCase();
        String sourceName = targetType == CouponSourceType.USER ? "指定客户" : "客群：" + CustomerGroup.of(req.getGroupCode()).getName();
        String sourceCode = targetType == CouponSourceType.GROUP ? req.getGroupCode() : null;

        // 1) 券规则
        PromoCoupon coupon = new PromoCoupon();
        coupon.setName(name);
        coupon.setType(type.getCode());
        coupon.setThresholdAmount(threshold);
        coupon.setReduceAmount(rule.reduceAmount());
        coupon.setDiscountRate(rule.discountRate());
        coupon.setMaxDiscount(rule.maxDiscount());
        coupon.setValidityType(validityType.getCode());
        coupon.setValidStart(validStart);
        coupon.setValidEnd(validEnd);
        coupon.setValidDays(validDays);
        coupon.setRemark(remark);
        coupon.setOperator(me.getRealName());
        coupon.setIssuedCount(total);
        couponMapper.insert(coupon);

        // 2) 逐张生成客户券（每张唯一券码；规则 / 客户信息全部快照）
        LocalDateTime issueValidStart;
        LocalDateTime issueValidEnd;
        if (validityType == CouponValidityType.FIXED) {
            issueValidStart = validStart;
            issueValidEnd = validEnd;
        } else {
            issueValidStart = now;
            issueValidEnd = now.plusDays(validDays);
        }
        String dayPart = now.format(CODE_DAY);
        int issued = 0;
        for (KeyCustomer customer : recipients) {
            for (int n = 0; n < perUserCount; n++) {
                PromoCouponIssue issue = new PromoCouponIssue();
                issue.setCouponId(coupon.getId());
                // 先用临时唯一值占位，拿到自增 id 后改成正式券码（CP + yyyyMMdd + 至少 6 位流水）
                issue.setCouponCode("T" + UUID.randomUUID().toString().replace("-", "").substring(0, 24));
                issue.setCouponName(name);
                issue.setCouponType(type.getCode());
                issue.setRuleText(ruleText);
                issue.setThresholdAmount(threshold);
                issue.setReduceAmount(rule.reduceAmount());
                issue.setDiscountRate(rule.discountRate());
                issue.setMaxDiscount(rule.maxDiscount());
                issue.setCustomerId(customer.getId());
                issue.setCustomerName(customer.getName());
                issue.setCustomerPhone(blankToNull(customer.getPhone()));
                issue.setSourceType(targetType.getCode());
                issue.setSourceCode(sourceCode);
                issue.setSourceName(sourceName);
                issue.setBatchNo(batchNo);
                issue.setValidStart(issueValidStart);
                issue.setValidEnd(issueValidEnd);
                issue.setStatus(CouponIssueStatus.UNUSED.getCode());
                issue.setIssuedTime(now);
                issue.setIssuedBy(me.getRealName());
                issue.setRemark(remark);
                issueMapper.insert(issue);

                String code = "CP" + dayPart + String.format("%06d", issue.getId());
                issueMapper.update(null, Wrappers.<PromoCouponIssue>lambdaUpdate()
                        .eq(PromoCouponIssue::getId, issue.getId())
                        .set(PromoCouponIssue::getCouponCode, code));
                issued++;
            }
        }

        log.info("创建优惠券并发放: couponId={} name={} type={} rule={} batchNo={} customers={} issued={} operator={}",
                coupon.getId(), name, type.getCode(), ruleText, batchNo, recipients.size(), issued, me.getRealName());

        CouponCreateResultVO vo = new CouponCreateResultVO();
        vo.setCouponId(coupon.getId());
        vo.setCouponName(name);
        vo.setTypeText(type.getLabel());
        vo.setRuleText(ruleText);
        vo.setBatchNo(batchNo);
        vo.setCustomerCount(recipients.size());
        vo.setIssuedCount(issued);
        vo.setValidStart(issueValidStart);
        vo.setValidEnd(issueValidEnd);
        return vo;
    }

    /* ================= 查询 ================= */

    /** 分页查询已发放优惠券；列表不下发明文手机号 */
    public PageResult<CouponIssueVO> page(CouponIssueQuery q) {
        SysUser me = currentUserService.require();
        boolean canManage = UserRole.canManage(me.getRole());
        boolean canRedeemRole = canRedeem(me);
        LocalDateTime now = LocalDateTime.now();

        LambdaQueryWrapper<PromoCouponIssue> w = Wrappers.lambdaQuery();
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(PromoCouponIssue::getCouponCode, kw)
                    .or().like(PromoCouponIssue::getCouponName, kw)
                    .or().like(PromoCouponIssue::getCustomerName, kw)
                    .or().like(PromoCouponIssue::getCustomerPhone, kw)
                    .or().like(PromoCouponIssue::getUsedOrderNo, kw));
        }
        if (StringUtils.hasText(q.getType())) {
            w.eq(PromoCouponIssue::getCouponType, q.getType().trim());
        }
        if (StringUtils.hasText(q.getSourceType())) {
            w.eq(PromoCouponIssue::getSourceType, q.getSourceType().trim());
        }
        if (q.getCouponId() != null) {
            w.eq(PromoCouponIssue::getCouponId, q.getCouponId());
        }
        if (StringUtils.hasText(q.getStatus())) {
            String status = q.getStatus().trim().toUpperCase();
            switch (status) {
                case "U" -> w.eq(PromoCouponIssue::getStatus, CouponIssueStatus.UNUSED.getCode())
                        .ge(PromoCouponIssue::getValidEnd, now);
                case "E" -> w.eq(PromoCouponIssue::getStatus, CouponIssueStatus.UNUSED.getCode())
                        .lt(PromoCouponIssue::getValidEnd, now);
                case "D" -> w.eq(PromoCouponIssue::getStatus, CouponIssueStatus.USED.getCode());
                case "V" -> w.eq(PromoCouponIssue::getStatus, CouponIssueStatus.VOID.getCode());
                default -> w.eq(PromoCouponIssue::getStatus, "__NONE__");
            }
        }
        w.orderByDesc(PromoCouponIssue::getIssuedTime).orderByDesc(PromoCouponIssue::getId);

        Page<PromoCouponIssue> page = issueMapper.selectPage(new Page<>(q.getPage(), q.getSize()), w);
        return PageResult.of(page, i -> CouponConverter.toVO(i, false, canRedeemRole, canManage, now));
    }

    /** 顶部统计 */
    public CouponIssueSummaryVO summary() {
        currentUserService.require();
        CouponIssueSummaryVO vo = issueMapper.summary();
        if (vo == null) {
            vo = new CouponIssueSummaryVO();
        }
        if (vo.getTotal() == null) {
            vo.setTotal(0L);
        }
        if (vo.getUnused() == null) {
            vo.setUnused(0L);
        }
        if (vo.getUsed() == null) {
            vo.setUsed(0L);
        }
        if (vo.getExpired() == null) {
            vo.setExpired(0L);
        }
        if (vo.getVoidCount() == null) {
            vo.setVoidCount(0L);
        }
        if (vo.getUsedDiscountAmount() == null) {
            vo.setUsedDiscountAmount(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        }
        return vo;
    }

    /** 详情：返回完整客户手机号 */
    public CouponIssueVO detail(Long id) {
        SysUser me = currentUserService.require();
        PromoCouponIssue issue = getExisting(id);
        return CouponConverter.toVO(issue, true, canRedeem(me), UserRole.canManage(me.getRole()), LocalDateTime.now());
    }

    /* ================= 核销 / 作废 ================= */

    /** 核销优惠券：校验状态、有效期、使用门槛并计算优惠金额 */
    @Transactional(rollbackFor = Exception.class)
    public CouponRedeemResultVO redeem(Long id, CouponRedeemRequest req) {
        SysUser me = currentUserService.require();
        if (!canRedeem(me)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只有销售岗或主管级及以上可以核销优惠券");
        }
        PromoCouponIssue issue = getExisting(id);
        LocalDateTime now = LocalDateTime.now();
        if (CouponIssueStatus.USED.getCode().equals(issue.getStatus())) {
            throw new BusinessException("优惠券已核销，不能重复核销");
        }
        if (CouponIssueStatus.VOID.getCode().equals(issue.getStatus())) {
            throw new BusinessException("优惠券已作废，不能核销");
        }
        if (issue.getValidStart() != null && now.isBefore(issue.getValidStart())) {
            throw new BusinessException("优惠券尚未到生效时间，不能核销");
        }
        if (issue.getValidEnd() != null && now.isAfter(issue.getValidEnd())) {
            throw new BusinessException("优惠券已过期，不能核销");
        }

        BigDecimal orderAmount = req.getOrderAmount().setScale(2, RoundingMode.HALF_UP);
        BigDecimal threshold = nvl(issue.getThresholdAmount());
        if (orderAmount.compareTo(threshold) < 0) {
            throw new BusinessException("订单金额未达到使用门槛（满" + plain(threshold) + "元可用），不能核销");
        }
        BigDecimal discount = calcDiscount(issue, orderAmount);

        // 带 status = 'U' 条件更新，防止并发 / 重复点击把同一张券核销两次
        int rows = issueMapper.update(null, Wrappers.<PromoCouponIssue>lambdaUpdate()
                .eq(PromoCouponIssue::getId, id)
                .eq(PromoCouponIssue::getStatus, CouponIssueStatus.UNUSED.getCode())
                .set(PromoCouponIssue::getStatus, CouponIssueStatus.USED.getCode())
                .set(PromoCouponIssue::getUsedTime, now)
                .set(PromoCouponIssue::getUsedBy, me.getRealName())
                .set(PromoCouponIssue::getUsedOrderNo, blankToNull(req.getOrderNo()))
                .set(PromoCouponIssue::getUsedOrderAmount, orderAmount)
                .set(PromoCouponIssue::getUsedDiscountAmount, discount)
                .set(PromoCouponIssue::getUsedRemark, blankToNull(req.getRemark()))
                .set(PromoCouponIssue::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException("优惠券状态已变化（可能已被核销或作废），请刷新后重试");
        }

        log.info("核销优惠券: id={} code={} orderAmount={} discount={} orderNo={} operator={}",
                id, issue.getCouponCode(), orderAmount, discount, req.getOrderNo(), me.getRealName());

        CouponRedeemResultVO vo = new CouponRedeemResultVO();
        vo.setCouponCode(issue.getCouponCode());
        vo.setCouponName(issue.getCouponName());
        vo.setRuleText(issue.getRuleText());
        vo.setOrderNo(blankToNull(req.getOrderNo()));
        vo.setOrderAmount(orderAmount);
        vo.setDiscountAmount(discount);
        vo.setUsedTime(now);
        return vo;
    }

    /** 作废优惠券：仅主管级及以上；仅未使用且未过期的券可作废 */
    @Transactional(rollbackFor = Exception.class)
    public void voidIssue(Long id, CouponVoidRequest req) {
        SysUser me = currentUserService.require();
        if (!UserRole.canManage(me.getRole())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只有主管级及以上可以作废优惠券");
        }
        PromoCouponIssue issue = getExisting(id);
        LocalDateTime now = LocalDateTime.now();
        if (CouponIssueStatus.USED.getCode().equals(issue.getStatus())) {
            throw new BusinessException("优惠券已核销，不能作废");
        }
        if (CouponIssueStatus.VOID.getCode().equals(issue.getStatus())) {
            throw new BusinessException("优惠券已作废，无需重复操作");
        }
        if (issue.getValidEnd() != null && now.isAfter(issue.getValidEnd())) {
            throw new BusinessException("优惠券已过期，不能作废");
        }

        String reason = blankToNull(req == null ? null : req.getReason());
        int rows = issueMapper.update(null, Wrappers.<PromoCouponIssue>lambdaUpdate()
                .eq(PromoCouponIssue::getId, id)
                .eq(PromoCouponIssue::getStatus, CouponIssueStatus.UNUSED.getCode())
                .set(PromoCouponIssue::getStatus, CouponIssueStatus.VOID.getCode())
                .set(PromoCouponIssue::getVoidTime, now)
                .set(PromoCouponIssue::getVoidBy, me.getRealName())
                .set(PromoCouponIssue::getVoidReason, reason)
                .set(PromoCouponIssue::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException("优惠券状态已变化（可能已被核销或作废），请刷新后重试");
        }

        log.info("作废优惠券: id={} code={} reason={} operator={}",
                id, issue.getCouponCode(), reason, me.getRealName());
    }

    /* ================= 内部辅助 ================= */

    private PromoCouponIssue getExisting(Long id) {
        PromoCouponIssue issue = id == null ? null : issueMapper.selectById(id);
        if (issue == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, "优惠券不存在或已删除");
        }
        return issue;
    }

    /** 销售岗或主管级及以上可以核销 */
    private boolean canRedeem(SysUser me) {
        return UserRole.isSales(me.getRole()) || UserRole.canManage(me.getRole());
    }

    private List<KeyCustomer> membersOf(CustomerGroup group, LocalDate today) {
        return switch (group) {
            case ALL -> groupMapper.selectAllMaintaining();
            case NO_ORDER -> groupMapper.selectNoOrder();
            case HAS_ORDER -> groupMapper.selectWithOrder();
            case RECENT_30 -> groupMapper.selectRecentOrder(30);
            case DORMANT -> groupMapper.selectDormant(90);
            case BIRTHDAY -> groupMapper.selectBirthdayMonth(today.getMonthValue());
        };
    }

    private List<KeyCustomer> resolveRecipients(CouponSourceType targetType, List<Long> customerIds,
                                                String groupCode, LocalDate today) {
        if (targetType == CouponSourceType.USER) {
            if (customerIds == null || customerIds.isEmpty()) {
                throw new BusinessException(ResultCode.PARAM_INVALID, "请选择要发放的客户");
            }
            LinkedHashSet<Long> ids = new LinkedHashSet<>();
            for (Long id : customerIds) {
                if (id != null) {
                    ids.add(id);
                }
            }
            if (ids.isEmpty()) {
                throw new BusinessException(ResultCode.PARAM_INVALID, "请选择要发放的客户");
            }
            List<KeyCustomer> found = customerMapper.selectBatchIds(ids);
            Map<Long, KeyCustomer> map = found.stream()
                    .collect(Collectors.toMap(KeyCustomer::getId, Function.identity()));
            List<KeyCustomer> result = new ArrayList<>();
            for (Long id : ids) {
                KeyCustomer c = map.get(id);
                if (c == null || !Integer.valueOf(CustomerStatus.MAINTAINING).equals(c.getStatus())) {
                    throw new BusinessException(ResultCode.PARAM_INVALID, "所选客户中有不存在或已停止维护的客户，请刷新后重试");
                }
                result.add(c);
            }
            return result;
        }

        CustomerGroup group = CustomerGroup.of(groupCode);
        if (group == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "客群不存在或已下线");
        }
        List<KeyCustomer> members = membersOf(group, today);
        if (members.isEmpty()) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "该客群当前没有可发放的客户");
        }
        return members;
    }

    /** 按券类型校验并整理规则；与类型无关的字段置空 */
    private DecimalRule buildRule(CouponType type, BigDecimal threshold,
                                  BigDecimal reduceAmount, BigDecimal discountRate, BigDecimal maxDiscount) {
        if (type == CouponType.FULL_REDUCTION) {
            if (reduceAmount == null || reduceAmount.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException(ResultCode.PARAM_INVALID, "满减券请填写大于 0 的满减金额");
            }
            BigDecimal reduce = reduceAmount.setScale(2, RoundingMode.HALF_UP);
            if (threshold.compareTo(BigDecimal.ZERO) > 0 && reduce.compareTo(threshold) >= 0) {
                throw new BusinessException(ResultCode.PARAM_INVALID, "满减金额必须小于使用门槛金额");
            }
            return new DecimalRule(reduce, null, null);
        }

        if (discountRate == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "折扣券请填写折扣率（如 9.5 折传 0.95）");
        }
        if (discountRate.compareTo(BigDecimal.ZERO) <= 0 || discountRate.compareTo(BigDecimal.ONE) >= 0) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "折扣率必须在 0~1 之间（如 9.5 折传 0.95）");
        }
        if (maxDiscount == null || maxDiscount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "折扣券请填写大于 0 的最高优惠金额");
        }
        return new DecimalRule(null, discountRate.setScale(4, RoundingMode.HALF_UP),
                maxDiscount.setScale(2, RoundingMode.HALF_UP));
    }

    /** 按券规则快照计算实际优惠金额 */
    private BigDecimal calcDiscount(PromoCouponIssue issue, BigDecimal orderAmount) {
        CouponType type = CouponType.of(issue.getCouponType());
        BigDecimal discount;
        if (type == CouponType.DISCOUNT) {
            BigDecimal rate = nvl(issue.getDiscountRate());
            discount = orderAmount.multiply(BigDecimal.ONE.subtract(rate)).setScale(2, RoundingMode.HALF_UP);
            if (issue.getMaxDiscount() != null && discount.compareTo(issue.getMaxDiscount()) > 0) {
                discount = issue.getMaxDiscount();
            }
        } else {
            discount = nvl(issue.getReduceAmount());
        }
        // 优惠不能超过订单金额本身
        if (discount.compareTo(orderAmount) > 0) {
            discount = orderAmount;
        }
        if (discount.signum() < 0) {
            discount = BigDecimal.ZERO;
        }
        return discount.setScale(2, RoundingMode.HALF_UP);
    }

    /** 规则文案，如「满100减20」「9.5折，最高优惠30元」 */
    private static String ruleText(CouponType type, BigDecimal threshold, BigDecimal reduce,
                                   BigDecimal rate, BigDecimal maxDiscount) {
        StringBuilder sb = new StringBuilder();
        if (type == CouponType.FULL_REDUCTION) {
            if (threshold.compareTo(BigDecimal.ZERO) > 0) {
                sb.append("满").append(plain(threshold)).append("减").append(plain(reduce));
            } else {
                sb.append("无门槛减").append(plain(reduce));
            }
        } else {
            if (threshold.compareTo(BigDecimal.ZERO) > 0) {
                sb.append("满").append(plain(threshold)).append("元可用，");
            }
            sb.append(plain(rate.multiply(BigDecimal.TEN))).append("折");
            if (maxDiscount != null) {
                sb.append("，最高优惠").append(plain(maxDiscount)).append("元");
            }
        }
        return sb.toString();
    }

    private static String plain(BigDecimal value) {
        return value == null ? "0" : value.stripTrailingZeros().toPlainString();
    }

    private static BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP) : value;
    }

    private static String blankToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    /** 整理后的规则数值（与券类型无关的字段为 null） */
    private record DecimalRule(BigDecimal reduceAmount, BigDecimal discountRate, BigDecimal maxDiscount) {
    }
}
