package com.figureerp.module.recycle.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.figureerp.common.constant.UserRole;
import com.figureerp.common.exception.BusinessException;
import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.ResultCode;
import com.figureerp.module.customer.entity.KeyCustomer;
import com.figureerp.module.customer.mapper.KeyCustomerMapper;
import com.figureerp.module.recycle.constant.RecycleItemCondition;
import com.figureerp.module.recycle.constant.RecycleStatus;
import com.figureerp.module.recycle.converter.RecycleOrderConverter;
import com.figureerp.module.recycle.dto.RecycleOrderQuery;
import com.figureerp.module.recycle.dto.RecycleOrderSaveRequest;
import com.figureerp.module.recycle.dto.RecycleOrderStatusRequest;
import com.figureerp.module.recycle.entity.RecycleOrder;
import com.figureerp.module.recycle.mapper.RecycleOrderMapper;
import com.figureerp.module.recycle.vo.RecycleOrderVO;
import com.figureerp.module.recycle.vo.RecycleSummaryVO;
import com.figureerp.module.system.entity.SysUser;
import com.figureerp.module.system.service.CurrentUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 二手商品回收列表（回收系统 → 二手商品回收列表）查询与维护。
 * <p>
 * 流程与状态机见 {@link RecycleStatus}：
 * <pre>
 *   P 待收货 ──确认收货──▶ R 待验货 ──验货收购──▶ D 已收购（写最终收购价 / 收购时间 / 打款时间）
 *       │                     └──验货退回──▶ J 已退回（写退回原因）
 *       └──取消──▶ X 已取消（可删除）
 * </pre>
 * <p>
 * 几点业务约定：
 * <ul>
 *   <li><b>只做回收，不管二次上架 / 拍卖</b>：货收购回来后的上架、拍卖走别处，
 *       本模块只记录「收到什么、谈好多少钱、钱打没打」；</li>
 *   <li><b>最终收购价只在验货收购时写</b>：建单时的期望价 / 初估报价只是参考，
 *       打款金额必须以验货后的 {@code payAmount} 为准，所以 R→D 强制填金额；</li>
 *   <li><b>权限</b>：查询对所有登录用户开放（客服也要能查「我寄的货到没到」）；
 *       新增 / 编辑 / 状态流转 / 删除限销售岗（{@code SALES_STAFF}/{@code SALES_MANAGER}）
 *       或主管级及以上 —— 与销售订单同一口径，回收大多由销售在微信里谈下来再录单。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecycleOrderService {

    /** 回收单号前缀：Recycle */
    private static final String NO_PREFIX = "RC";
    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final RecycleOrderMapper recycleMapper;
    private final CurrentUserService currentUserService;
    /** 只用来校验 customer_id 是否存在 / 补齐电话；单向依赖「回收 → 大客户」，无循环 */
    private final KeyCustomerMapper keyCustomerMapper;

    /* ================= 查询 ================= */

    /**
     * 分页查询回收单。
     * <p>
     * keyword 同时匹配回收单号、客户姓名、客户电话、商品名称、寄回快递单号：
     * 客户电话里说「我寄回去的初音到了吗」或报一个快递单号，都能直接定位。
     */
    public PageResult<RecycleOrderVO> page(RecycleOrderQuery q) {
        SysUser me = currentUserService.require();
        boolean canWrite = canWrite(me);

        LambdaQueryWrapper<RecycleOrder> w = Wrappers.lambdaQuery();
        if (StringUtils.hasText(q.getStatus())) {
            w.eq(RecycleOrder::getStatus, q.getStatus().trim());
        }
        if (StringUtils.hasText(q.getItemCondition())) {
            w.eq(RecycleOrder::getItemCondition, q.getItemCondition().trim());
        }
        if (q.getStartDate() != null) {
            w.ge(RecycleOrder::getCreateTime, q.getStartDate().atStartOfDay());
        }
        if (q.getEndDate() != null) {
            // 用「次日零点前」而不是 <= 当天零点，否则最后一天的回收单会被漏掉
            w.lt(RecycleOrder::getCreateTime, q.getEndDate().plusDays(1).atStartOfDay());
        }
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(RecycleOrder::getRecycleNo, kw)
                    .or().like(RecycleOrder::getCustomerName, kw)
                    .or().like(RecycleOrder::getCustomerPhone, kw)
                    .or().like(RecycleOrder::getItemName, kw)
                    .or().like(RecycleOrder::getTrackingNo, kw));
        }

        switch (q.getSortBy() == null ? "createDesc" : q.getSortBy()) {
            case "createAsc" -> w.orderByAsc(RecycleOrder::getCreateTime).orderByAsc(RecycleOrder::getId);
            // 未收购的单 pay_amount 为 NULL，DESC 排序时 MySQL 会把 NULL 放到最后
            case "payAmountDesc" -> w.orderByDesc(RecycleOrder::getPayAmount).orderByDesc(RecycleOrder::getId);
            default -> w.orderByDesc(RecycleOrder::getCreateTime).orderByDesc(RecycleOrder::getId);
        }

        Page<RecycleOrder> page = recycleMapper.selectPage(new Page<>(q.getPage(), q.getSize()), w);
        // 列表脱敏：不下发完整手机号，只返回 customerPhoneMasked
        return PageResult.of(page, o -> RecycleOrderConverter.toVO(o, canWrite, false));
    }

    /** 顶部统计卡：总数 / 待收货 / 待验货 / 已收购单数 / 累计打款金额 */
    public RecycleSummaryVO summary() {
        currentUserService.require();
        RecycleSummaryVO vo = recycleMapper.summary();
        if (vo == null) {
            vo = new RecycleSummaryVO();
        }
        // 聚合结果在空表时 SUM 可能返回 NULL，这里统一收口为 0，前端不用判空
        if (vo.getTotal() == null) {
            vo.setTotal(0L);
        }
        if (vo.getPendingReceive() == null) {
            vo.setPendingReceive(0L);
        }
        if (vo.getPendingInspect() == null) {
            vo.setPendingInspect(0L);
        }
        if (vo.getPurchasedCount() == null) {
            vo.setPurchasedCount(0L);
        }
        if (vo.getPurchasedAmount() == null) {
            vo.setPurchasedAmount(BigDecimal.ZERO);
        }
        return vo;
    }

    /** 字典：状态 + 成色，供前端下拉 / 标签渲染 */
    public Map<String, Object> dicts() {
        currentUserService.require();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("statuses", RecycleStatus.dict());
        data.put("conditions", RecycleItemCondition.dict());
        return data;
    }

    /** 回收单详情：返回完整客户电话，供列表「小眼睛」查看与编辑回填 */
    public RecycleOrderVO detail(Long id) {
        SysUser me = currentUserService.require();
        return RecycleOrderConverter.toVO(getExisting(id), canWrite(me), true);
    }

    /* ================= 维护 ================= */

    /**
     * 新增回收单：初始状态固定「待收货」，经办人取当前登录用户姓名。
     * 单号留空时生成 {@code RC + yyyyMMdd + 4 位}；手填时校验未删除记录内唯一。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long create(RecycleOrderSaveRequest req) {
        SysUser me = currentUserService.require();
        requireWriter(me);
        validateRequest(req);

        KeyCustomer customer = resolveCustomer(req.getCustomerId());
        RecycleOrder o = new RecycleOrder();
        o.setRecycleNo(resolveCreateNo(req.getRecycleNo()));
        o.setImageUrl(blankToNull(req.getImageUrl()));
        o.setCustomerId(customer == null ? null : customer.getId());
        o.setCustomerName(req.getCustomerName().trim());
        // 入参电话优先，没填时用客户档案里的兜底
        o.setCustomerPhone(phoneOf(req.getCustomerPhone(), customer));
        o.setItemName(req.getItemName().trim());
        o.setItemCondition(blankToNull(req.getItemCondition()));
        o.setQuantity(req.getQuantity());
        o.setExpectedAmount(req.getExpectedAmount());
        o.setOfferAmount(req.getOfferAmount());
        o.setExpressCompany(blankToNull(req.getExpressCompany()));
        o.setTrackingNo(blankToNull(req.getTrackingNo()));
        o.setRemark(blankToNull(req.getRemark()));
        o.setStatus(RecycleStatus.PENDING);
        o.setOperator(me.getRealName());
        recycleMapper.insert(o);

        log.info("新增回收单: id={} no={} customer={} item={} operator={}",
                o.getId(), o.getRecycleNo(), o.getCustomerName(), o.getItemName(), me.getRealName());
        return o.getId();
    }

    /**
     * 编辑回收单：仅「待收货」可改（货已收到就进入验货流程，信息以验货结果为准）。
     * 传空表示清空对应可选项；单号与状态不由本接口修改。
     */
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, RecycleOrderSaveRequest req) {
        SysUser me = currentUserService.require();
        requireWriter(me);
        RecycleOrder existing = getExisting(id);
        if (!RecycleStatus.isEditable(existing.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "只有「待收货」的回收单可以编辑，当前状态：" + RecycleStatus.labelOf(existing.getStatus()));
        }
        validateRequest(req);
        KeyCustomer customer = resolveCustomer(req.getCustomerId());

        // 显式 set 每一列（含 null）：updateById 默认跳过 null，
        // 会把「清空快递单号 / 期望价」当成「不修改」
        recycleMapper.update(null, Wrappers.<RecycleOrder>lambdaUpdate()
                .eq(RecycleOrder::getId, id)
                .set(RecycleOrder::getImageUrl, blankToNull(req.getImageUrl()))
                .set(RecycleOrder::getCustomerId, customer == null ? null : customer.getId())
                .set(RecycleOrder::getCustomerName, req.getCustomerName().trim())
                .set(RecycleOrder::getCustomerPhone, phoneOf(req.getCustomerPhone(), customer))
                .set(RecycleOrder::getItemName, req.getItemName().trim())
                .set(RecycleOrder::getItemCondition, blankToNull(req.getItemCondition()))
                .set(RecycleOrder::getQuantity, req.getQuantity())
                .set(RecycleOrder::getExpectedAmount, req.getExpectedAmount())
                .set(RecycleOrder::getOfferAmount, req.getOfferAmount())
                .set(RecycleOrder::getExpressCompany, blankToNull(req.getExpressCompany()))
                .set(RecycleOrder::getTrackingNo, blankToNull(req.getTrackingNo()))
                .set(RecycleOrder::getRemark, blankToNull(req.getRemark()))
                .set(RecycleOrder::getUpdateTime, LocalDateTime.now()));

        log.info("编辑回收单: id={} no={} operator={}", id, existing.getRecycleNo(), me.getRealName());
    }

    /**
     * 回收单状态流转。
     * <ul>
     *   <li>P → R 确认收货：写 {@code receivedTime}；</li>
     *   <li>P → X 取消：只改状态，之后可删除；</li>
     *   <li>R → D 验货收购：必须传 {@code payAmount}，同时写 {@code purchasedTime} 与 {@code payTime}；</li>
     *   <li>R → J 验货退回：必须传 {@code rejectReason}。</li>
     * </ul>
     * 其余流转（含回退、原地不动）返回 {@code 1000}。
     */
    @Transactional(rollbackFor = Exception.class)
    public void changeStatus(Long id, RecycleOrderStatusRequest req) {
        SysUser me = currentUserService.require();
        requireWriter(me);
        RecycleOrder existing = getExisting(id);

        String from = existing.getStatus();
        String to = req.getStatus() == null ? null : req.getStatus().trim();
        if (!RecycleStatus.isValid(to)) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "状态只能是 P、R、D、J、X");
        }
        if (!RecycleStatus.canTransit(from, to)) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "回收单当前是「" + RecycleStatus.labelOf(from) + "」，不能改成「" + RecycleStatus.labelOf(to) + "」");
        }

        LocalDateTime now = LocalDateTime.now();
        LambdaUpdateWrapper<RecycleOrder> u = Wrappers.<RecycleOrder>lambdaUpdate()
                .eq(RecycleOrder::getId, id)
                .set(RecycleOrder::getStatus, to)
                .set(RecycleOrder::getUpdateTime, now);

        switch (to) {
            case RecycleStatus.RECEIVED -> u.set(RecycleOrder::getReceivedTime, now);
            case RecycleStatus.PURCHASED -> {
                if (req.getPayAmount() == null) {
                    throw new BusinessException(ResultCode.PARAM_INVALID, "验货通过请填写最终收购（打款）金额");
                }
                if (req.getPayAmount().compareTo(BigDecimal.ZERO) < 0) {
                    throw new BusinessException(ResultCode.PARAM_INVALID, "收购价不能为负数");
                }
                u.set(RecycleOrder::getPayAmount, req.getPayAmount())
                        .set(RecycleOrder::getPurchasedTime, now)
                        .set(RecycleOrder::getPayTime, now);
            }
            case RecycleStatus.REJECTED -> {
                if (!StringUtils.hasText(req.getRejectReason())) {
                    throw new BusinessException(ResultCode.PARAM_INVALID, "验货退回请填写退回原因");
                }
                u.set(RecycleOrder::getRejectReason, req.getRejectReason().trim());
            }
            default -> {
                // X 取消：只改状态，不写其他时间
            }
        }
        recycleMapper.update(null, u);

        log.info("回收单状态流转: id={} no={} {} -> {} operator={}",
                id, existing.getRecycleNo(), from, to, me.getRealName());
    }

    /**
     * 确认接收（物流单列表 → 退货待接收行 → 「确认接收」）。
     * <p>
     * 与 {@link #changeStatus} 的 P→R 同口径，额外放行物流岗（包裹是物流人员签收的），
     * 并且允许收货时补录 / 修改客户寄回的快递公司与单号（传 null 表示保持原值，传空串表示清空）。
     * 状态条件更新 {@code WHERE status = 'P'}，并发重复点击只有一次成功。
     */
    @Transactional(rollbackFor = Exception.class)
    public void confirmReceipt(Long id, String expressCompany, String trackingNo) {
        SysUser me = currentUserService.require();
        if (!canWrite(me) && !UserRole.isLogistics(me.getRole())) {
            throw new BusinessException(ResultCode.FORBIDDEN,
                    "只有物流岗、销售岗或主管级及以上可以确认接收");
        }
        RecycleOrder existing = getExisting(id);
        if (!RecycleStatus.PENDING.equals(existing.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "回收单当前是「" + RecycleStatus.labelOf(existing.getStatus())
                            + "」，只有「待收货」可以确认接收");
        }

        LocalDateTime now = LocalDateTime.now().withNano(0);
        LambdaUpdateWrapper<RecycleOrder> u = Wrappers.<RecycleOrder>lambdaUpdate()
                .eq(RecycleOrder::getId, id)
                .eq(RecycleOrder::getStatus, RecycleStatus.PENDING)
                .set(RecycleOrder::getStatus, RecycleStatus.RECEIVED)
                .set(RecycleOrder::getReceivedTime, now)
                .set(RecycleOrder::getUpdateTime, now);
        if (expressCompany != null) {
            u.set(RecycleOrder::getExpressCompany, blankToNull(expressCompany));
        }
        if (trackingNo != null) {
            u.set(RecycleOrder::getTrackingNo, blankToNull(trackingNo));
        }
        int rows = recycleMapper.update(null, u);
        if (rows == 0) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "回收单状态已变化，请刷新后重试");
        }

        log.info("回收单确认接收: id={} no={} operator={} 快递={} 单号={}",
                id, existing.getRecycleNo(), me.getRealName(), expressCompany, trackingNo);
    }

    /** 删除回收单：仅「已取消」可删，逻辑删除；已收购 / 已退回的单据要留档对账 */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        SysUser me = currentUserService.require();
        requireWriter(me);
        RecycleOrder existing = getExisting(id);
        if (!RecycleStatus.isDeletable(existing.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "只有「已取消」的回收单可以删除，当前状态：" + RecycleStatus.labelOf(existing.getStatus()));
        }
        recycleMapper.deleteById(id);
        log.info("删除回收单: id={} no={} operator={}", id, existing.getRecycleNo(), me.getRealName());
    }

    /* ================= 内部方法 ================= */

    /** 销售岗（销售专员 / 主管）或主管级及以上可以维护回收单 */
    private boolean canWrite(SysUser me) {
        return UserRole.canManage(me.getRole()) || UserRole.isSales(me.getRole());
    }

    private void requireWriter(SysUser me) {
        if (!canWrite(me)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只有销售岗或主管级及以上可以维护回收单");
        }
    }

    private RecycleOrder getExisting(Long id) {
        RecycleOrder o = recycleMapper.selectById(id);
        if (o == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, "回收单不存在或已被删除");
        }
        return o;
    }

    /** 校验成色编码：允许为空，填了就必须是字典里的值 */
    private void validateRequest(RecycleOrderSaveRequest req) {
        if (StringUtils.hasText(req.getItemCondition())
                && !RecycleItemCondition.isValid(req.getItemCondition().trim())) {
            throw new BusinessException(ResultCode.PARAM_INVALID,
                    "成色只能是 MISB（全新未拆）/ OPENED（已拆未摆）/ DISPLAYED（已摆无盒）/ DAMAGED（有损 / 缺件）");
        }
    }

    /** 关联大客户：传了就必须存在（逻辑删除的查不到），返回档案用于补电话 */
    private KeyCustomer resolveCustomer(Long customerId) {
        if (customerId == null) {
            return null;
        }
        KeyCustomer customer = keyCustomerMapper.selectById(customerId);
        if (customer == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "关联的大客户不存在或已被删除");
        }
        return customer;
    }

    /** 客户电话：入参优先，没填时用档案里的兜底 */
    private String phoneOf(String input, KeyCustomer customer) {
        if (StringUtils.hasText(input)) {
            return input.trim();
        }
        return customer == null ? null : blankToNull(customer.getPhone());
    }

    /**
     * 新增时的回收单号：留空生成 {@code RC + yyyyMMdd + 4 位}（含已删除记录取最大号 + 1，
     * 已删单占用过的号不再复用）；手填则校验未删除记录内唯一。
     */
    private String resolveCreateNo(String rawNo) {
        if (StringUtils.hasText(rawNo)) {
            String no = rawNo.trim();
            checkNoUnique(no, null);
            return no;
        }
        String prefix = NO_PREFIX + LocalDate.now().format(NO_DATE);
        int seq = recycleMapper.maxNoSeq(prefix, prefix.length()) + 1;
        return prefix + String.format("%04d", seq);
    }

    /** 单号在未删除记录内唯一（不建物理唯一索引，逻辑删除后允许重新使用手填单号） */
    private void checkNoUnique(String no, Long excludeId) {
        LambdaQueryWrapper<RecycleOrder> w = Wrappers.<RecycleOrder>lambdaQuery()
                .eq(RecycleOrder::getRecycleNo, no);
        if (excludeId != null) {
            w.ne(RecycleOrder::getId, excludeId);
        }
        if (recycleMapper.selectCount(w) > 0) {
            throw new BusinessException(ResultCode.DATA_ALREADY_EXISTS, "回收单号已存在：" + no);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
