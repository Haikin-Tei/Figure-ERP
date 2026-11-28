package com.figureerp.module.stock.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.figureerp.common.exception.BusinessException;
import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.ResultCode;
import com.figureerp.module.product.entity.FigureProduct;
import com.figureerp.module.product.mapper.FigureProductMapper;
import com.figureerp.module.stock.converter.InboundConverter;
import com.figureerp.module.stock.converter.InboundStatus;
import com.figureerp.module.stock.converter.InboundType;
import com.figureerp.module.stock.converter.OutboundType;
import com.figureerp.module.stock.converter.StockDirection;
import com.figureerp.module.stock.dto.InboundItemRequest;
import com.figureerp.module.stock.dto.InboundQuery;
import com.figureerp.module.stock.dto.InboundSaveRequest;
import com.figureerp.module.stock.entity.InboundItem;
import com.figureerp.module.stock.entity.InboundOrder;
import com.figureerp.module.stock.entity.Shelf;
import com.figureerp.module.stock.entity.Stock;
import com.figureerp.module.stock.entity.Warehouse;
import com.figureerp.module.stock.mapper.InboundItemMapper;
import com.figureerp.module.stock.mapper.InboundOrderMapper;
import com.figureerp.module.stock.mapper.ShelfMapper;
import com.figureerp.module.stock.mapper.WarehouseMapper;
import com.figureerp.module.stock.vo.InboundOrderVO;
import com.figureerp.module.stock.vo.InboundSummaryVO;
import com.figureerp.module.supplier.entity.Supplier;
import com.figureerp.module.supplier.mapper.SupplierMapper;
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
 * 出入库记录的查询与维护（库存管理 → 出入库记录）。
 * <p>
 * 同一张单表承载两个方向，靠 {@code direction} 区分，其余结构完全一致：
 * <ul>
 *   <li><b>入库</b>：保存为待入库（D）→ 确认（C，库存加）→ 可作废（X，库存回退）；</li>
 *   <li><b>出库</b>：保存即生效（C，库存减，存之前先校验库存够不够）→ 可作废（X，库存加回）。</li>
 * </ul>
 * 出库不做草稿是产品口径：报损、领用这类动作当场就要落账，两步反而容易忘了确认；
 * 填错了作废再开一张，代价可控。
 * <p>
 * 其他规则：
 * <ul>
 *   <li>单号留空自动生成（入库 RK、出库 CK + 日期 + 4 位序号），手填则未删除记录内唯一；</li>
 *   <li>明细至少一条；判重键是「货架 + 手办」，同款手办可以分散在多个货架各占一行；数量必须大于 0；</li>
 *   <li>数量合计、金额合计一律由后端按明细重算，不信任前端传值；</li>
 *   <li>货架按明细行指定（行上优先、表头兜底）：库存按「手办 + 仓库 + 货架」定位，为空表示该仓库下「未分配货架」那一层；</li>
 *   <li>转储单自动生成的那两条记录（transferId 有值）只能看，改 / 作废要去转储页；</li>
 *   <li>查询所有登录用户可用，增删改 / 确认 / 作废需要管理员或主管。</li>
 * </ul>
 * 库存联动见 {@link StockService}：入库 {@code applyInbound} / {@code revertInbound}，
 * 出库 {@code applyOutbound} / {@code revertOutbound}。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InboundService {

    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    /** 单号前缀：入库 RK，出库 CK */
    private static final String NO_PREFIX_IN = "RK";
    private static final String NO_PREFIX_OUT = "CK";

    private final InboundOrderMapper orderMapper;
    private final InboundItemMapper itemMapper;
    private final WarehouseMapper warehouseMapper;
    private final ShelfMapper shelfMapper;
    private final FigureProductMapper productMapper;
    private final CurrentUserService currentUserService;
    private final StockService stockService;
    private final SupplierMapper supplierMapper;

    /* ================= 查询 ================= */

    public PageResult<InboundOrderVO> page(InboundQuery q) {
        LambdaQueryWrapper<InboundOrder> w = Wrappers.lambdaQuery();

        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            // 手办名称在明细表里，先按明细反查单号，再和主表字段用 OR 串起来
            Set<Long> itemOrderIds = findOrderIdsByProductName(kw);
            w.and(x -> x.like(InboundOrder::getInboundNo, kw)
                    .or().like(InboundOrder::getSupplier, kw)
                    .or().like(InboundOrder::getOperator, kw)
                    .or(!itemOrderIds.isEmpty(), y -> y.in(InboundOrder::getId, itemOrderIds)));
        }
        // 方向留空 = 入库 + 出库一起查，这是页面一进去的默认视图
        if (StringUtils.hasText(q.getDirection())) {
            w.eq(InboundOrder::getDirection, q.getDirection().trim());
        }
        if (q.getWarehouseId() != null) {
            w.eq(InboundOrder::getWarehouseId, q.getWarehouseId());
        }
        if (StringUtils.hasText(q.getStatus())) {
            w.eq(InboundOrder::getStatus, q.getStatus());
        }
        if (StringUtils.hasText(q.getInboundType())) {
            w.eq(InboundOrder::getInboundType, q.getInboundType());
        }
        // 日期按「含当天」处理：起始 >= 当天 00:00，结束 < 次日 00:00
        if (q.getStartDate() != null) {
            w.ge(InboundOrder::getInboundTime, q.getStartDate().atStartOfDay());
        }
        if (q.getEndDate() != null) {
            w.lt(InboundOrder::getInboundTime, q.getEndDate().plusDays(1).atStartOfDay());
        }

        // 业务时间倒序；同一天的按 id 倒序，保证新单在前、多次查询顺序稳定
        w.orderByDesc(InboundOrder::getInboundTime).orderByDesc(InboundOrder::getId);

        Page<InboundOrder> page = orderMapper.selectPage(new Page<>(q.getPage(), q.getSize()), w);
        List<InboundOrder> records = page.getRecords();

        Map<Long, List<InboundItem>> itemsByOrder = loadItems(records);
        Map<Long, Warehouse> warehouses = loadWarehouses(records);
        Map<Long, Shelf> shelves = loadShelves(records, itemsByOrder);

        return PageResult.of(page, o -> InboundConverter.toVO(o,
                warehouses.get(o.getWarehouseId()),
                shelves,
                itemsByOrder.getOrDefault(o.getId(), List.of()),
                false));
    }

    public InboundOrderVO detail(Long id) {
        InboundOrder order = getExisting(id);
        List<InboundItem> items = listItems(id);
        Set<Long> shelfIds = items.stream().map(InboundItem::getShelfId)
                .filter(Objects::nonNull).collect(Collectors.toCollection(HashSet::new));
        if (order.getShelfId() != null) {
            shelfIds.add(order.getShelfId());
        }
        return InboundConverter.toVO(order,
                warehouseMapper.selectById(order.getWarehouseId()),
                loadShelves(shelfIds),
                items, true);
    }

    /**
     * 顶部统计卡：待入库（全量）+ 本月入库 / 本月出库两组口径。
     * <p>
     * 入库金额按入库单价累计，出库金额按源库位成本结转额累计 —— 出库单上没有售价，
     * 能看的是「这个月出掉多少成本」，不是毛利。
     */
    public InboundSummaryVO summary() {
        InboundSummaryVO vo = new InboundSummaryVO();

        vo.setPendingCount(orderMapper.selectCount(Wrappers.<InboundOrder>lambdaQuery()
                .eq(InboundOrder::getDirection, StockDirection.IN)
                .eq(InboundOrder::getStatus, InboundStatus.DRAFT)));
        vo.setMonthOutboundCount(0L);
        vo.setMonthOutboundQuantity(0L);
        vo.setMonthOutboundAmount(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        vo.setMonthOrderCount(0L);
        vo.setMonthQuantity(0L);
        vo.setMonthAmount(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));

        LocalDateTime monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay();
        LocalDateTime nextMonthStart = monthStart.plusMonths(1);

        List<InboundOrder> monthly = orderMapper.selectList(Wrappers.<InboundOrder>lambdaQuery()
                .eq(InboundOrder::getStatus, InboundStatus.CONFIRMED)
                .ge(InboundOrder::getInboundTime, monthStart)
                .lt(InboundOrder::getInboundTime, nextMonthStart));

        long inCount = 0L;
        long inQty = 0L;
        BigDecimal inAmount = BigDecimal.ZERO;
        long outCount = 0L;
        long outQty = 0L;
        BigDecimal outAmount = BigDecimal.ZERO;

        for (InboundOrder o : monthly) {
            boolean out = StockDirection.isOut(o.getDirection());
            int qty = o.getTotalQuantity() == null ? 0 : o.getTotalQuantity();
            BigDecimal amount = o.getTotalAmount() == null ? BigDecimal.ZERO : o.getTotalAmount();
            if (out) {
                outCount++;
                outQty += qty;
                outAmount = outAmount.add(amount);
            } else {
                inCount++;
                inQty += qty;
                inAmount = inAmount.add(amount);
            }
        }

        vo.setMonthOrderCount(inCount);
        vo.setMonthQuantity(inQty);
        vo.setMonthAmount(inAmount.setScale(2, RoundingMode.HALF_UP));
        vo.setMonthOutboundCount(outCount);
        vo.setMonthOutboundQuantity(outQty);
        vo.setMonthOutboundAmount(outAmount.setScale(2, RoundingMode.HALF_UP));
        return vo;
    }

    /* ================= 维护 ================= */

    @Transactional(rollbackFor = Exception.class)
    public Long create(InboundSaveRequest req) {
        SysUser user = currentUserService.requireManager("维护出入库记录");

        String direction = StringUtils.hasText(req.getDirection())
                ? req.getDirection().trim() : StockDirection.IN;
        boolean outbound = StockDirection.isOut(direction);

        requireWarehouse(req.getWarehouseId());
        // 表头货架只是「整单同货架」的快捷写法，老调用仍可能只传它
        requireShelf(req.getShelfId(), req.getWarehouseId());
        String type = resolveType(direction, req.getInboundType());

        List<InboundItem> items = buildItems(req.getItems(), outbound, req.getWarehouseId(), req.getShelfId());
        String no = StringUtils.hasText(req.getInboundNo())
                ? req.getInboundNo().trim()
                : generateNo(direction);
        checkNoUnique(no, null);

        InboundOrder order = new InboundOrder();
        order.setInboundNo(no);
        order.setDirection(direction);
        order.setInboundType(type);
        order.setWarehouseId(req.getWarehouseId());
        // 整单同货架才写主表，多货架时留空，真实库位在明细上
        order.setShelfId(shelfSnapshotOf(items));
        // 供应商只对入库有意义，出库忽略掉，避免列表上一列全是无意义的残留文本
        applySupplier(order, req, outbound);
        // 出库保存即生效，入库先落草稿
        order.setStatus(outbound ? InboundStatus.CONFIRMED : InboundStatus.DRAFT);
        order.setInboundTime(req.getInboundTime() == null
                ? LocalDateTime.now().withNano(0)
                : req.getInboundTime().withNano(0));
        order.setOperator(StringUtils.hasText(req.getOperator())
                ? req.getOperator().trim()
                : user.getRealName());
        order.setRemark(trimToNull(req.getRemark()));

        if (outbound) {
            // 先扣库存：库存不足会抛异常，整单连单据一起回滚，不会留下「单据生效了但库存没动」
            // 扣减过程中会把成本均价回填到明细的 unitPrice / amount
            stockService.applyOutbound(order, items);
        }
        fillTotals(order, items);

        orderMapper.insert(order);
        saveItems(order.getId(), items);

        log.info("新增{}单: id={} no={} 仓库={} 明细={} 件数={} 金额={}",
                outbound ? "出库" : "入库", order.getId(), no, order.getWarehouseId(),
                items.size(), order.getTotalQuantity(), order.getTotalAmount());
        return order.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, InboundSaveRequest req) {
        currentUserService.requireManager("维护出入库记录");
        InboundOrder existing = getExisting(id);
        requireEditable(existing, "编辑");

        requireWarehouse(req.getWarehouseId());
        requireShelf(req.getShelfId(), req.getWarehouseId());

        List<InboundItem> items = buildItems(req.getItems(), false, req.getWarehouseId(), req.getShelfId());
        String inboundNo = StringUtils.hasText(req.getInboundNo())
                ? req.getInboundNo().trim()
                : existing.getInboundNo();
        checkNoUnique(inboundNo, id);

        InboundOrder order = new InboundOrder();
        order.setId(id);
        order.setInboundNo(inboundNo);
        order.setInboundType(resolveType(existing.getDirection(), req.getInboundType()));
        order.setWarehouseId(req.getWarehouseId());
        order.setShelfId(shelfSnapshotOf(items));
        applySupplier(order, req, false);
        order.setInboundTime(req.getInboundTime() == null
                ? existing.getInboundTime()
                : req.getInboundTime().withNano(0));
        // 经办人留空时保持原经办人，不要因为编辑把历史责任人抹掉
        order.setOperator(StringUtils.hasText(req.getOperator())
                ? req.getOperator().trim()
                : existing.getOperator());
        order.setRemark(trimToNull(req.getRemark()));
        fillTotals(order, items);
        orderMapper.updateById(order);

        // 明细整体替换：先逻辑删除旧行再插新行，保证明细与提交内容完全一致
        itemMapper.delete(Wrappers.<InboundItem>lambdaQuery().eq(InboundItem::getInboundId, id));
        saveItems(id, items);

        log.info("编辑入库单: id={} no={} 明细={} 件数={} 金额={}", id, inboundNo,
                items.size(), order.getTotalQuantity(), order.getTotalAmount());
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        currentUserService.requireManager("删除出入库单");
        InboundOrder existing = getExisting(id);
        requireEditable(existing, "删除");

        orderMapper.deleteById(id);
        itemMapper.delete(Wrappers.<InboundItem>lambdaQuery().eq(InboundItem::getInboundId, id));
        log.info("删除入库单: id={} no={}", id, existing.getInboundNo());
    }

    /** 待入库 → 已入库（仅入库方向；出库保存时已经生效，没有这一步） */
    @Transactional(rollbackFor = Exception.class)
    public void confirm(Long id) {
        currentUserService.requireManager("确认入库");
        InboundOrder existing = getExisting(id);
        if (StockDirection.isOut(existing.getDirection())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "出库单在保存时已经扣减库存，不需要再确认");
        }
        if (!InboundStatus.DRAFT.equals(existing.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "只有「待入库」的单据可以确认，当前状态：" + statusTextOf(existing));
        }
        List<InboundItem> items = listItems(id);
        if (items.isEmpty()) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "该入库单没有手办明细，不能确认入库");
        }

        // 确认时若还没填入库时间，用当前时间补上，保证「本月入库」统计和库存的最近入库时间能算到
        LocalDateTime inboundTime = existing.getInboundTime() == null
                ? LocalDateTime.now().withNano(0)
                : existing.getInboundTime();

        // 只 set 状态和时间这两列，不要用空实体 updateById：
        // 供应商 / 货架 / 备注标了 FieldStrategy.ALWAYS，空实体更新会把它们一起写成 NULL，
        // 等于确认入库时把单据信息抹掉（这个坑踩过一次）。
        orderMapper.update(null, Wrappers.<InboundOrder>lambdaUpdate()
                .eq(InboundOrder::getId, id)
                .set(InboundOrder::getStatus, InboundStatus.CONFIRMED)
                .set(InboundOrder::getInboundTime, inboundTime));

        // 累加库存：同一事务内，库存写失败则单据状态一起回滚
        existing.setInboundTime(inboundTime);
        stockService.applyInbound(existing, items);
        log.info("确认入库: id={} no={} 累加库存明细={} 件", id, existing.getInboundNo(), items.size());
    }

    /** 待入库 / 已入库 / 已出库 → 已作废；已生效的单据作废时把库存回退 */
    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long id) {
        currentUserService.requireManager("作废出入库单");
        InboundOrder existing = getExisting(id);
        if (existing.getTransferId() != null) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "该记录由转储单自动生成，请到「转储」页面作废整张转储单");
        }
        if (InboundStatus.CANCELLED.equals(existing.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "该单据已经作废，无需重复操作");
        }

        String before = existing.getStatus();

        // 同上：只改状态列，避免把其他可空字段顺手清成 NULL
        orderMapper.update(null, Wrappers.<InboundOrder>lambdaUpdate()
                .eq(InboundOrder::getId, id)
                .set(InboundOrder::getStatus, InboundStatus.CANCELLED));

        // 只有生效过的单据动过库存，作废时把对应部分退回去：
        //   入库 → 已入库（C）加过库存，回退；
        //   出库 → 保存即 C 扣过库存，加回；
        //   待入库（D）从没动过库存，改个状态就行。
        if (InboundStatus.CONFIRMED.equals(before)) {
            List<InboundItem> items = listItems(id);
            if (StockDirection.isOut(existing.getDirection())) {
                stockService.revertOutbound(existing, items);
            } else {
                stockService.revertInbound(existing, items);
            }
        }
        log.info("作废{}单: id={} no={} 原状态={}",
                StockDirection.labelOf(existing.getDirection()), id, existing.getInboundNo(), before);
    }

    /** 字典：方向 + 两组类型 + 两组状态，供前端下拉框使用 */
    public Map<String, Object> dicts() {
        Map<String, Object> data = new HashMap<>();
        data.put("directions", toDictList(StockDirection.dict()));
        data.put("types", toDictList(InboundType.dict()));
        data.put("outboundTypes", toDictList(OutboundType.dict()));
        data.put("statuses", toDictList(InboundStatus.dict()));
        data.put("outboundStatuses", toDictList(InboundStatus.outboundDict()));
        return data;
    }

    /* ================= 内部方法 ================= */

    /** 按方向解析类型：留空给默认值（入库 P、出库 S），给了就必须属于该方向的取值集合 */
    private String resolveType(String direction, String type) {
        boolean outbound = StockDirection.isOut(direction);
        if (!StringUtils.hasText(type)) {
            return outbound ? OutboundType.SALES : InboundType.PURCHASE;
        }
        String trimmed = type.trim();
        boolean valid = outbound ? OutboundType.isValid(trimmed) : InboundType.isValid(trimmed);
        if (!valid) {
            throw new BusinessException(ResultCode.PARAM_INVALID,
                    outbound ? "出库类型只能是 " + OutboundType.dict().keySet()
                            : "入库类型只能是 " + InboundType.dict().keySet());
        }
        return trimmed;
    }

    private static String statusTextOf(InboundOrder order) {
        return InboundStatus.labelOf(order.getStatus(), order.getDirection());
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

    /** 按手办名称模糊匹配出相关单据 id，供关键字查询使用 */
    private Set<Long> findOrderIdsByProductName(String keyword) {
        List<InboundItem> items = itemMapper.selectList(Wrappers.<InboundItem>lambdaQuery()
                .select(InboundItem::getInboundId)
                .like(InboundItem::getProductName, keyword));
        return items.stream()
                .map(InboundItem::getInboundId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * 校验并转成待落库的明细：手办必须存在、同一货架上同一款手办不能重复、金额由后端算。
     * <p>
     * 每一行都带自己的 shelfId：库存是按 (手办 + 仓库 + 货架) 存的，同一款手办可能分布在
     * 多个货架，出库时要从不同货架各扣一部分，所以「同款不同货架」是合法组合；
     * 只有「同款 + 同货架」重复才算提交错误。
     * <p>出库时 unitPrice 先留空，等扣库存时按源货位均价回填。
     *
     * @param outbound       出库时允许「商品档案已下架但库位还有货」的情况，名称/货号回退到库存快照，
     *                       否则下架货永远清不掉；入库仍然严格要求商品存在
     * @param warehouseId    仓库，用于校验货架归属、下架货定位库存行
     * @param defaultShelfId 表头货架，行上没传时回退（兼容老调用）
     */
    private List<InboundItem> buildItems(List<InboundItemRequest> requests, boolean outbound,
                                         Long warehouseId, Long defaultShelfId) {
        if (requests == null || requests.isEmpty()) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "请至少添加一条手办明细");
        }

        // 先把每行的货架定下来（行上优先，其次表头），顺便按「手办 + 货架」判重
        List<Long> rowShelfIds = new ArrayList<>(requests.size());
        Set<String> keys = new LinkedHashSet<>();
        for (InboundItemRequest r : requests) {
            Long shelfId = r.getShelfId() != null ? r.getShelfId() : defaultShelfId;
            if (!keys.add(r.getProductId() + "#" + shelfId)) {
                throw new BusinessException(ResultCode.PARAM_INVALID,
                        "同一货架上的同一款手办只能出现一次；要从另一个货架出货请另起一行");
            }
            rowShelfIds.add(shelfId);
        }
        requireShelvesOfWarehouse(rowShelfIds, warehouseId);

        Set<Long> productIds = requests.stream()
                .map(InboundItemRequest::getProductId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        Map<Long, FigureProduct> products = productMapper.selectBatchIds(productIds).stream()
                .collect(Collectors.toMap(FigureProduct::getId, Function.identity()));

        List<InboundItem> items = new ArrayList<>(requests.size());
        int sortNo = 10;
        for (int i = 0; i < requests.size(); i++) {
            InboundItemRequest r = requests.get(i);
            Long shelfId = rowShelfIds.get(i);
            FigureProduct p = products.get(r.getProductId());
            String name;
            String code;
            if (p != null) {
                name = p.getName();
                code = p.getCode();
            } else if (outbound) {
                // 商品档案删了但货还在库里 —— 用库存快照，让下架货也能正常出库清仓
                Stock row = stockService.findStockRow(r.getProductId(), warehouseId, shelfId);
                if (row == null) {
                    throw new BusinessException(ResultCode.DATA_NOT_FOUND,
                            "所选货位没有这款手办的库存，请重新选择（productId=" + r.getProductId() + "）");
                }
                name = row.getProductName();
                code = row.getProductCode();
            } else {
                throw new BusinessException(ResultCode.DATA_NOT_FOUND,
                        "手办不存在或已被删除，请重新选择（productId=" + r.getProductId() + "）");
            }

            InboundItem item = new InboundItem();
            item.setProductId(r.getProductId());
            // 快照：之后手办改名 / 下架，这张单仍显示当时的名称与货号
            item.setProductName(name);
            item.setProductCode(code);
            item.setShelfId(shelfId);
            item.setQuantity(r.getQuantity());
            item.setUnitPrice(r.getUnitPrice() == null
                    ? null
                    : r.getUnitPrice().setScale(2, RoundingMode.HALF_UP));
            item.setAmount(item.getUnitPrice() == null
                    ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                    : item.getUnitPrice().multiply(BigDecimal.valueOf(r.getQuantity()))
                    .setScale(2, RoundingMode.HALF_UP));
            item.setRemark(trimToNull(r.getRemark()));
            item.setSortNo(sortNo);
            sortNo += 10;
            items.add(item);
        }
        return items;
    }

    /** 批量校验：明细里用到的货架必须存在，且都属于这张单的仓库 */
    private void requireShelvesOfWarehouse(List<Long> shelfIds, Long warehouseId) {
        Set<Long> distinct = shelfIds.stream().filter(Objects::nonNull)
                .collect(Collectors.toCollection(HashSet::new));
        if (distinct.isEmpty()) {
            return;
        }
        Map<Long, Shelf> shelves = loadShelves(distinct);
        if (shelves.size() != distinct.size()) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, "货架不存在或已被删除，请重新选择");
        }
        for (Shelf shelf : shelves.values()) {
            if (!Objects.equals(shelf.getWarehouseId(), warehouseId)) {
                throw new BusinessException(ResultCode.PARAM_INVALID,
                        "货架 " + shelf.getShelfCode() + " 不属于该仓库，请重新选择");
            }
        }
    }

    /**
     * 主表货架快照：所有明细都落在同一个货架（或都没填）时才写，多货架留空。
     * <p>主表这一列只是给历史报表 / 转储台账直接读的冗余值，真实库位以明细为准。
     */
    private static Long shelfSnapshotOf(List<InboundItem> items) {
        if (items == null || items.isEmpty()) {
            return null;
        }
        Long first = items.get(0).getShelfId();
        boolean same = items.stream().allMatch(i -> Objects.equals(i.getShelfId(), first));
        return same ? first : null;
    }

    /** 合计统一按明细重算，避免前端传的合计与明细不一致 */
    private void fillTotals(InboundOrder order, List<InboundItem> items) {
        int quantity = 0;
        BigDecimal amount = BigDecimal.ZERO;
        for (InboundItem item : items) {
            quantity += item.getQuantity() == null ? 0 : item.getQuantity();
            amount = amount.add(item.getAmount() == null ? BigDecimal.ZERO : item.getAmount());
        }
        order.setTotalQuantity(quantity);
        order.setTotalAmount(amount.setScale(2, RoundingMode.HALF_UP));
    }

    private void saveItems(Long inboundId, List<InboundItem> items) {
        for (InboundItem item : items) {
            item.setId(null);
            item.setInboundId(inboundId);
            itemMapper.insert(item);
        }
    }

    private List<InboundItem> listItems(Long inboundId) {
        return itemMapper.selectList(Wrappers.<InboundItem>lambdaQuery()
                .eq(InboundItem::getInboundId, inboundId)
                .orderByAsc(InboundItem::getSortNo)
                .orderByAsc(InboundItem::getId));
    }

    /** 一页单据的明细一次查回来，在内存里按 inboundId 分组，避免逐行查库 */
    private Map<Long, List<InboundItem>> loadItems(List<InboundOrder> orders) {
        Set<Long> ids = orders.stream().map(InboundOrder::getId).collect(Collectors.toCollection(HashSet::new));
        if (ids.isEmpty()) {
            return Map.of();
        }
        List<InboundItem> items = itemMapper.selectList(Wrappers.<InboundItem>lambdaQuery()
                .in(InboundItem::getInboundId, ids)
                .orderByAsc(InboundItem::getSortNo)
                .orderByAsc(InboundItem::getId));
        Map<Long, List<InboundItem>> grouped = new HashMap<>();
        for (InboundItem item : items) {
            grouped.computeIfAbsent(item.getInboundId(), k -> new ArrayList<>()).add(item);
        }
        return grouped;
    }

    private Map<Long, Warehouse> loadWarehouses(List<InboundOrder> orders) {
        Set<Long> ids = orders.stream().map(InboundOrder::getWarehouseId)
                .filter(Objects::nonNull).collect(Collectors.toCollection(HashSet::new));
        if (ids.isEmpty()) {
            return Map.of();
        }
        return warehouseMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(Warehouse::getId, Function.identity()));
    }

    /**
     * 一页单据用到的货架：主表快照 + 明细行上的货架都要算进来。
     * <p>多货架单据主表是空的，只查主表会拿不到任何编号。
     */
    private Map<Long, Shelf> loadShelves(List<InboundOrder> orders, Map<Long, List<InboundItem>> itemsByOrder) {
        Set<Long> ids = orders.stream().map(InboundOrder::getShelfId)
                .filter(Objects::nonNull).collect(Collectors.toCollection(HashSet::new));
        itemsByOrder.values().forEach(list -> list.stream().map(InboundItem::getShelfId)
                .filter(Objects::nonNull).forEach(ids::add));
        return loadShelves(ids);
    }

    private Map<Long, Shelf> loadShelves(Set<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        return shelfMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(Shelf::getId, Function.identity()));
    }

    /** 自动单号：入库 RK、出库 CK + yyyyMMdd + 4 位序号，同一天从 0001 递增，撞号就往后找 */
    private String generateNo(String direction) {
        String prefix = (StockDirection.isOut(direction) ? NO_PREFIX_OUT : NO_PREFIX_IN)
                + LocalDate.now().format(NO_DATE);
        for (int seq = 1; seq <= 9999; seq++) {
            String candidate = prefix + String.format("%04d", seq);
            if (orderMapper.selectCount(Wrappers.<InboundOrder>lambdaQuery()
                    .eq(InboundOrder::getInboundNo, candidate)) == 0) {
                return candidate;
            }
        }
        throw new BusinessException(ResultCode.BUSINESS_ERROR,
                "当日单号已用尽，请手动填写单号");
    }

    /** 供转储自动生成记录时复用，保证单号规则统一 */
    public String nextNo(String direction) {
        return generateNo(direction);
    }

    private void checkNoUnique(String inboundNo, Long excludeId) {
        LambdaQueryWrapper<InboundOrder> w = Wrappers.<InboundOrder>lambdaQuery()
                .eq(InboundOrder::getInboundNo, inboundNo);
        if (excludeId != null) {
            w.ne(InboundOrder::getId, excludeId);
        }
        w.last("LIMIT 1");
        if (orderMapper.selectOne(w) != null) {
            throw new BusinessException(ResultCode.DATA_ALREADY_EXISTS, "单号已存在：" + inboundNo);
        }
    }

    private void requireWarehouse(Long warehouseId) {
        if (warehouseMapper.selectById(warehouseId) == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, "仓库不存在或已被删除");
        }
    }

    /**
     * 货架可选：库存是按「手办 + 仓库 + 货架」存的，货架为空就对应「该仓库未分配货架」
     * 那一层库存行，语义是明确的；出库时前端会显示所选库位的可用量，选错库位会提示库存不足。
     */
    private void requireShelf(Long shelfId, Long warehouseId) {
        if (shelfId == null) {
            return;
        }
        Shelf shelf = shelfMapper.selectById(shelfId);
        if (shelf == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, "货架不存在或已被删除");
        }
        if (!Objects.equals(shelf.getWarehouseId(), warehouseId)) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "所选货架不属于该仓库，请重新选择");
        }
    }

    private InboundOrder getExisting(Long id) {
        InboundOrder order = orderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, "单据不存在或已被删除");
        }
        return order;
    }

    /**
     * 可编辑 / 可删除的校验，比原来的「只看状态是不是草稿」更细：
     * 出库单一保存就生效，没有草稿态可编辑；转储生成的记录要回转储页处理。
     */
    private void requireEditable(InboundOrder order, String action) {
        if (order.getTransferId() != null) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "该记录由转储单自动生成，不能" + action + "，请到「转储」页面操作整张转储单");
        }
        if (StockDirection.isOut(order.getDirection())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "出库单保存时已扣减库存，不支持" + action + "；填错了请作废后重新开单");
        }
        if (!InboundStatus.DRAFT.equals(order.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "只有「待入库」的单据可以" + action + "，当前状态：" + statusTextOf(order));
        }
    }

    /**
     * 写入供应商：传了 supplierId 就以供应商目录里的名称为准，文本列存名称快照。
     * <p>
     * 名称存快照而不是每次关联查：供应商改名后，历史单据应显示当时的名字
     * （和明细里的 product_name 一个思路），否则对账时会发现单子上的名字变了。
     * 不传 ID 时保留自由文本，兼容目录上线前的老单据和老习惯。
     */
    private void applySupplier(InboundOrder order, InboundSaveRequest req, boolean outbound) {
        if (outbound) {
            order.setSupplier(null);
            order.setSupplierId(null);
            return;
        }
        Long sid = req.getSupplierId();
        if (sid == null) {
            order.setSupplierId(null);
            order.setSupplier(trimToNull(req.getSupplier()));
            return;
        }
        Supplier supplier = supplierMapper.selectById(sid);
        if (supplier == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, "供应商不存在或已被删除");
        }
        order.setSupplierId(sid);
        order.setSupplier(supplier.getName());
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
