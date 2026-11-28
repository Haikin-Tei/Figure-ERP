package com.figureerp.module.logistics.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.figureerp.common.constant.ApplyStatus;
import com.figureerp.common.constant.LogisticsSupplier;
import com.figureerp.common.constant.UserRole;
import com.figureerp.common.dto.ApproveRequest;
import com.figureerp.common.exception.BusinessException;
import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.ResultCode;
import com.figureerp.module.logistics.constant.PriceChangeAction;
import com.figureerp.module.logistics.constant.PriceChangeType;
import com.figureerp.module.logistics.converter.LogisticsPriceConverter;
import com.figureerp.module.logistics.converter.PriceChangeConverter;
import com.figureerp.module.logistics.dto.PriceChangeQuery;
import com.figureerp.module.logistics.dto.PriceChangeSubmitRequest;
import com.figureerp.module.logistics.entity.LogisticsPrice;
import com.figureerp.module.logistics.entity.LogisticsPriceChange;
import com.figureerp.module.logistics.entity.LogisticsPriceChangeItem;
import com.figureerp.module.logistics.mapper.LogisticsPriceChangeItemMapper;
import com.figureerp.module.logistics.mapper.LogisticsPriceChangeMapper;
import com.figureerp.module.logistics.mapper.LogisticsPriceMapper;
import com.figureerp.module.logistics.vo.PriceChangeItemVO;
import com.figureerp.module.logistics.vo.PriceChangeSummaryVO;
import com.figureerp.module.logistics.vo.PriceChangeVO;
import com.figureerp.module.system.entity.SysUser;
import com.figureerp.module.system.mapper.SysUserMapper;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 物流价格的变更审批流。
 * <p>
 * <b>核心约束：价格不能被直接改。</b>所有写操作都先落成一张变更单，
 * 审批通过才真正写进 {@code logistics_price}。原来那 5 个直改接口已经下线 ——
 * 只要还留着「直接改价」的口子，审批就是摆设。
 * <p>
 * <b>提交即下线</b>：变更单一旦提交，涉及的旧价格立刻置为停用，
 * 报价接口（LOG-08 只查启用记录）当场就报不出这一档，直到审批通过写入新价或驳回还原。
 * 这是业务方明确要的口径 —— 宁可短暂报不出价，也不能拿一个「正在改」的旧价去发货。
 * <p>
 * <b>谁能审</b>由提交时算好的 {@code requiredLevel} 决定，而不是审批时按申请人当前角色重算：
 * <ul>
 *   <li>物流专员（level 1）提交 → 2，物流主管或管理级可审；</li>
 *   <li>物流主管（level 2）提交 → 3，只有管理级可审；</li>
 *   <li>管理级（level 3）提交 → 3，由<b>另一名</b>管理级审。</li>
 * </ul>
 * 任何情况下都不能审批自己提交的单。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LogisticsPriceChangeService {

    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    /** 变更单号前缀 */
    private static final String NO_PREFIX = "LPC";

    private static final int STATUS_ENABLED = 1;
    private static final int STATUS_DISABLED = 0;

    private final LogisticsPriceChangeMapper changeMapper;
    private final LogisticsPriceChangeItemMapper itemMapper;
    private final LogisticsPriceMapper priceMapper;
    private final SysUserMapper userMapper;
    private final CurrentUserService currentUserService;

    /* ================= 查询 ================= */

    public PageResult<PriceChangeVO> page(PriceChangeQuery q) {
        SysUser me = requireMaintainer();
        LambdaQueryWrapper<LogisticsPriceChange> w = Wrappers.lambdaQuery();

        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(LogisticsPriceChange::getChangeNo, kw)
                    .or().like(LogisticsPriceChange::getTitle, kw));
        }
        if (StringUtils.hasText(q.getStatus())) {
            w.eq(LogisticsPriceChange::getStatus, q.getStatus().trim());
        }
        if (StringUtils.hasText(q.getChangeType())) {
            w.eq(LogisticsPriceChange::getChangeType, q.getChangeType().trim());
        }
        if (StringUtils.hasText(q.getSupplierCode())) {
            w.eq(LogisticsPriceChange::getSupplierCode, q.getSupplierCode().trim());
        }
        if (Boolean.TRUE.equals(q.getOnlyMine())) {
            w.eq(LogisticsPriceChange::getApplyUserId, me.getId());
        }
        if (Boolean.TRUE.equals(q.getOnlyPendingForMe())) {
            applyPendingForMe(w, me);
        }

        if ("applyAsc".equals(q.getSortBy())) {
            w.orderByAsc(LogisticsPriceChange::getApplyTime).orderByAsc(LogisticsPriceChange::getId);
        } else {
            w.orderByDesc(LogisticsPriceChange::getApplyTime).orderByDesc(LogisticsPriceChange::getId);
        }

        Page<LogisticsPriceChange> page = changeMapper.selectPage(new Page<>(q.getPage(), q.getSize()), w);
        return PageResult.of(page, c -> PriceChangeConverter.toVO(c, canApprove(c, me), canCancel(c, me)));
    }

    /** 详情：单头 + 明细（改前 / 改后对比） */
    public PriceChangeVO detail(Long id) {
        SysUser me = requireMaintainer();
        LogisticsPriceChange c = getExisting(id);
        PriceChangeVO vo = PriceChangeConverter.toVO(c, canApprove(c, me), canCancel(c, me));
        vo.setItems(itemsOf(id).stream().map(PriceChangeConverter::toItemVO).toList());
        return vo;
    }

    /** 统计卡：待审批总数 / 等我审批 / 本月通过 / 本月驳回 */
    public PriceChangeSummaryVO summary() {
        SysUser me = requireMaintainer();

        long total = count(Wrappers.lambdaQuery());
        long pendingTotal = count(Wrappers.<LogisticsPriceChange>lambdaQuery()
                .eq(LogisticsPriceChange::getStatus, ApplyStatus.PENDING));

        LambdaQueryWrapper<LogisticsPriceChange> mine = Wrappers.lambdaQuery();
        applyPendingForMe(mine, me);
        long pendingForMe = count(mine);

        LocalDateTime monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay();
        long approved = count(Wrappers.<LogisticsPriceChange>lambdaQuery()
                .eq(LogisticsPriceChange::getStatus, ApplyStatus.APPROVED)
                .ge(LogisticsPriceChange::getApproveTime, monthStart));
        long rejected = count(Wrappers.<LogisticsPriceChange>lambdaQuery()
                .eq(LogisticsPriceChange::getStatus, ApplyStatus.REJECTED)
                .ge(LogisticsPriceChange::getApproveTime, monthStart));

        return new PriceChangeSummaryVO(total, pendingTotal, pendingForMe, approved, rejected);
    }

    /** 字典：变更类型 / 状态 / 明细动作 */
    public Map<String, Object> dicts() {
        requireMaintainer();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("changeTypes", PriceChangeType.dict());
        data.put("statuses", ApplyStatus.dict());
        data.put("actions", PriceChangeAction.dict());
        return data;
    }

    /**
     * 价格列表用：查出「正在变更中」的价格，让列表能标出「变更待审」。
     * <p>
     * 不标的话，用户只看到某条价格变成「停用」，会以为是别人手工停的，找不到原因。
     *
     * @return priceId → 正在走审批的那张变更单
     */
    public Map<Long, LogisticsPriceChange> pendingChangeByPrice() {
        List<LogisticsPriceChange> pending = changeMapper.selectList(
                Wrappers.<LogisticsPriceChange>lambdaQuery()
                        .eq(LogisticsPriceChange::getStatus, ApplyStatus.PENDING));
        if (pending.isEmpty()) {
            return Map.of();
        }
        Map<Long, LogisticsPriceChange> changeById = pending.stream()
                .collect(Collectors.toMap(LogisticsPriceChange::getId, c -> c));
        List<LogisticsPriceChangeItem> items = itemMapper.selectList(
                Wrappers.<LogisticsPriceChangeItem>lambdaQuery()
                        .in(LogisticsPriceChangeItem::getChangeId, changeById.keySet())
                        .isNotNull(LogisticsPriceChangeItem::getPriceId));

        Map<Long, LogisticsPriceChange> result = new HashMap<>();
        for (LogisticsPriceChangeItem item : items) {
            result.putIfAbsent(item.getPriceId(), changeById.get(item.getChangeId()));
        }
        return result;
    }

    /* ================= 提交 ================= */

    /**
     * 提交一张变更单：校验 → 落单 → 立即停用涉及的旧价。
     * <p>
     * 不在这里改任何价格字段，只有 {@code status} 被置 0 —— 真正的写入发生在审批通过时。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long submit(PriceChangeSubmitRequest req) {
        SysUser me = requireMaintainer();

        String type = req.getChangeType() == null ? null : req.getChangeType().trim();
        if (!PriceChangeType.isValid(type)) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "变更类型不合法");
        }
        List<PriceChangeSubmitRequest.Item> items = req.getItems();
        if (items == null || items.isEmpty()) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "请至少提交一条价格变更");
        }

        // 一张单只针对同一供应商 + 同一出发地，否则摘要概括不出来，审批人也难判断
        String supplierCode = trim(items.get(0).getSupplierCode());
        String originProvince = trim(items.get(0).getOriginProvince());
        String originCity = trim(items.get(0).getOriginCity());
        String originDistrict = trim(items.get(0).getOriginDistrict());
        for (PriceChangeSubmitRequest.Item item : items) {
            if (!Objects.equals(supplierCode, trim(item.getSupplierCode()))
                    || !Objects.equals(originProvince, trim(item.getOriginProvince()))
                    || !Objects.equals(originCity, trim(item.getOriginCity()))) {
                throw new BusinessException(ResultCode.PARAM_INVALID,
                        "一张变更单只能针对同一供应商与同一出发地，跨供应商请分开提交");
            }
        }
        if (!LogisticsSupplier.isValid(supplierCode)) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "不支持的物流供应商：" + supplierCode);
        }

        List<LogisticsPriceChangeItem> rows = new ArrayList<>(items.size());
        for (PriceChangeSubmitRequest.Item item : items) {
            rows.add(buildItem(item, type));
        }
        checkNoPendingConflict(rows);

        int requiredLevel = requiredLevelOf(me);
        ensureApproverExists(me, requiredLevel);

        LogisticsPriceChange change = new LogisticsPriceChange();
        change.setChangeNo(nextNo());
        change.setChangeType(type);
        change.setSupplierCode(supplierCode);
        change.setOriginProvince(originProvince);
        change.setOriginCity(originCity);
        change.setOriginDistrict(originDistrict);
        change.setItemCount(rows.size());
        change.setTitle(buildTitle(type, supplierCode, originProvince, originCity, originDistrict, rows));
        change.setReason(trimToNull(req.getReason()));
        change.setStatus(ApplyStatus.PENDING);
        change.setRequiredLevel(requiredLevel);
        change.setApplyUserId(me.getId());
        change.setApplyUserName(me.getRealName());
        change.setApplyRole(me.getRole());
        change.setApplyTime(LocalDateTime.now().withNano(0));
        changeMapper.insert(change);

        for (LogisticsPriceChangeItem row : rows) {
            row.setChangeId(change.getId());
            itemMapper.insert(row);
        }

        suspendPrices(rows);

        log.info("提交物流价格变更: no={} type={} items={} 申请人={}({}) 需 {}{} 审批",
                change.getChangeNo(), type, rows.size(), me.getRealName(), me.getRole(),
                requiredLevel, requiredLevel >= UserRole.LEVEL_ADMIN ? " 级（管理级）" : " 级（物流主管）");
        return change.getId();
    }

    /* ================= 审批 / 撤销 ================= */

    @Transactional(rollbackFor = Exception.class)
    public void approve(Long id, ApproveRequest req) {
        SysUser me = requireMaintainer();
        LogisticsPriceChange change = getExisting(id);

        if (!ApplyStatus.PENDING.equals(change.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "这张变更单已处理，请刷新后查看");
        }
        if (Objects.equals(change.getApplyUserId(), me.getId())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "不能审批自己提交的变更单，请交给其他审批人");
        }
        if (!canApprove(change, me)) {
            throw new BusinessException(ResultCode.FORBIDDEN,
                    "这张变更单需要" + PriceChangeConverter.requiredLevelText(change.getRequiredLevel()) + "，当前账号无权审批");
        }

        boolean pass = ApplyStatus.APPROVED.equals(req.getResult());
        if (!pass && !StringUtils.hasText(req.getRemark())) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "驳回时请填写驳回原因");
        }

        // 带 status 条件更新，并发下第二个人会拿到 0 行
        int rows = changeMapper.update(null, Wrappers.<LogisticsPriceChange>lambdaUpdate()
                .eq(LogisticsPriceChange::getId, id)
                .eq(LogisticsPriceChange::getStatus, ApplyStatus.PENDING)
                .set(LogisticsPriceChange::getStatus, req.getResult())
                .set(LogisticsPriceChange::getApproveUserId, me.getId())
                .set(LogisticsPriceChange::getApproveUserName, me.getRealName())
                .set(LogisticsPriceChange::getApproveTime, LocalDateTime.now().withNano(0))
                .set(LogisticsPriceChange::getApproveRemark, trimToNull(req.getRemark())));
        if (rows == 0) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "单据已被其他人处理，请刷新后查看最新状态");
        }

        List<LogisticsPriceChangeItem> items = itemsOf(id);
        if (pass) {
            applyPrices(items);
        } else {
            revertPrices(items);
        }

        log.info("审批物流价格变更: no={} 结果={} 审批人={}", change.getChangeNo(),
                ApplyStatus.labelOf(req.getResult()), me.getRealName());
    }

    /** 申请人撤销自己的待审批单，并把旧价的状态还原 */
    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long id) {
        SysUser me = requireMaintainer();
        LogisticsPriceChange change = getExisting(id);

        if (!ApplyStatus.PENDING.equals(change.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "只有待审批的单可以撤销");
        }
        if (!Objects.equals(change.getApplyUserId(), me.getId())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只能撤销自己提交的变更单");
        }

        int rows = changeMapper.update(null, Wrappers.<LogisticsPriceChange>lambdaUpdate()
                .eq(LogisticsPriceChange::getId, id)
                .eq(LogisticsPriceChange::getStatus, ApplyStatus.PENDING)
                .set(LogisticsPriceChange::getStatus, ApplyStatus.CANCELLED));
        if (rows == 0) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "单据已被处理，请刷新后查看最新状态");
        }

        revertPrices(itemsOf(id));
        log.info("撤销物流价格变更: no={} 申请人={}", change.getChangeNo(), me.getRealName());
    }

    /* ================= 明细构建 ================= */

    private LogisticsPriceChangeItem buildItem(PriceChangeSubmitRequest.Item item, String type) {
        String action = trim(item.getAction());
        if (!PriceChangeAction.isValid(action)) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "变更动作不合法：" + action);
        }

        LogisticsPriceChangeItem row = new LogisticsPriceChangeItem();
        row.setAction(action);
        row.setSupplierCode(trim(item.getSupplierCode()));
        row.setOriginProvince(trim(item.getOriginProvince()));
        row.setOriginCity(trim(item.getOriginCity()));
        row.setOriginDistrict(trimToNull(item.getOriginDistrict()));
        row.setDestProvince(trim(item.getDestProvince()));
        row.setDestCity(trimToNull(item.getDestCity()));

        LogisticsPrice existing = null;
        if (!PriceChangeAction.CREATE.equals(action)) {
            if (item.getPriceId() == null) {
                throw new BusinessException(ResultCode.PARAM_INVALID, "修改 / 删除 / 启停必须指定价格 id");
            }
            existing = priceMapper.selectById(item.getPriceId());
            if (existing == null) {
                throw new BusinessException(ResultCode.DATA_NOT_FOUND, "价格记录不存在或已被删除，请刷新后重试");
            }
            row.setPriceId(existing.getId());
            row.setBeforeFirstWeight(existing.getFirstWeight());
            row.setBeforeFirstPrice(existing.getFirstPrice());
            row.setBeforeAdditionalWeight(existing.getAdditionalWeight());
            row.setBeforeAdditionalPrice(existing.getAdditionalPrice());
            row.setBeforeEstimatedDays(existing.getEstimatedDays());
            row.setBeforeStatus(existing.getStatus());
            row.setBeforeRemark(existing.getRemark());
            row.setBeforeDestProvince(existing.getDestProvince());
            row.setBeforeDestCity(existing.getDestCity());
            // 路线以提交上来的值为准：允许顺手把录错的目的地改对，这条改动也要能被识别成有效变更
        }

        switch (action) {
            case PriceChangeAction.DELETE -> {
                // 只存 before 供详情展示，after 不落库
            }
            case PriceChangeAction.STATUS -> {
                Integer target = item.getStatus();
                if (!Integer.valueOf(STATUS_ENABLED).equals(target) && !Integer.valueOf(STATUS_DISABLED).equals(target)) {
                    throw new BusinessException(ResultCode.PARAM_INVALID, "启停变更请指定目标状态（0 或 1）");
                }
                if (Objects.equals(existing.getStatus(), target)) {
                    throw new BusinessException(ResultCode.PARAM_INVALID,
                            "该价格当前已是" + (target == 1 ? "启用" : "停用") + "状态，无需变更");
                }
                row.setStatus(target);
                // 价格字段照抄现有值，详情里能完整展示这一条
                row.setFirstWeight(existing.getFirstWeight());
                row.setFirstPrice(existing.getFirstPrice());
                row.setAdditionalWeight(existing.getAdditionalWeight());
                row.setAdditionalPrice(existing.getAdditionalPrice());
                row.setEstimatedDays(existing.getEstimatedDays());
                row.setRemark(existing.getRemark());
            }
            case PriceChangeAction.UPDATE -> {
                requirePrices(item);
                row.setFirstWeight(orDefault(item.getFirstWeight(), existing.getFirstWeight(), BigDecimal.ONE));
                row.setFirstPrice(item.getFirstPrice());
                row.setAdditionalWeight(orDefault(item.getAdditionalWeight(), existing.getAdditionalWeight(), BigDecimal.ONE));
                row.setAdditionalPrice(item.getAdditionalPrice());
                row.setEstimatedDays(item.getEstimatedDays());
                // 没传状态就沿用原状态 —— 提交时旧价被临时停用了，通过后要恢复成原来的开关
                row.setStatus(item.getStatus() == null ? existing.getStatus() : item.getStatus());
                row.setRemark(trimToNull(item.getRemark()));
                validatePrices(row);
                if (!hasAnyChange(row)) {
                    throw new BusinessException(ResultCode.PARAM_INVALID,
                            "「" + LogisticsPriceConverter.destLabel(row.getDestProvince(), row.getDestCity())
                                    + "」未做任何修改，无需提交变更");
                }
            }
            case PriceChangeAction.CREATE -> {
                requirePrices(item);
                row.setFirstWeight(orDefault(item.getFirstWeight(), null, BigDecimal.ONE));
                row.setFirstPrice(item.getFirstPrice());
                row.setAdditionalWeight(orDefault(item.getAdditionalWeight(), null, BigDecimal.ONE));
                row.setAdditionalPrice(item.getAdditionalPrice());
                row.setEstimatedDays(item.getEstimatedDays());
                row.setStatus(item.getStatus() == null ? STATUS_ENABLED : item.getStatus());
                row.setRemark(trimToNull(item.getRemark()));
                validatePrices(row);

                LogisticsPrice same = findSameKey(row);
                if (same != null) {
                    throw new BusinessException(ResultCode.DATA_ALREADY_EXISTS,
                            "「" + LogisticsPriceConverter.destLabel(row.getDestProvince(), row.getDestCity())
                                    + "」已有价格，请改用「修改」提交");
                }
            }
            default -> throw new BusinessException(ResultCode.PARAM_INVALID, "变更动作不合法：" + action);
        }
        return row;
    }

    private void requirePrices(PriceChangeSubmitRequest.Item item) {
        if (item.getFirstPrice() == null || item.getAdditionalPrice() == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "请填写完整的首重价与续重价");
        }
    }

    private void validatePrices(LogisticsPriceChangeItem row) {
        if (row.getFirstPrice() == null || row.getAdditionalPrice() == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "请填写完整的首重价与续重价");
        }
        if (row.getFirstPrice().signum() < 0 || row.getAdditionalPrice().signum() < 0) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "首重价与续重价不能为负数");
        }
        if (row.getFirstWeight() == null || row.getFirstWeight().signum() <= 0
                || row.getAdditionalWeight() == null || row.getAdditionalWeight().signum() <= 0) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "首重与续重重量必须大于 0");
        }
    }

    /** 修改动作是否真的改了东西：全都没变就不该产生一张单 */
    private boolean hasAnyChange(LogisticsPriceChangeItem row) {
        return differs(row.getBeforeFirstPrice(), row.getFirstPrice())
                || differs(row.getBeforeAdditionalPrice(), row.getAdditionalPrice())
                || differs(row.getBeforeFirstWeight(), row.getFirstWeight())
                || differs(row.getBeforeAdditionalWeight(), row.getAdditionalWeight())
                || !Objects.equals(row.getBeforeEstimatedDays(), row.getEstimatedDays())
                || !Objects.equals(row.getBeforeStatus(), row.getStatus())
                || !Objects.equals(trim(row.getBeforeRemark()), trim(row.getRemark()))
                || !Objects.equals(trim(row.getBeforeDestProvince()), trim(row.getDestProvince()))
                || !Objects.equals(trim(row.getBeforeDestCity()), trim(row.getDestCity()));
    }

    private boolean differs(BigDecimal before, BigDecimal after) {
        if (before == null && after == null) {
            return false;
        }
        if (before == null || after == null) {
            return true;
        }
        return before.compareTo(after) != 0;
    }

    /**
     * 同一条价格同时只能有一张待审批的单。
     * <p>
     * 不挡的话会出现：A 提交了 12 → 15，B 又提交 12 → 18，两张都通过时后者覆盖前者，
     * 但 A 的审批人以为自己批的是最终价。新增路线也要挡，否则两张单都 insert 出重复行。
     */
    private void checkNoPendingConflict(List<LogisticsPriceChangeItem> rows) {
        List<Long> pendingIds = changeMapper.selectList(Wrappers.<LogisticsPriceChange>lambdaQuery()
                        .eq(LogisticsPriceChange::getStatus, ApplyStatus.PENDING))
                .stream().map(LogisticsPriceChange::getId).toList();
        if (pendingIds.isEmpty()) {
            return;
        }
        List<LogisticsPriceChangeItem> pendingItems = itemMapper.selectList(
                Wrappers.<LogisticsPriceChangeItem>lambdaQuery()
                        .in(LogisticsPriceChangeItem::getChangeId, pendingIds));

        Set<Long> pendingPriceIds = pendingItems.stream()
                .map(LogisticsPriceChangeItem::getPriceId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        for (LogisticsPriceChangeItem row : rows) {
            if (row.getPriceId() != null && pendingPriceIds.contains(row.getPriceId())) {
                throw new BusinessException(ResultCode.PARAM_INVALID,
                        "「" + LogisticsPriceConverter.destLabel(row.getDestProvince(), row.getDestCity())
                                + "」已有待审批的变更，请等审批完成或撤销原单后再提交");
            }
            // 新增：同一路线（供应商 + 出发地 + 目的地）不能在两张待审单里同时新建
            if (PriceChangeAction.CREATE.equals(row.getAction())) {
                String key = routeKey(row);
                boolean duplicated = pendingItems.stream()
                        .filter(i -> PriceChangeAction.CREATE.equals(i.getAction()))
                        .anyMatch(i -> key.equals(routeKey(i)));
                if (duplicated) {
                    throw new BusinessException(ResultCode.PARAM_INVALID,
                            "「" + LogisticsPriceConverter.destLabel(row.getDestProvince(), row.getDestCity())
                                    + "」正在另一张待审批的单里新增，请等那张单处理完");
                }
            }
        }
    }

    private String routeKey(LogisticsPriceChangeItem i) {
        return i.getSupplierCode() + "|" + i.getOriginProvince() + "|" + i.getOriginCity()
                + "|" + i.getDestProvince() + "|" + (i.getDestCity() == null ? "" : i.getDestCity());
    }

    /* ================= 落库 / 还原 ================= */

    /** 提交即下线：把涉及的旧价全部置为停用，报价当场报不出这一档 */
    private void suspendPrices(List<LogisticsPriceChangeItem> rows) {
        for (LogisticsPriceChangeItem row : rows) {
            if (row.getPriceId() == null) {
                continue;
            }
            priceMapper.update(null, Wrappers.<LogisticsPrice>lambdaUpdate()
                    .eq(LogisticsPrice::getId, row.getPriceId())
                    .set(LogisticsPrice::getStatus, STATUS_DISABLED));
        }
    }

    /** 审批通过：按动作逐条落到 logistics_price */
    private void applyPrices(List<LogisticsPriceChangeItem> items) {
        for (LogisticsPriceChangeItem item : items) {
            switch (item.getAction()) {
                case PriceChangeAction.CREATE -> {
                    LogisticsPrice price = new LogisticsPrice();
                    price.setSupplierCode(item.getSupplierCode());
                    price.setOriginProvince(item.getOriginProvince());
                    price.setOriginCity(item.getOriginCity());
                    price.setOriginDistrict(item.getOriginDistrict() == null ? "" : item.getOriginDistrict());
                    price.setDestProvince(item.getDestProvince());
                    price.setDestCity(item.getDestCity());
                    price.setFirstWeight(item.getFirstWeight());
                    price.setFirstPrice(item.getFirstPrice());
                    price.setAdditionalWeight(item.getAdditionalWeight());
                    price.setAdditionalPrice(item.getAdditionalPrice());
                    price.setEstimatedDays(item.getEstimatedDays());
                    price.setStatus(item.getStatus() == null ? STATUS_ENABLED : item.getStatus());
                    price.setRemark(item.getRemark());
                    priceMapper.insert(price);
                    // 回写新 id，下次详情里能看到这条变成了哪条价格
                    itemMapper.update(null, Wrappers.<LogisticsPriceChangeItem>lambdaUpdate()
                            .eq(LogisticsPriceChangeItem::getId, item.getId())
                            .set(LogisticsPriceChangeItem::getPriceId, price.getId()));
                }
                case PriceChangeAction.UPDATE -> priceMapper.update(null, Wrappers.<LogisticsPrice>lambdaUpdate()
                        .eq(LogisticsPrice::getId, item.getPriceId())
                        .set(LogisticsPrice::getSupplierCode, item.getSupplierCode())
                        .set(LogisticsPrice::getOriginProvince, item.getOriginProvince())
                        .set(LogisticsPrice::getOriginCity, item.getOriginCity())
                        .set(LogisticsPrice::getOriginDistrict, item.getOriginDistrict() == null ? "" : item.getOriginDistrict())
                        .set(LogisticsPrice::getDestProvince, item.getDestProvince())
                        .set(LogisticsPrice::getDestCity, item.getDestCity())
                        .set(LogisticsPrice::getFirstWeight, item.getFirstWeight())
                        .set(LogisticsPrice::getFirstPrice, item.getFirstPrice())
                        .set(LogisticsPrice::getAdditionalWeight, item.getAdditionalWeight())
                        .set(LogisticsPrice::getAdditionalPrice, item.getAdditionalPrice())
                        .set(LogisticsPrice::getEstimatedDays, item.getEstimatedDays())
                        .set(LogisticsPrice::getStatus, item.getStatus() == null ? STATUS_ENABLED : item.getStatus())
                        .set(LogisticsPrice::getRemark, item.getRemark())
                        .set(LogisticsPrice::getUpdateTime, LocalDateTime.now()));
                case PriceChangeAction.DELETE -> priceMapper.deleteById(item.getPriceId());
                case PriceChangeAction.STATUS -> priceMapper.update(null, Wrappers.<LogisticsPrice>lambdaUpdate()
                        .eq(LogisticsPrice::getId, item.getPriceId())
                        .set(LogisticsPrice::getStatus, item.getStatus())
                        .set(LogisticsPrice::getUpdateTime, LocalDateTime.now()));
                default -> log.warn("未知的变更动作，跳过: {}", item.getAction());
            }
        }
    }

    /** 驳回 / 撤销：把被临时停用的旧价还原成提交前的开关状态 */
    private void revertPrices(List<LogisticsPriceChangeItem> items) {
        for (LogisticsPriceChangeItem item : items) {
            if (item.getPriceId() == null || item.getBeforeStatus() == null) {
                continue;
            }
            priceMapper.update(null, Wrappers.<LogisticsPrice>lambdaUpdate()
                    .eq(LogisticsPrice::getId, item.getPriceId())
                    .set(LogisticsPrice::getStatus, item.getBeforeStatus())
                    .set(LogisticsPrice::getUpdateTime, LocalDateTime.now()));
        }
    }

    /* ================= 权限与规则 ================= */

    /**
     * 只有物流岗（专员 / 主管）与管理级能进这个模块。
     * <p>
     * 不能直接用 {@code requireManager}：物流专员是执行级，但价格变更正是他发起的，
     * 用层级判断会把他挡在门外。
     */
    private SysUser requireMaintainer() {
        SysUser me = currentUserService.require();
        if (!UserRole.isLogistics(me.getRole()) && !UserRole.isAdmin(me.getRole())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只有物流岗与管理层可以维护物流价格");
        }
        return me;
    }

    /** 提交人层级 + 1，封顶 3：专员 → 2，主管 → 3，管理级 → 3（另一个人审） */
    private int requiredLevelOf(SysUser me) {
        return Math.min(UserRole.levelOf(me.getRole()) + 1, UserRole.LEVEL_ADMIN);
    }

    /**
     * 能不能审这张单。规则集中在这一处，{@code canApprove} 出参与 {@code approve} 接口共用。
     */
    public boolean canApprove(LogisticsPriceChange change, SysUser me) {
        if (!ApplyStatus.PENDING.equals(change.getStatus())) {
            return false;
        }
        if (Objects.equals(change.getApplyUserId(), me.getId())) {
            return false;
        }
        int myLevel = UserRole.levelOf(me.getRole());
        if (myLevel >= UserRole.LEVEL_ADMIN) {
            return true;
        }
        int required = change.getRequiredLevel() == null ? UserRole.LEVEL_ADMIN : change.getRequiredLevel();
        if (required >= UserRole.LEVEL_ADMIN) {
            return false;
        }
        // required = 2：只认物流主管，其他部门主管不能审物流的价
        return UserRole.isLogisticsManager(me.getRole());
    }

    private boolean canCancel(LogisticsPriceChange change, SysUser me) {
        return ApplyStatus.PENDING.equals(change.getStatus())
                && Objects.equals(change.getApplyUserId(), me.getId());
    }

    /**
     * 提交前先确认「有人能审」。
     * <p>
     * 不预检就会出现：单子提交成功、旧价已经下线，但系统里根本没有第二个够层级的人，
     * 这张单永远停在待审批，那条路线的运费也就永远报不出来。
     */
    private void ensureApproverExists(SysUser me, int requiredLevel) {
        List<String> roles = new ArrayList<>();
        if (requiredLevel < UserRole.LEVEL_ADMIN) {
            roles.add(UserRole.LOGISTICS_MANAGER.getCode());
        }
        roles.addAll(UserRole.adminCodes());

        Long count = userMapper.selectCount(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getStatus, STATUS_ENABLED)
                .in(SysUser::getRole, roles)
                .ne(SysUser::getId, me.getId()));
        if (count != null && count > 0) {
            return;
        }
        String message = requiredLevel >= UserRole.LEVEL_ADMIN
                ? "系统里没有第二名管理级账号可以审批，请先在「员工维护」中添加一名总经理后再提交"
                : "系统里没有物流主管或管理级账号可以审批，请先联系管理员添加审批人";
        throw new BusinessException(ResultCode.PARAM_INVALID, message);
    }

    /** 列表筛「待我审批」：条件必须与 {@link #canApprove} 保持一致 */
    private void applyPendingForMe(LambdaQueryWrapper<LogisticsPriceChange> w, SysUser me) {
        w.eq(LogisticsPriceChange::getStatus, ApplyStatus.PENDING)
                .ne(LogisticsPriceChange::getApplyUserId, me.getId());
        if (UserRole.isAdmin(me.getRole())) {
            // 管理级：物流主管提的（2）和另一名管理级提的（3）都能审
            w.le(LogisticsPriceChange::getRequiredLevel, UserRole.LEVEL_ADMIN);
        } else if (UserRole.isLogisticsManager(me.getRole())) {
            w.eq(LogisticsPriceChange::getRequiredLevel, UserRole.LEVEL_STAFF + 1);
        } else {
            // 物流专员没有审批权
            w.apply("1 = 0");
        }
    }

    /* ================= 内部工具 ================= */

    private long count(LambdaQueryWrapper<LogisticsPriceChange> w) {
        Long c = changeMapper.selectCount(w);
        return c == null ? 0 : c;
    }

    private LogisticsPriceChange getExisting(Long id) {
        LogisticsPriceChange change = changeMapper.selectById(id);
        if (change == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, "变更单不存在或已被删除");
        }
        return change;
    }

    private List<LogisticsPriceChangeItem> itemsOf(Long changeId) {
        return itemMapper.selectList(Wrappers.<LogisticsPriceChangeItem>lambdaQuery()
                .eq(LogisticsPriceChangeItem::getChangeId, changeId)
                .orderByAsc(LogisticsPriceChangeItem::getId));
    }

    /** 单号：LPC + yyyyMMdd + 4 位，同一天从 0001 起，撞号往后找 */
    private String nextNo() {
        String prefix = NO_PREFIX + LocalDate.now().format(NO_DATE);
        for (int seq = 1; seq <= 9999; seq++) {
            String candidate = prefix + String.format("%04d", seq);
            if (changeMapper.selectCount(Wrappers.<LogisticsPriceChange>lambdaQuery()
                    .eq(LogisticsPriceChange::getChangeNo, candidate)) == 0) {
                return candidate;
            }
        }
        throw new BusinessException(ResultCode.BUSINESS_ERROR, "当日变更单号已用尽，请联系管理员");
    }

    private String buildTitle(String type, String supplierCode, String originProvince, String originCity,
                              String originDistrict, List<LogisticsPriceChangeItem> rows) {
        String supplier = LogisticsSupplier.labelOf(supplierCode);
        String origin = LogisticsPriceConverter.originLabel(originProvince, originCity, originDistrict);

        if (PriceChangeType.BATCH.equals(type)) {
            return supplier + " · " + origin + " → 全国 " + rows.size() + " 条";
        }
        LogisticsPriceChangeItem first = rows.get(0);
        String dest = LogisticsPriceConverter.destLabel(first.getDestProvince(), first.getDestCity());
        if (PriceChangeType.TOGGLE_STATUS.equals(type)) {
            return supplier + " · " + dest + (Integer.valueOf(STATUS_ENABLED).equals(first.getStatus()) ? " 启用" : " 停用");
        }
        if (PriceChangeType.SINGLE_DELETE.equals(type)) {
            return supplier + " · " + origin + " → " + dest + "（删价）";
        }
        if (rows.size() > 1) {
            return supplier + " · " + origin + " → " + dest + " 等 " + rows.size() + " 条";
        }
        return supplier + " · " + origin + " → " + dest;
    }

    private LogisticsPrice findSameKey(LogisticsPriceChangeItem item) {
        LambdaQueryWrapper<LogisticsPrice> w = Wrappers.<LogisticsPrice>lambdaQuery()
                .eq(LogisticsPrice::getSupplierCode, item.getSupplierCode())
                .eq(LogisticsPrice::getOriginProvince, item.getOriginProvince())
                .eq(LogisticsPrice::getOriginCity, item.getOriginCity())
                .eq(LogisticsPrice::getDestProvince, item.getDestProvince());
        if (StringUtils.hasText(item.getDestCity())) {
            w.eq(LogisticsPrice::getDestCity, item.getDestCity().trim());
        } else {
            w.and(x -> x.isNull(LogisticsPrice::getDestCity).or().eq(LogisticsPrice::getDestCity, ""));
        }
        w.last("LIMIT 1");
        return priceMapper.selectOne(w);
    }

    private static BigDecimal orDefault(BigDecimal value, BigDecimal fallback, BigDecimal last) {
        if (value != null) {
            return value;
        }
        return fallback == null ? last : fallback;
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
