package com.figureerp.module.stock.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.figureerp.common.constant.UserRole;
import com.figureerp.common.exception.BusinessException;
import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.ResultCode;
import com.figureerp.module.product.entity.FigureProduct;
import com.figureerp.module.product.mapper.FigureProductMapper;
import com.figureerp.module.stock.converter.InboundStatus;
import com.figureerp.module.stock.converter.InboundType;
import com.figureerp.module.stock.converter.StockDirection;
import com.figureerp.module.stock.converter.TransferConverter;
import com.figureerp.module.stock.converter.TransferStatus;
import com.figureerp.module.stock.dto.TransferApproveRequest;
import com.figureerp.module.stock.dto.TransferItemRequest;
import com.figureerp.module.stock.dto.TransferQuery;
import com.figureerp.module.stock.dto.TransferSaveRequest;
import com.figureerp.module.stock.entity.InboundItem;
import com.figureerp.module.stock.entity.InboundOrder;
import com.figureerp.module.stock.entity.Shelf;
import com.figureerp.module.stock.entity.Stock;
import com.figureerp.module.stock.entity.TransferItem;
import com.figureerp.module.stock.entity.TransferOrder;
import com.figureerp.module.stock.entity.Warehouse;
import com.figureerp.module.stock.mapper.InboundItemMapper;
import com.figureerp.module.stock.mapper.InboundOrderMapper;
import com.figureerp.module.stock.mapper.ShelfMapper;
import com.figureerp.module.stock.mapper.TransferItemMapper;
import com.figureerp.module.stock.mapper.TransferOrderMapper;
import com.figureerp.module.stock.mapper.WarehouseMapper;
import com.figureerp.module.stock.vo.TransferOrderVO;
import com.figureerp.module.stock.vo.TransferSummaryVO;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 转储记录的查询与维护（库存管理 → 转储）。
 * <p>
 * 转储 = 库位之间的库存搬家：源库位减、目标库位加，库存总量不变。
 * 典型场景是「上海库某件外箱破损 → 转到上海退货库」，或者往外地仓调货。
 * <p>
 * 业务规则：
 * <ul>
 *   <li>审批流（v2.38 起）：新建落 W 待审核，不动库存、不写台账；主管级及以上审核，
 *       通过 → A 转储中，驳回 → R 已驳回（必须填原因）；</li>
 *   <li>转储完成：物流岗（物流专员 / 物流主管）或管理级（管理员 / 总经理）操作，
 *       A → C，此时才校验并扣减源库位、增加目标库位、按实际均价重算成本，
 *       并往 inbound_order 补「转储出 / 转储入」两条只读记录；</li>
 *   <li>源与目标不能是同一个库位（同仓库 + 同货架），否则等于白转；</li>
 *   <li>成本按源库位加权均价结转，明细上记死这个单价（申请 / 审核阶段为预估），
 *       作废时按同一金额回滚；</li>
 *   <li>作废：A 阶段作废不动库存；C 阶段作废要求目标库位还有这么多货，
 *       被下游出库 / 转走了就先处理下游（避免凭空造库存），并把台账两条一并置为已作废。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TransferService {

    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final String NO_PREFIX = "ZZ";

    /** 转储在出入库台账里生成的备注前缀 */
    private static final String FLOW_REMARK = "由转储单 %s 自动生成";

    private final TransferOrderMapper orderMapper;
    private final TransferItemMapper itemMapper;
    private final InboundOrderMapper inboundOrderMapper;
    private final InboundItemMapper inboundItemMapper;
    private final WarehouseMapper warehouseMapper;
    private final ShelfMapper shelfMapper;
    private final FigureProductMapper productMapper;
    private final CurrentUserService currentUserService;
    private final StockService stockService;

    /* ================= 查询 ================= */

    public PageResult<TransferOrderVO> page(TransferQuery q) {
        LambdaQueryWrapper<TransferOrder> w = Wrappers.lambdaQuery();

        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            Set<Long> itemOrderIds = findOrderIdsByProductName(kw);
            w.and(x -> x.like(TransferOrder::getTransferNo, kw)
                    .or().like(TransferOrder::getOperator, kw)
                    .or().like(TransferOrder::getRemark, kw)
                    .or(!itemOrderIds.isEmpty(), y -> y.in(TransferOrder::getId, itemOrderIds)));
        }
        if (q.getFromWarehouseId() != null) {
            w.eq(TransferOrder::getFromWarehouseId, q.getFromWarehouseId());
        }
        if (q.getToWarehouseId() != null) {
            w.eq(TransferOrder::getToWarehouseId, q.getToWarehouseId());
        }
        if (StringUtils.hasText(q.getStatus())) {
            w.eq(TransferOrder::getStatus, q.getStatus());
        }
        if (q.getStartDate() != null) {
            w.ge(TransferOrder::getTransferTime, q.getStartDate().atStartOfDay());
        }
        if (q.getEndDate() != null) {
            w.lt(TransferOrder::getTransferTime, q.getEndDate().plusDays(1).atStartOfDay());
        }

        // 转储时间倒序；同一天按 id 倒序，保证翻页顺序稳定
        w.orderByDesc(TransferOrder::getTransferTime).orderByDesc(TransferOrder::getId);

        Page<TransferOrder> page = orderMapper.selectPage(new Page<>(q.getPage(), q.getSize()), w);
        List<TransferOrder> records = page.getRecords();

        Map<Long, List<TransferItem>> itemsByOrder = loadItems(records);
        Map<Long, Warehouse> warehouses = loadWarehouses(records);
        Map<Long, Shelf> shelves = loadShelves(records);

        return PageResult.of(page, o -> TransferConverter.toVO(o,
                warehouses.get(o.getFromWarehouseId()),
                o.getFromShelfId() == null ? null : shelves.get(o.getFromShelfId()),
                warehouses.get(o.getToWarehouseId()),
                o.getToShelfId() == null ? null : shelves.get(o.getToShelfId()),
                itemsByOrder.getOrDefault(o.getId(), List.of()),
                false));
    }

    public TransferOrderVO detail(Long id) {
        TransferOrder order = getExisting(id);
        List<TransferItem> items = listItems(id);
        return TransferConverter.toVO(order,
                warehouseMapper.selectById(order.getFromWarehouseId()),
                order.getFromShelfId() == null ? null : shelfMapper.selectById(order.getFromShelfId()),
                warehouseMapper.selectById(order.getToWarehouseId()),
                order.getToShelfId() == null ? null : shelfMapper.selectById(order.getToShelfId()),
                items, true);
    }

    /** 顶部统计卡：全量单数 + 待审核 / 转储中单数 + 本月已转储的单数 / 件数 / 成本 */
    public TransferSummaryVO summary() {
        TransferSummaryVO vo = new TransferSummaryVO();
        vo.setTotalCount(orderMapper.selectCount(Wrappers.<TransferOrder>lambdaQuery()));
        vo.setPendingCount(orderMapper.selectCount(Wrappers.<TransferOrder>lambdaQuery()
                .eq(TransferOrder::getStatus, TransferStatus.WAITING_AUDIT)));
        vo.setInTransitCount(orderMapper.selectCount(Wrappers.<TransferOrder>lambdaQuery()
                .eq(TransferOrder::getStatus, TransferStatus.IN_TRANSIT)));

        LocalDateTime monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay();
        LocalDateTime nextMonthStart = monthStart.plusMonths(1);
        // 本月口径按「转储完成时间」归属；旧数据（complete_time 为空）回退看转储时间
        List<TransferOrder> monthly = orderMapper.selectList(Wrappers.<TransferOrder>lambdaQuery()
                .eq(TransferOrder::getStatus, TransferStatus.CONFIRMED)
                .and(w -> w.ge(TransferOrder::getCompleteTime, monthStart)
                        .lt(TransferOrder::getCompleteTime, nextMonthStart)
                        .or(x -> x.isNull(TransferOrder::getCompleteTime)
                                .ge(TransferOrder::getTransferTime, monthStart)
                                .lt(TransferOrder::getTransferTime, nextMonthStart))));

        long quantity = 0L;
        BigDecimal cost = BigDecimal.ZERO;
        for (TransferOrder o : monthly) {
            quantity += o.getTotalQuantity() == null ? 0 : o.getTotalQuantity();
            cost = cost.add(o.getTotalCost() == null ? BigDecimal.ZERO : o.getTotalCost());
        }
        vo.setMonthCount((long) monthly.size());
        vo.setMonthQuantity(quantity);
        vo.setMonthCost(cost.setScale(2, RoundingMode.HALF_UP));
        return vo;
    }

    /* ================= 维护 ================= */

    @Transactional(rollbackFor = Exception.class)
    public Long create(TransferSaveRequest req) {
        SysUser user = currentUserService.requireManager("新建转储单");

        requireWarehouse(req.getFromWarehouseId(), "源");
        requireWarehouse(req.getToWarehouseId(), "目标");
        requireShelf(req.getFromShelfId(), req.getFromWarehouseId(), "源");
        requireShelf(req.getToShelfId(), req.getToWarehouseId(), "目标");
        if (Objects.equals(req.getFromWarehouseId(), req.getToWarehouseId())
                && Objects.equals(req.getFromShelfId(), req.getToShelfId())) {
            throw new BusinessException(ResultCode.PARAM_INVALID,
                    "源库位和目标库位是同一个，请选择不同的仓库或货架");
        }

        List<TransferItem> items = buildItems(req.getItems(), req.getFromWarehouseId(), req.getFromShelfId());
        String transferNo = StringUtils.hasText(req.getTransferNo())
                ? req.getTransferNo().trim()
                : generateNo();
        checkNoUnique(transferNo, null);

        TransferOrder order = new TransferOrder();
        order.setTransferNo(transferNo);
        order.setFromWarehouseId(req.getFromWarehouseId());
        order.setFromShelfId(req.getFromShelfId());
        order.setToWarehouseId(req.getToWarehouseId());
        order.setToShelfId(req.getToShelfId());
        // 新建只生成申请：库存不动、台账不写，等审核通过后由「转储完成」真正生效
        order.setStatus(TransferStatus.WAITING_AUDIT);
        order.setTransferTime(req.getTransferTime() == null
                ? LocalDateTime.now().withNano(0)
                : req.getTransferTime().withNano(0));
        order.setOperator(StringUtils.hasText(req.getOperator())
                ? req.getOperator().trim()
                : user.getRealName());
        order.setRemark(trimToNull(req.getRemark()));

        // 只读校验源库位库存并预估成本（不落库存），审核 / 完成时会再次校验
        stockService.estimateTransfer(order, items);
        fillTotals(order, items);

        orderMapper.insert(order);
        saveItems(order.getId(), items);

        log.info("新建转储申请: id={} no={} 源={}/{} 目标={}/{} 明细={} 件数={} 预估成本={}",
                order.getId(), transferNo,
                order.getFromWarehouseId(), order.getFromShelfId(),
                order.getToWarehouseId(), order.getToShelfId(),
                items.size(), order.getTotalQuantity(), order.getTotalCost());
        return order.getId();
    }

    /**
     * 转储审核：待审核 → 转储中（通过）/ 已驳回（驳回，终态，必须填原因）。
     * <p>
     * 审核权给主管级及以上（{@link UserRole#canManage}）。通过前会再次校验源库位库存是否足够；
     * 驳回必填原因；通过 / 驳回都记录审核人、时间与意见，状态用带原状态条件的更新防并发重复审核。
     * 审核阶段库存仍不变动，只有「转储完成」才真正搬库存。
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean approve(Long id, TransferApproveRequest req) {
        SysUser user = currentUserService.requireManager("审核转储单");
        TransferOrder order = getExisting(id);
        if (!TransferStatus.WAITING_AUDIT.equals(order.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "转储单当前是「" + TransferStatus.labelOf(order.getStatus()) + "」，不需要审核");
        }
        boolean approved = Boolean.TRUE.equals(req.getApproved());
        String remark = trimToNull(req.getRemark());
        if (!approved && remark == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "驳回请填写原因");
        }
        if (approved) {
            // 审核这一单现在还能不能转：源库位库存必须仍然足够
            stockService.estimateTransfer(order, listItems(id));
        }
        LocalDateTime now = LocalDateTime.now().withNano(0);
        String to = approved ? TransferStatus.IN_TRANSIT : TransferStatus.REJECTED;
        int rows = orderMapper.update(null, Wrappers.<TransferOrder>lambdaUpdate()
                .eq(TransferOrder::getId, id)
                .eq(TransferOrder::getStatus, TransferStatus.WAITING_AUDIT)
                .set(TransferOrder::getStatus, to)
                .set(TransferOrder::getApproveUserId, user.getId())
                .set(TransferOrder::getApproveUserName, user.getRealName())
                .set(TransferOrder::getApproveTime, now)
                .set(TransferOrder::getApproveRemark, remark));
        if (rows == 0) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "转储单状态已变化，请刷新后重试");
        }
        log.info("转储单 {} 审核{}，操作人 {}{}", order.getTransferNo(), approved ? "通过" : "驳回",
                user.getRealName(), remark == null ? "" : "：" + remark);
        return approved;
    }

    /**
     * 转储完成：转储中 → 已转储，此时才真正搬库存并生成台账。
     * <p>
     * 操作权限限物流岗（物流专员 / 物流主管）或管理级（管理员 / 总经理）。
     * 同一事务内：状态条件更新 A → C、扣减源库位 / 增加目标库位、按实际均价回填明细成本与整单合计、
     * 往 inbound_order 补两条只读台账（业务时间 = 完成时间）。源库位库存不足会整单回滚，状态退回 A。
     */
    @Transactional(rollbackFor = Exception.class)
    public void complete(Long id) {
        SysUser user = currentUserService.require();
        if (!UserRole.isLogistics(user.getRole()) && !UserRole.isAdmin(user.getRole())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只有物流人员或管理员可以完成转储");
        }
        TransferOrder order = getExisting(id);
        if (!TransferStatus.IN_TRANSIT.equals(order.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "只有「转储中」的转储单可以完成转储，当前是「" + TransferStatus.labelOf(order.getStatus()) + "」");
        }
        List<TransferItem> items = listItems(id);
        if (items.isEmpty()) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "该转储单没有明细，无法完成转储");
        }

        LocalDateTime now = LocalDateTime.now().withNano(0);
        // 先按条件把状态从 A 落到 C，防并发重复完成；后面库存不足抛异常会连同这一步一起回滚
        int rows = orderMapper.update(null, Wrappers.<TransferOrder>lambdaUpdate()
                .eq(TransferOrder::getId, id)
                .eq(TransferOrder::getStatus, TransferStatus.IN_TRANSIT)
                .set(TransferOrder::getStatus, TransferStatus.CONFIRMED)
                .set(TransferOrder::getCompleteUserId, user.getId())
                .set(TransferOrder::getCompleteUserName, user.getRealName())
                .set(TransferOrder::getCompleteTime, now));
        if (rows == 0) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "转储单状态已变化，请刷新后重试");
        }

        // 真正搬库存：源库位减、目标库位加；明细回填实际 unitCost / amount
        stockService.applyTransfer(order, items);
        fillTotals(order, items);
        orderMapper.update(null, Wrappers.<TransferOrder>lambdaUpdate()
                .eq(TransferOrder::getId, id)
                .set(TransferOrder::getTotalQuantity, order.getTotalQuantity())
                .set(TransferOrder::getTotalCost, order.getTotalCost()));
        for (TransferItem item : items) {
            itemMapper.updateById(item);
        }

        order.setStatus(TransferStatus.CONFIRMED);
        order.setCompleteTime(now);
        order.setCompleteUserId(user.getId());
        order.setCompleteUserName(user.getRealName());
        // 台账两条：业务时间对齐实际完成时间
        writeFlowRecords(order, items, now);

        log.info("转储完成: id={} no={} 操作人={} 件数={} 成本={}",
                id, order.getTransferNo(), user.getRealName(), order.getTotalQuantity(), order.getTotalCost());
    }

    /**
     * 作废转储单：转储中 → 已作废（未动库存，直接作废）；已转储 → 已作废（反向回滚库存并作废台账）。
     * <p>待审核请走审核驳回；已驳回 / 已作废为终态，重复作废返回 1000。
     */
    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long id) {
        currentUserService.requireManager("作废转储单");
        TransferOrder existing = getExisting(id);
        String status = existing.getStatus();
        if (TransferStatus.CANCELLED.equals(status)) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "该转储单已经作废，无需重复操作");
        }
        if (TransferStatus.REJECTED.equals(status)) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "该转储单已驳回，无需作废");
        }
        if (TransferStatus.WAITING_AUDIT.equals(status)) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "待审核的转储单请先审核（通过或驳回），不能直接作废");
        }
        if (TransferStatus.IN_TRANSIT.equals(status)) {
            // 转储中还没搬过库存：直接作废即可，不动库存也没有台账
            int rows = orderMapper.update(null, Wrappers.<TransferOrder>lambdaUpdate()
                    .eq(TransferOrder::getId, id)
                    .eq(TransferOrder::getStatus, TransferStatus.IN_TRANSIT)
                    .set(TransferOrder::getStatus, TransferStatus.CANCELLED));
            if (rows == 0) {
                throw new BusinessException(ResultCode.BUSINESS_ERROR, "转储单状态已变化，请刷新后重试");
            }
            log.info("作废转储中转储单（库存未变动）: id={} no={}", id, existing.getTransferNo());
            return;
        }

        // 已转储 → 已作废：库存反向回滚，并同步作废台账里的两条记录
        List<TransferItem> items = listItems(id);
        stockService.revertTransfer(existing, items);

        int rows = orderMapper.update(null, Wrappers.<TransferOrder>lambdaUpdate()
                .eq(TransferOrder::getId, id)
                .eq(TransferOrder::getStatus, TransferStatus.CONFIRMED)
                .set(TransferOrder::getStatus, TransferStatus.CANCELLED));
        if (rows == 0) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "转储单状态已变化，请刷新后重试");
        }

        // 台账里的两条记录一起作废（库存已经由 revertTransfer 回滚，这里只改状态）
        inboundOrderMapper.update(null, Wrappers.<InboundOrder>lambdaUpdate()
                .eq(InboundOrder::getTransferId, id)
                .set(InboundOrder::getStatus, InboundStatus.CANCELLED));

        log.info("作废转储单: id={} no={} 回滚明细={} 件", id, existing.getTransferNo(), items.size());
    }

    /** 字典：状态，供前端下拉框使用 */
    public Map<String, Object> dicts() {
        Map<String, Object> data = new HashMap<>();
        data.put("statuses", toDictList(TransferStatus.dict()));
        return data;
    }

    /* ================= 内部方法 ================= */

    /**
     * 往 inbound_order 写「转储出 / 转储入」两条记录（转储完成时调用）。
     * <p>
     * 只写台账、不再动库存（库存已由 applyTransfer 改过），
     * 单号用「转储单号 + -OUT / -IN」，转储单号本身唯一，所以派生单号也唯一。
     */
    private void writeFlowRecords(TransferOrder order, List<TransferItem> items, LocalDateTime flowTime) {
        createFlowRecord(order, items, StockDirection.OUT, order.getFromWarehouseId(), order.getFromShelfId(), flowTime);
        createFlowRecord(order, items, StockDirection.IN, order.getToWarehouseId(), order.getToShelfId(), flowTime);
    }

    private void createFlowRecord(TransferOrder order, List<TransferItem> items,
                                  String direction, Long warehouseId, Long shelfId, LocalDateTime flowTime) {
        InboundOrder flow = new InboundOrder();
        flow.setInboundNo(order.getTransferNo() + (StockDirection.isOut(direction) ? "-OUT" : "-IN"));
        flow.setDirection(direction);
        // 转储在两个方向上都是「调拨」，与入库类型里的 T 调拨入库同源，用同一套文案
        flow.setInboundType(InboundType.TRANSFER);
        flow.setWarehouseId(warehouseId);
        flow.setShelfId(shelfId);
        flow.setSupplier(null);
        flow.setStatus(InboundStatus.CONFIRMED);
        flow.setTotalQuantity(order.getTotalQuantity());
        flow.setTotalAmount(order.getTotalCost());
        flow.setInboundTime(flowTime);
        flow.setOperator(order.getOperator());
        flow.setTransferId(order.getId());
        flow.setRemark(String.format(FLOW_REMARK, order.getTransferNo()));
        inboundOrderMapper.insert(flow);

        int sortNo = 10;
        for (TransferItem item : items) {
            InboundItem copy = new InboundItem();
            copy.setInboundId(flow.getId());
            copy.setProductId(item.getProductId());
            copy.setProductName(item.getProductName());
            copy.setProductCode(item.getProductCode());
            // 转储只有一组源 / 目标货架，明细行跟着主表落同一个库位，展示与对账都以明细为准
            copy.setShelfId(shelfId);
            copy.setQuantity(item.getQuantity());
            copy.setUnitPrice(item.getUnitCost());
            copy.setAmount(item.getAmount());
            copy.setRemark(item.getRemark());
            copy.setSortNo(sortNo);
            sortNo += 10;
            inboundItemMapper.insert(copy);
        }
    }

    /** 校验并转成待落库的明细：手办必须存在、同一单内不能重复；成本等搬库存时回填 */
    /**
     * @param fromWarehouseId 源库位，用于在商品档案已下架时回退到库存快照（下架货也要能转走）
     */
    private List<TransferItem> buildItems(List<TransferItemRequest> requests,
                                          Long fromWarehouseId, Long fromShelfId) {
        if (requests == null || requests.isEmpty()) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "请至少添加一条手办明细");
        }
        Set<Long> productIds = requests.stream()
                .map(TransferItemRequest::getProductId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (productIds.size() != requests.size()) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "同一张转储单里同一款手办只能出现一次");
        }

        Map<Long, FigureProduct> products = productMapper.selectBatchIds(productIds).stream()
                .collect(Collectors.toMap(FigureProduct::getId, Function.identity()));

        List<TransferItem> items = new ArrayList<>(requests.size());
        int sortNo = 10;
        for (TransferItemRequest r : requests) {
            FigureProduct p = products.get(r.getProductId());
            String name;
            String code;
            if (p != null) {
                name = p.getName();
                code = p.getCode();
            } else {
                // 商品下架但货还在源库位：用库存快照，让下架货也能转走
                Stock row = stockService.findStockRow(r.getProductId(), fromWarehouseId, fromShelfId);
                if (row == null) {
                    throw new BusinessException(ResultCode.DATA_NOT_FOUND,
                            "源库位没有这款手办的库存，请重新选择（productId=" + r.getProductId() + "）");
                }
                name = row.getProductName();
                code = row.getProductCode();
            }
            TransferItem item = new TransferItem();
            item.setProductId(r.getProductId());
            item.setProductName(name);
            item.setProductCode(code);
            item.setQuantity(r.getQuantity());
            item.setRemark(trimToNull(r.getRemark()));
            item.setSortNo(sortNo);
            sortNo += 10;
            items.add(item);
        }
        return items;
    }

    private void fillTotals(TransferOrder order, List<TransferItem> items) {
        int quantity = 0;
        BigDecimal cost = BigDecimal.ZERO;
        for (TransferItem item : items) {
            quantity += item.getQuantity() == null ? 0 : item.getQuantity();
            cost = cost.add(item.getAmount() == null ? BigDecimal.ZERO : item.getAmount());
        }
        order.setTotalQuantity(quantity);
        order.setTotalCost(cost.setScale(2, RoundingMode.HALF_UP));
    }

    private void saveItems(Long transferId, List<TransferItem> items) {
        for (TransferItem item : items) {
            item.setId(null);
            item.setTransferId(transferId);
            itemMapper.insert(item);
        }
    }

    private List<TransferItem> listItems(Long transferId) {
        return itemMapper.selectList(Wrappers.<TransferItem>lambdaQuery()
                .eq(TransferItem::getTransferId, transferId)
                .orderByAsc(TransferItem::getSortNo)
                .orderByAsc(TransferItem::getId));
    }

    private Map<Long, List<TransferItem>> loadItems(List<TransferOrder> orders) {
        Set<Long> ids = orders.stream().map(TransferOrder::getId).collect(Collectors.toCollection(HashSet::new));
        if (ids.isEmpty()) {
            return Map.of();
        }
        List<TransferItem> items = itemMapper.selectList(Wrappers.<TransferItem>lambdaQuery()
                .in(TransferItem::getTransferId, ids)
                .orderByAsc(TransferItem::getSortNo)
                .orderByAsc(TransferItem::getId));
        Map<Long, List<TransferItem>> grouped = new HashMap<>();
        for (TransferItem item : items) {
            grouped.computeIfAbsent(item.getTransferId(), k -> new ArrayList<>()).add(item);
        }
        return grouped;
    }

    private Map<Long, Warehouse> loadWarehouses(List<TransferOrder> orders) {
        Set<Long> ids = orders.stream()
                .flatMap(o -> java.util.stream.Stream.of(o.getFromWarehouseId(), o.getToWarehouseId()))
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(HashSet::new));
        if (ids.isEmpty()) {
            return Map.of();
        }
        return warehouseMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(Warehouse::getId, Function.identity()));
    }

    private Map<Long, Shelf> loadShelves(List<TransferOrder> orders) {
        Set<Long> ids = orders.stream()
                .flatMap(o -> java.util.stream.Stream.of(o.getFromShelfId(), o.getToShelfId()))
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(HashSet::new));
        if (ids.isEmpty()) {
            return Map.of();
        }
        return shelfMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(Shelf::getId, Function.identity()));
    }

    /** 按手办名称模糊匹配出相关转储单 id，供关键字查询使用 */
    private Set<Long> findOrderIdsByProductName(String keyword) {
        List<TransferItem> items = itemMapper.selectList(Wrappers.<TransferItem>lambdaQuery()
                .select(TransferItem::getTransferId)
                .like(TransferItem::getProductName, keyword));
        return items.stream()
                .map(TransferItem::getTransferId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /** 自动单号：ZZ + yyyyMMdd + 4 位序号，撞号就往后找 */
    private String generateNo() {
        String prefix = NO_PREFIX + LocalDate.now().format(NO_DATE);
        for (int seq = 1; seq <= 9999; seq++) {
            String candidate = prefix + String.format("%04d", seq);
            if (orderMapper.selectCount(Wrappers.<TransferOrder>lambdaQuery()
                    .eq(TransferOrder::getTransferNo, candidate)) == 0) {
                return candidate;
            }
        }
        throw new BusinessException(ResultCode.BUSINESS_ERROR, "当日转储单号已用尽，请手动填写单号");
    }

    private void checkNoUnique(String transferNo, Long excludeId) {
        LambdaQueryWrapper<TransferOrder> w = Wrappers.<TransferOrder>lambdaQuery()
                .eq(TransferOrder::getTransferNo, transferNo);
        if (excludeId != null) {
            w.ne(TransferOrder::getId, excludeId);
        }
        w.last("LIMIT 1");
        if (orderMapper.selectOne(w) != null) {
            throw new BusinessException(ResultCode.DATA_ALREADY_EXISTS, "转储单号已存在：" + transferNo);
        }
    }

    private void requireWarehouse(Long warehouseId, String label) {
        if (warehouseMapper.selectById(warehouseId) == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, label + "仓库不存在或已被删除");
        }
    }

    private void requireShelf(Long shelfId, Long warehouseId, String label) {
        if (shelfId == null) {
            return;
        }
        Shelf shelf = shelfMapper.selectById(shelfId);
        if (shelf == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, label + "货架不存在或已被删除");
        }
        if (!Objects.equals(shelf.getWarehouseId(), warehouseId)) {
            throw new BusinessException(ResultCode.PARAM_INVALID, label + "货架不属于所选仓库，请重新选择");
        }
    }

    private TransferOrder getExisting(Long id) {
        TransferOrder order = orderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, "转储单不存在或已被删除");
        }
        return order;
    }

    private static List<Map<String, String>> toDictList(Map<String, String> source) {
        List<Map<String, String>> list = new ArrayList<>();
        source.forEach((code, label) -> {
            Map<String, String> item = new HashMap<>();
            item.put("code", code);
            item.put("label", label);
            list.add(item);
        });
        return list;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
