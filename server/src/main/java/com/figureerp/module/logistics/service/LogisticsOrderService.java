package com.figureerp.module.logistics.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.figureerp.common.constant.ChinaRegions;
import com.figureerp.common.constant.LogisticsSupplier;
import com.figureerp.common.constant.UserRole;
import com.figureerp.common.exception.BusinessException;
import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.ResultCode;
import com.figureerp.module.logistics.constant.LogisticsOrderStatus;
import com.figureerp.module.logistics.converter.LogisticsOrderConverter;
import com.figureerp.module.logistics.dto.LogisticsOrderItemRequest;
import com.figureerp.module.logistics.dto.LogisticsOrderQuery;
import com.figureerp.module.logistics.dto.LogisticsOrderSaveRequest;
import com.figureerp.module.logistics.dto.LogisticsOrderStatusRequest;
import com.figureerp.module.logistics.dto.LogisticsReceiveRequest;
import com.figureerp.module.logistics.dto.LogisticsShipRequest;
import com.figureerp.module.logistics.entity.LogisticsOrder;
import com.figureerp.module.logistics.entity.LogisticsOrderItem;
import com.figureerp.module.logistics.entity.LogisticsPrice;
import com.figureerp.module.logistics.mapper.LogisticsOrderItemMapper;
import com.figureerp.module.logistics.mapper.LogisticsOrderMapper;
import com.figureerp.module.logistics.mapper.LogisticsPriceMapper;
import com.figureerp.module.logistics.vo.LogisticsOrderSummaryVO;
import com.figureerp.module.logistics.vo.LogisticsOrderVO;
import com.figureerp.module.order.constant.SalesOrderStatus;
import com.figureerp.module.order.entity.SalesOrder;
import com.figureerp.module.order.entity.SalesOrderItem;
import com.figureerp.module.order.mapper.SalesOrderItemMapper;
import com.figureerp.module.order.mapper.SalesOrderMapper;
import com.figureerp.module.product.entity.FigureProduct;
import com.figureerp.module.product.mapper.FigureProductMapper;
import com.figureerp.module.recycle.service.RecycleOrderService;
import com.figureerp.module.system.entity.SysUser;
import com.figureerp.module.system.service.CurrentUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 物流单（发货运输单）查询与维护。
 * <p>
 * 只记录运输事实，<b>不碰库存</b>：库存增减由出入库单负责。
 * 一张出库单可能拆成多个包裹，一个包裹也可能合并多张出库单的货，
 * 两者是多对多关系，混在一张表里会让「库存」和「运输」两种事实互相打架。
 * <p>
 * 状态机：C 已创建 → T 运输中 → A 已到达；C / T 可取消成 X。单向不可回退，
 * 判定集中在 {@link LogisticsOrderStatus#canTransit}。
 * <p>
 * 权限：查询对所有登录用户开放（客服、销售都要查包裹到哪了）；
 * 新增 / 编辑 / 删除 / 状态流转只给物流岗与管理级 —— 物流专员是执行级，
 * 但录单、发货正是他的日常操作，所以按角色编码放行而不是按层级。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LogisticsOrderService {

    private static final String NO_PREFIX = "LO";
    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter REMARK_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    /** 来源类型：销售订单 */
    private static final String SOURCE_SALES = "S";
    /** 销售订单备注列长度上限（与 SalesOrderService 保持一致，超出保留最新留痕） */
    private static final int SALES_REMARK_MAX_LENGTH = 500;

    private static final String DEFAULT_ORIGIN_PROVINCE = "上海市";
    private static final String DEFAULT_ORIGIN_CITY = "上海市";
    /** 备注列长度上限，超出时截掉最早的内容、保留最新留痕 */
    private static final int REMARK_MAX_LENGTH = 500;
    /** 列表摘要里最多显示几款商品名，超过的部分用「等 N 款」概括 */
    private static final int SUMMARY_NAME_LIMIT = 2;

    private final LogisticsOrderMapper orderMapper;
    private final LogisticsOrderItemMapper itemMapper;
    private final FigureProductMapper productMapper;
    private final LogisticsPriceMapper priceMapper;
    private final CurrentUserService currentUserService;
    /** 销售订单：销售待发货行「发货物流」需要读订单明细并回写 P→S */
    private final SalesOrderMapper salesOrderMapper;
    private final SalesOrderItemMapper salesOrderItemMapper;
    /** 回收单：物流列表的退货待接收行点「确认接收」时复用回收单的状态与权限判定 */
    private final RecycleOrderService recycleOrderService;

    /* ================= 查询 ================= */

    /**
     * 分页查询物流单，按创建时间倒序（最新录的单在最上面）。
     * <p>
     * keyword 除了匹配单号 / 运单号 / 收件人 / 电话，还会去明细里找商品名：
     * 客户经常只报「那款初音到了没」，按商品名能直接定位到单。
     * 商品名匹配先在明细表里取出一批 logistics_id 再回主表 or，避免大表 join。
     */
    public PageResult<LogisticsOrderVO> page(LogisticsOrderQuery query) {
        LambdaQueryWrapper<LogisticsOrder> wrapper = Wrappers.lambdaQuery();

        if (StringUtils.hasText(query.getStatus())) {
            wrapper.eq(LogisticsOrder::getStatus, query.getStatus().trim());
        }
        if (StringUtils.hasText(query.getSupplierCode())) {
            wrapper.eq(LogisticsOrder::getSupplierCode, query.getSupplierCode().trim());
        }
        if (query.getStartDate() != null) {
            wrapper.ge(LogisticsOrder::getCreateTime, query.getStartDate().atStartOfDay());
        }
        if (query.getEndDate() != null) {
            // 用「次日零点前」而不是 <= 当天零点，否则当天的单会被漏掉
            wrapper.lt(LogisticsOrder::getCreateTime, query.getEndDate().plusDays(1).atStartOfDay());
        }

        String keyword = StringUtils.hasText(query.getKeyword()) ? query.getKeyword().trim() : null;
        if (keyword != null) {
            List<Long> matchedOrderIds = orderIdsByProductName(keyword);
            wrapper.and(w -> {
                w.like(LogisticsOrder::getOrderNo, keyword)
                        .or().like(LogisticsOrder::getWaybillNo, keyword)
                        .or().like(LogisticsOrder::getReceiverName, keyword)
                        .or().like(LogisticsOrder::getReceiverPhone, keyword);
                if (!matchedOrderIds.isEmpty()) {
                    w.or().in(LogisticsOrder::getId, matchedOrderIds);
                }
            });
        }

        wrapper.orderByDesc(LogisticsOrder::getCreateTime).orderByDesc(LogisticsOrder::getId);

        Page<LogisticsOrder> page = orderMapper.selectPage(new Page<>(query.getPage(), query.getSize()), wrapper);
        PageResult<LogisticsOrderVO> result = PageResult.of(page, LogisticsOrderConverter::toVO);
        annotateItems(result.records());
        return result;
    }

    /** 物流单详情：主表 + 完整明细 */
    public LogisticsOrderVO detail(Long id) {
        LogisticsOrderVO vo = LogisticsOrderConverter.toVO(getExisting(id));
        List<LogisticsOrderItem> items = itemsOf(id);
        vo.setItems(items.stream().map(LogisticsOrderConverter::toItemVO).toList());
        vo.setItemCount(items.size());
        vo.setProductSummary(summaryOf(items));
        return vo;
    }

    /** 统计卡：各状态单数 + 本月新增 / 本月到达 */
    public LogisticsOrderSummaryVO summary() {
        LogisticsOrderSummaryVO vo = new LogisticsOrderSummaryVO();
        long created = countByStatus(LogisticsOrderStatus.CREATED);
        long inTransit = countByStatus(LogisticsOrderStatus.IN_TRANSIT);
        long arrived = countByStatus(LogisticsOrderStatus.ARRIVED);
        long cancelled = countByStatus(LogisticsOrderStatus.CANCELLED);

        vo.setCreated(created);
        vo.setInTransit(inTransit);
        vo.setArrived(arrived);
        vo.setCancelled(cancelled);
        // 「全部」必须等于列表默认（不筛状态）的条数，否则卡片写 3、表格 4 行，用户会以为数据错了
        vo.setTotal(created + inTransit + arrived + cancelled);

        LocalDateTime monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay();
        vo.setMonthCreated(orderMapper.selectCount(Wrappers.<LogisticsOrder>lambdaQuery()
                .ge(LogisticsOrder::getCreateTime, monthStart)));
        vo.setMonthArrived(orderMapper.selectCount(Wrappers.<LogisticsOrder>lambdaQuery()
                .eq(LogisticsOrder::getStatus, LogisticsOrderStatus.ARRIVED)
                .ge(LogisticsOrder::getArriveTime, monthStart)));
        return vo;
    }

    /** 下拉字典：物流供应商、状态、已配置的发货地 */
    public Map<String, Object> dicts() {
        Map<String, Object> data = new LinkedHashMap<>();

        data.put("suppliers", Arrays.stream(LogisticsSupplier.values())
                .map(s -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("code", s.getCode());
                    item.put("label", s.getLabel());
                    return item;
                })
                .toList());

        data.put("statuses", LogisticsOrderStatus.dict().entrySet().stream()
                .map(e -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("value", e.getKey());
                    item.put("label", e.getValue());
                    return item;
                })
                .toList());

        // 省 + 市：录单时收发地址的省市联动，与「物流价格查询」页同一份数据
        data.put("provinces", ChinaRegions.all().stream()
                .map(p -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("name", p.name());
                    item.put("cities", p.cities());
                    item.put("municipality", p.isMunicipality());
                    return item;
                })
                .toList());

        // 发货地取自价格表已配置的出发地，与「物流价格查询」页保持同一份数据
        data.put("origins", priceMapper.selectList(Wrappers.<LogisticsPrice>lambdaQuery()
                        .select(LogisticsPrice::getOriginProvince, LogisticsPrice::getOriginCity,
                                LogisticsPrice::getOriginDistrict)
                        .groupBy(LogisticsPrice::getOriginProvince, LogisticsPrice::getOriginCity,
                                LogisticsPrice::getOriginDistrict)
                        .orderByAsc(LogisticsPrice::getOriginProvince))
                .stream()
                .map(p -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("province", p.getOriginProvince());
                    item.put("city", p.getOriginCity());
                    item.put("district", p.getOriginDistrict());
                    item.put("label", LogisticsOrderConverter.regionLabel(
                            p.getOriginProvince(), p.getOriginCity(), p.getOriginDistrict()));
                    return item;
                })
                .toList());

        return data;
    }

    /* ================= 维护 ================= */

    @Transactional(rollbackFor = Exception.class)
    public Long create(LogisticsOrderSaveRequest req) {
        SysUser user = requireOperator();

        List<LogisticsOrderItem> items = buildItems(req.getItems());
        String no = StringUtils.hasText(req.getOrderNo()) ? req.getOrderNo().trim() : generateNo();
        checkNoUnique(no, null);

        LogisticsOrder order = new LogisticsOrder();
        order.setOrderNo(no);
        applyHeader(order, req, user.getRealName());
        // 录单即「已创建」，发货要再点一次「发货」—— 与出库单「保存即生效」不同，
        // 因为包裹交给快递是一个单独的事实，不能和录单混成一步
        order.setStatus(LogisticsOrderStatus.CREATED);
        fillTotals(order, items);

        orderMapper.insert(order);
        saveItems(order.getId(), items);

        log.info("新增物流单: id={} no={} 供应商={} 明细={} 件数={}",
                order.getId(), no, order.getSupplierCode(), items.size(), order.getTotalQuantity());
        return order.getId();
    }

    /**
     * 物流单列表 → 销售待发货行「发货物流」：
     * 生成物流单（直接进入「运输中」并写发货时间），同时把销售订单从「待发货」置为「已发货」。
     * <p>
     * 一段事务完成两件事，避免出现「物流单建了、订单还挂在待发货」的两边不一致：
     * <ul>
     *   <li>物流明细按销售订单明细快照生成（数量、品名、货号、带盒重量后端取），前端不传明细；</li>
     *   <li>销售单状态用 {@code WHERE status = 'P'} 条件更新，并发重复点击只有一次成功，
     *       失败时整单回滚（物流单也不会留下）；</li>
     *   <li>同一销售订单已有未取消（C/T/A）物流单时拒绝重复发货；取消过的可以重发。</li>
     * </ul>
     */
    @Transactional(rollbackFor = Exception.class)
    public Long shipFromSalesOrder(LogisticsShipRequest req) {
        SysUser user = requireOperator();

        SalesOrder sales = salesOrderMapper.selectById(req.getOrderId());
        if (sales == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, "销售订单不存在或已被删除");
        }
        if (!SalesOrderStatus.PENDING.equals(sales.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "销售订单当前是「" + SalesOrderStatus.labelOf(sales.getStatus())
                            + "」，只有「待发货」可以发货物流");
        }
        Long activeCount = orderMapper.selectCount(Wrappers.<LogisticsOrder>lambdaQuery()
                .eq(LogisticsOrder::getSourceType, SOURCE_SALES)
                .eq(LogisticsOrder::getSourceId, sales.getId())
                .in(LogisticsOrder::getStatus, LogisticsOrderStatus.CREATED,
                        LogisticsOrderStatus.IN_TRANSIT, LogisticsOrderStatus.ARRIVED));
        if (activeCount != null && activeCount > 0) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "该销售订单已经生成过物流单，请勿重复发货");
        }

        List<SalesOrderItem> salesItems = salesOrderItemMapper.selectList(Wrappers.<SalesOrderItem>lambdaQuery()
                .eq(SalesOrderItem::getOrderId, sales.getId())
                .orderByAsc(SalesOrderItem::getSortNo)
                .orderByAsc(SalesOrderItem::getId));
        if (salesItems.isEmpty()) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "销售订单没有手办明细，无法发货");
        }

        // 商品带盒重量按档案回填（未建档的手办允许 product_id 为空，重量按 0）
        Set<Long> productIds = salesItems.stream()
                .map(SalesOrderItem::getProductId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, Integer> weightByProduct = productIds.isEmpty() ? Map.of()
                : productMapper.selectBatchIds(productIds).stream()
                .collect(Collectors.toMap(FigureProduct::getId,
                        p -> p.getWeightWithBox() == null ? 0 : p.getWeightWithBox()));

        List<LogisticsOrderItem> items = new ArrayList<>(salesItems.size());
        for (int i = 0; i < salesItems.size(); i++) {
            SalesOrderItem si = salesItems.get(i);
            LogisticsOrderItem item = new LogisticsOrderItem();
            item.setProductId(si.getProductId());
            item.setProductName(si.getProductName());
            item.setProductCode(si.getProductCode());
            item.setQuantity(si.getQuantity());
            item.setUnitWeight(si.getProductId() == null ? 0
                    : weightByProduct.getOrDefault(si.getProductId(), 0));
            item.setSortNo(i);
            items.add(item);
        }

        LocalDateTime now = LocalDateTime.now().withNano(0);
        String no = generateNo();
        LogisticsOrder order = new LogisticsOrder();
        order.setOrderNo(no);
        applyHeader(order, req.toHeaderRequest(), user.getRealName());
        order.setStatus(LogisticsOrderStatus.IN_TRANSIT);
        order.setShipTime(now);
        order.setSourceType(SOURCE_SALES);
        order.setSourceId(sales.getId());
        order.setSourceNo(sales.getOrderNo());
        fillTotals(order, items);
        orderMapper.insert(order);
        saveItems(order.getId(), items);

        String trace = "[" + now.format(REMARK_TIME) + " " + user.getRealName() + "] 已发货：物流单 " + no;
        if (StringUtils.hasText(order.getSupplierCode())) {
            trace += "（" + LogisticsOrderConverter.supplierName(order.getSupplierCode());
            if (StringUtils.hasText(order.getWaybillNo())) {
                trace += " " + order.getWaybillNo();
            }
            trace += "）";
        }
        int rows = salesOrderMapper.update(null, Wrappers.<SalesOrder>lambdaUpdate()
                .eq(SalesOrder::getId, sales.getId())
                .eq(SalesOrder::getStatus, SalesOrderStatus.PENDING)
                .set(SalesOrder::getStatus, SalesOrderStatus.SHIPPED)
                .set(SalesOrder::getShipTime, now)
                .set(SalesOrder::getRemark, appendSalesRemark(sales.getRemark(), trace))
                .set(SalesOrder::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "销售订单状态已变化，请刷新后重试");
        }

        log.info("销售订单发货物流: 订单={} 物流单={} id={} 经办人={} 件数={}",
                sales.getOrderNo(), no, order.getId(), user.getRealName(), order.getTotalQuantity());
        return order.getId();
    }

    /** 退货单 / 回收单确认接收：委托回收单模块落 P→R（含权限校验），物流列表只做入口 */
    public void confirmReturnReceipt(Long id, LogisticsReceiveRequest req) {
        recycleOrderService.confirmReceipt(id,
                req == null ? null : req.getExpressCompany(),
                req == null ? null : req.getTrackingNo());
    }

    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, LogisticsOrderSaveRequest req) {
        requireOperator();
        LogisticsOrder existing = getExisting(id);
        requireEditable(existing, "编辑");

        List<LogisticsOrderItem> items = buildItems(req.getItems());
        String no = StringUtils.hasText(req.getOrderNo()) ? req.getOrderNo().trim() : existing.getOrderNo();
        checkNoUnique(no, id);

        LogisticsOrder order = new LogisticsOrder();
        order.setId(id);
        order.setOrderNo(no);
        // 经办人留空时保持原经办人，不要因为编辑把历史责任人抹掉
        applyHeader(order, req, existing.getOperator());
        fillTotals(order, items);
        orderMapper.updateById(order);

        // 明细整体替换：先删旧行再插新行，保证明细与提交内容完全一致
        itemMapper.delete(Wrappers.<LogisticsOrderItem>lambdaQuery()
                .eq(LogisticsOrderItem::getLogisticsId, id));
        saveItems(id, items);

        log.info("编辑物流单: id={} no={} 明细={} 件数={}", id, no, items.size(), order.getTotalQuantity());
    }

    /**
     * 状态流转：发货（C→T）、确认到达（T→A）、取消（C/T→X）。
     * <p>
     * 时间戳由后端写：发货写 shipTime，到达写 arriveTime。
     * 传入的备注会连同操作人与时间追加到单据备注，取消原因这类信息就有地方留存。
     */
    @Transactional(rollbackFor = Exception.class)
    public void changeStatus(Long id, LogisticsOrderStatusRequest req) {
        SysUser user = requireOperator();
        LogisticsOrder existing = getExisting(id);
        String target = req.getStatus().trim();

        if (!LogisticsOrderStatus.canTransit(existing.getStatus(), target)) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "「" + LogisticsOrderStatus.labelOf(existing.getStatus()) + "」不能直接变成「"
                            + LogisticsOrderStatus.labelOf(target) + "」");
        }

        LocalDateTime now = LocalDateTime.now().withNano(0);
        LogisticsOrder update = new LogisticsOrder();
        update.setId(id);
        update.setStatus(target);
        if (LogisticsOrderStatus.IN_TRANSIT.equals(target)) {
            update.setShipTime(now);
        }
        if (LogisticsOrderStatus.ARRIVED.equals(target)) {
            update.setArriveTime(now);
        }
        update.setRemark(appendRemark(existing.getRemark(), user, target, req.getRemark(), now));
        orderMapper.updateById(update);

        log.info("物流单状态流转: id={} no={} {}→{} 操作人={}",
                id, existing.getOrderNo(), existing.getStatus(), target, user.getRealName());
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        requireOperator();
        LogisticsOrder existing = getExisting(id);
        if (!LogisticsOrderStatus.isEditable(existing.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "只有「已创建」的物流单可以删除；已发货的请改为「取消」，保留运输痕迹");
        }
        orderMapper.deleteById(id);
        itemMapper.delete(Wrappers.<LogisticsOrderItem>lambdaQuery()
                .eq(LogisticsOrderItem::getLogisticsId, id));

        log.info("删除物流单: id={} no={}", id, existing.getOrderNo());
    }

    /* ================= 内部方法 ================= */

    /**
     * 表头字段统一落库。
     * <p>
     * 发货地留空按「上海市 上海市」兜底 —— 本仓就在上海，绝大多数单从这走；
     * 收货省必填（DTO 已校验），这里只做 trim。
     */
    private void applyHeader(LogisticsOrder order, LogisticsOrderSaveRequest req, String fallbackOperator) {
        String supplierCode = trimToNull(req.getSupplierCode());
        if (supplierCode != null && !LogisticsSupplier.isValid(supplierCode)) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "物流供应商不存在：" + supplierCode);
        }
        order.setSupplierCode(supplierCode);
        order.setWaybillNo(trimToNull(req.getWaybillNo()));

        order.setOriginProvince(defaultIfBlank(req.getOriginProvince(), DEFAULT_ORIGIN_PROVINCE));
        order.setOriginCity(defaultIfBlank(req.getOriginCity(), order.getOriginProvince()));
        order.setOriginDistrict(trimToNull(req.getOriginDistrict()));

        order.setDestProvince(req.getDestProvince().trim());
        order.setDestCity(trimToNull(req.getDestCity()));
        order.setDestDistrict(trimToNull(req.getDestDistrict()));
        order.setDestAddress(trimToNull(req.getDestAddress()));

        order.setReceiverName(trimToNull(req.getReceiverName()));
        order.setReceiverPhone(trimToNull(req.getReceiverPhone()));
        order.setFreightAmount(req.getFreightAmount());
        order.setOperator(StringUtils.hasText(req.getOperator()) ? req.getOperator().trim() : fallbackOperator);
        order.setRemark(trimToNull(req.getRemark()));
    }

    /**
     * 明细行转实体：品名、货号、单件重量一律按商品档案快照，不取前端传值。
     * 前端只决定「哪个商品 + 几件」，其余字段进了物流单就不再随商品档案变动。
     */
    private List<LogisticsOrderItem> buildItems(List<LogisticsOrderItemRequest> requests) {
        if (requests == null || requests.isEmpty()) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "请至少添加一条手办明细");
        }

        Set<Long> productIds = requests.stream()
                .map(LogisticsOrderItemRequest::getProductId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, FigureProduct> productMap = productIds.isEmpty()
                ? Map.of()
                : productMapper.selectBatchIds(productIds).stream()
                .collect(Collectors.toMap(FigureProduct::getId, Function.identity()));

        List<LogisticsOrderItem> items = new ArrayList<>(requests.size());
        for (int i = 0; i < requests.size(); i++) {
            LogisticsOrderItemRequest req = requests.get(i);
            int row = i + 1;
            if (req.getProductId() == null) {
                throw new BusinessException(ResultCode.PARAM_INVALID, "第 " + row + " 行请选择手办");
            }
            int quantity = req.getQuantity() == null ? 0 : req.getQuantity();
            if (quantity <= 0) {
                throw new BusinessException(ResultCode.PARAM_INVALID, "第 " + row + " 行件数必须大于 0");
            }
            FigureProduct product = productMap.get(req.getProductId());
            if (product == null) {
                throw new BusinessException(ResultCode.DATA_NOT_FOUND,
                        "第 " + row + " 行的手办不存在或已被删除");
            }

            LogisticsOrderItem item = new LogisticsOrderItem();
            item.setProductId(product.getId());
            item.setProductName(product.getName());
            item.setProductCode(product.getCode());
            item.setQuantity(quantity);
            item.setUnitWeight(product.getWeightWithBox() == null ? 0 : product.getWeightWithBox());
            item.setRemark(trimToNull(req.getRemark()));
            item.setSortNo(i);
            items.add(item);
        }
        return items;
    }

    /** 件数与重量合计：重量 = Σ 件数 × 单件带盒重量（g） */
    private void fillTotals(LogisticsOrder order, List<LogisticsOrderItem> items) {
        int quantity = 0;
        int weight = 0;
        for (LogisticsOrderItem item : items) {
            int qty = item.getQuantity() == null ? 0 : item.getQuantity();
            int unit = item.getUnitWeight() == null ? 0 : item.getUnitWeight();
            quantity += qty;
            weight += qty * unit;
        }
        order.setTotalQuantity(quantity);
        order.setTotalWeight(weight);
    }

    private void saveItems(Long orderId, List<LogisticsOrderItem> items) {
        for (LogisticsOrderItem item : items) {
            item.setLogisticsId(orderId);
            itemMapper.insert(item);
        }
    }

    /** 给列表补明细摘要与行数（列表不返回完整明细，但要让用户一眼看到寄了什么） */
    private void annotateItems(List<LogisticsOrderVO> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        List<Long> orderIds = records.stream().map(LogisticsOrderVO::getId).toList();
        Map<Long, List<LogisticsOrderItem>> byOrder = itemMapper.selectList(
                        Wrappers.<LogisticsOrderItem>lambdaQuery()
                                .in(LogisticsOrderItem::getLogisticsId, orderIds)
                                .orderByAsc(LogisticsOrderItem::getSortNo)
                                .orderByAsc(LogisticsOrderItem::getId))
                .stream()
                .collect(Collectors.groupingBy(LogisticsOrderItem::getLogisticsId));

        for (LogisticsOrderVO vo : records) {
            List<LogisticsOrderItem> items = byOrder.getOrDefault(vo.getId(), List.of());
            vo.setItemCount(items.size());
            vo.setProductSummary(summaryOf(items));
        }
    }

    private String summaryOf(List<LogisticsOrderItem> items) {
        if (items == null || items.isEmpty()) {
            return "—";
        }
        String names = items.stream()
                .limit(SUMMARY_NAME_LIMIT)
                .map(LogisticsOrderItem::getProductName)
                .collect(Collectors.joining("、"));
        return items.size() > SUMMARY_NAME_LIMIT ? names + " 等 " + items.size() + " 款" : names;
    }

    /** 明细里按商品名模糊找单号：客户往往只记得商品名，不记得运单号 */
    private List<Long> orderIdsByProductName(String keyword) {
        return itemMapper.selectList(Wrappers.<LogisticsOrderItem>lambdaQuery()
                        .select(LogisticsOrderItem::getLogisticsId)
                        .like(LogisticsOrderItem::getProductName, keyword)
                        .groupBy(LogisticsOrderItem::getLogisticsId)
                        .last("LIMIT 500"))
                .stream()
                .map(LogisticsOrderItem::getLogisticsId)
                .distinct()
                .toList();
    }

    private List<LogisticsOrderItem> itemsOf(Long orderId) {
        return itemMapper.selectList(Wrappers.<LogisticsOrderItem>lambdaQuery()
                .eq(LogisticsOrderItem::getLogisticsId, orderId)
                .orderByAsc(LogisticsOrderItem::getSortNo)
                .orderByAsc(LogisticsOrderItem::getId));
    }

    private long countByStatus(String status) {
        return orderMapper.selectCount(Wrappers.<LogisticsOrder>lambdaQuery()
                .eq(LogisticsOrder::getStatus, status));
    }

    /**
     * 把操作留痕追加到备注：`[2026-11-16 10:30 张三] 取消：客户改地址`
     * <p>
     * 取消原因、到达确认人之类的信息没有独立字段，直接追加在备注里最省事，
     * 也不会因为「编辑时清空备注」而丢历史 —— 编辑弹窗只改业务字段，不动这段留痕。
     */
    private String appendRemark(String origin, SysUser user, String targetStatus, String note, LocalDateTime time) {
        StringBuilder sb = new StringBuilder();
        if (StringUtils.hasText(origin)) {
            sb.append(origin.trim()).append('\n');
        }
        sb.append('[').append(time.format(REMARK_TIME)).append(' ')
                .append(user.getRealName()).append("] ")
                .append(LogisticsOrderConverter.actionTextOf(targetStatus));
        if (StringUtils.hasText(note)) {
            sb.append('：').append(note.trim());
        }
        String result = sb.toString();
        // 超长时保留尾部：最新的留痕比最早的更重要
        return result.length() <= REMARK_MAX_LENGTH
                ? result
                : result.substring(result.length() - REMARK_MAX_LENGTH);
    }

    private LogisticsOrder getExisting(Long id) {
        LogisticsOrder order = orderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, "物流单不存在或已被删除");
        }
        return order;
    }

    private void requireEditable(LogisticsOrder order, String action) {
        if (!LogisticsOrderStatus.isEditable(order.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "只有「已创建」的物流单可以" + action + "，当前状态："
                            + LogisticsOrderStatus.labelOf(order.getStatus()));
        }
    }

    /** 单号：LO + yyyyMMdd + 4 位，同一天从 0001 起，撞号往后找 */
    private String generateNo() {
        String prefix = NO_PREFIX + LocalDate.now().format(NO_DATE);
        for (int seq = 1; seq <= 9999; seq++) {
            String candidate = prefix + String.format("%04d", seq);
            if (orderMapper.selectCount(Wrappers.<LogisticsOrder>lambdaQuery()
                    .eq(LogisticsOrder::getOrderNo, candidate)) == 0) {
                return candidate;
            }
        }
        throw new BusinessException(ResultCode.BUSINESS_ERROR, "当日物流单号已用尽，请手动填写单号");
    }

    private void checkNoUnique(String orderNo, Long excludeId) {
        LambdaQueryWrapper<LogisticsOrder> wrapper = Wrappers.<LogisticsOrder>lambdaQuery()
                .eq(LogisticsOrder::getOrderNo, orderNo);
        if (excludeId != null) {
            wrapper.ne(LogisticsOrder::getId, excludeId);
        }
        wrapper.last("LIMIT 1");
        if (orderMapper.selectOne(wrapper) != null) {
            throw new BusinessException(ResultCode.DATA_ALREADY_EXISTS, "单号已存在：" + orderNo);
        }
    }

    /**
     * 写操作放行条件：物流岗（专员 / 主管）或管理级。
     * <p>
     * 不能用 requireManager：物流专员是执行级，但录单、发货本来就是他的活。
     */
    private SysUser requireOperator() {
        SysUser me = currentUserService.require();
        if (!UserRole.isLogistics(me.getRole()) && !UserRole.isAdmin(me.getRole())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只有物流岗与管理层可以维护物流单");
        }
        return me;
    }

    private static String defaultIfBlank(String value, String fallback) {
        return StringUtils.hasText(value) ? value.trim() : fallback;
    }

    /** 把发货留痕追加到销售订单备注末尾；超长截掉最早内容，保留最新留痕 */
    private static String appendSalesRemark(String origin, String line) {
        String next = StringUtils.hasText(origin) ? origin.trim() + "\n" + line : line;
        return next.length() <= SALES_REMARK_MAX_LENGTH
                ? next
                : next.substring(next.length() - SALES_REMARK_MAX_LENGTH);
    }

    private static String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
