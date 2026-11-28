package com.figureerp.module.stock.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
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
 *   <li>一步生效：保存时就校验源库位库存并改两端库存，没有草稿态；</li>
 *   <li>源与目标不能是同一个库位（同仓库 + 同货架），否则等于白转；</li>
 *   <li>成本按源库位加权均价结转，明细上记死这个单价，作废时按同一金额回滚；</li>
 *   <li>作废要求目标库位还有这么多货，被下游出库 / 转走了就先处理下游（避免凭空造库存）；</li>
 *   <li>转储生效时会往 inbound_order 补「转储出 / 转储入」两条只读记录，
 *       让「出入库记录」页一屏看到全部库存变动，这两条不能单独改，作废走本单据。</li>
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

    /** 顶部统计卡：全量单数 + 本月已转储的单数 / 件数 / 成本 */
    public TransferSummaryVO summary() {
        TransferSummaryVO vo = new TransferSummaryVO();
        vo.setTotalCount(orderMapper.selectCount(Wrappers.<TransferOrder>lambdaQuery()));

        LocalDateTime monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay();
        LocalDateTime nextMonthStart = monthStart.plusMonths(1);
        List<TransferOrder> monthly = orderMapper.selectList(Wrappers.<TransferOrder>lambdaQuery()
                .eq(TransferOrder::getStatus, TransferStatus.CONFIRMED)
                .ge(TransferOrder::getTransferTime, monthStart)
                .lt(TransferOrder::getTransferTime, nextMonthStart));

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
        SysUser user = currentUserService.requireManager("转储库存");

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
        order.setStatus(TransferStatus.CONFIRMED);
        order.setTransferTime(req.getTransferTime() == null
                ? LocalDateTime.now().withNano(0)
                : req.getTransferTime().withNano(0));
        order.setOperator(StringUtils.hasText(req.getOperator())
                ? req.getOperator().trim()
                : user.getRealName());
        order.setRemark(trimToNull(req.getRemark()));

        // 先搬库存：源库位不够会抛异常，整单（含单据）一起回滚；
        // 搬运过程中会把源均价回填到明细的 unitCost / amount
        stockService.applyTransfer(order, items);
        fillTotals(order, items);

        orderMapper.insert(order);
        saveItems(order.getId(), items);

        // 往出入库台账补两条只读记录，让「出入库记录」页也能看到这次搬迁
        writeFlowRecords(order, items);

        log.info("新增转储单: id={} no={} 源={}/{} 目标={}/{} 明细={} 件数={} 成本={}",
                order.getId(), transferNo,
                order.getFromWarehouseId(), order.getFromShelfId(),
                order.getToWarehouseId(), order.getToShelfId(),
                items.size(), order.getTotalQuantity(), order.getTotalCost());
        return order.getId();
    }

    /** 已转储 → 已作废：库存反向回滚，并同步作废台账里的两条记录 */
    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long id) {
        currentUserService.requireManager("作废转储单");
        TransferOrder existing = getExisting(id);
        if (TransferStatus.CANCELLED.equals(existing.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "该转储单已经作废，无需重复操作");
        }

        List<TransferItem> items = listItems(id);
        stockService.revertTransfer(existing, items);

        orderMapper.update(null, Wrappers.<TransferOrder>lambdaUpdate()
                .eq(TransferOrder::getId, id)
                .set(TransferOrder::getStatus, TransferStatus.CANCELLED));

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
     * 往 inbound_order 写「转储出 / 转储入」两条记录。
     * <p>
     * 只写台账、不再动库存（库存已由 applyTransfer 改过），
     * 单号用「转储单号 + -OUT / -IN」，转储单号本身唯一，所以派生单号也唯一。
     */
    private void writeFlowRecords(TransferOrder order, List<TransferItem> items) {
        createFlowRecord(order, items, StockDirection.OUT, order.getFromWarehouseId(), order.getFromShelfId());
        createFlowRecord(order, items, StockDirection.IN, order.getToWarehouseId(), order.getToShelfId());
    }

    private void createFlowRecord(TransferOrder order, List<TransferItem> items,
                                  String direction, Long warehouseId, Long shelfId) {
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
        flow.setInboundTime(order.getTransferTime());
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
