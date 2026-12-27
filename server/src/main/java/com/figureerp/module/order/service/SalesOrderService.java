package com.figureerp.module.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.figureerp.common.constant.UserRole;
import com.figureerp.common.exception.BusinessException;
import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.ResultCode;
import com.figureerp.module.order.constant.SalesChannel;
import com.figureerp.module.order.constant.SalesOrderStatus;
import com.figureerp.module.order.converter.SalesOrderConverter;
import com.figureerp.module.order.dto.SalesOrderApprovalRequest;
import com.figureerp.module.order.dto.SalesOrderItemRequest;
import com.figureerp.module.order.dto.SalesOrderQuery;
import com.figureerp.module.order.dto.SalesOrderSaveRequest;
import com.figureerp.module.order.dto.SalesOrderStatusRequest;
import com.figureerp.module.order.entity.SalesOrder;
import com.figureerp.module.order.entity.SalesOrderItem;
import com.figureerp.module.order.mapper.SalesOrderItemMapper;
import com.figureerp.module.order.mapper.SalesOrderMapper;
import com.figureerp.module.order.vo.SalesOrderSummaryVO;
import com.figureerp.module.order.vo.SalesOrderVO;
import com.figureerp.module.customer.entity.KeyCustomer;
import com.figureerp.module.customer.mapper.KeyCustomerMapper;
import com.figureerp.module.order.vo.CustomerPurchaseHistoryVO;
import com.figureerp.module.product.entity.FigureProduct;
import com.figureerp.module.product.mapper.FigureProductMapper;
import com.figureerp.module.stock.entity.Warehouse;
import com.figureerp.module.stock.mapper.WarehouseMapper;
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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 销售订单（全渠道）查询与维护。
 * <p>
 * 设计要点：
 * <ul>
 *   <li><b>只管交易，不管库存</b>：订单记录「谁在哪个渠道买了什么、多少钱」，
 *       库存增减由出库单负责。渠道退单、拆单很频繁，把库存账挂在订单上会被反复冲销。</li>
 *   <li><b>金额只在后端算</b>：明细小计 = 单价 × 件数，实付 = 商品金额 + 运费 - 优惠，
 *       前端只显示不计算，避免两边各算一版差一分钱。</li>
 *   <li><b>状态单向流转</b>：P 待发货 → S 已发货 → D 已完成，P/S 可取消成 X；
 *       判定集中在 {@link SalesOrderStatus#canTransit}。</li>
 * </ul>
 * 权限：查询对所有登录用户开放（客服、财务都要查单）；新增 / 编辑 / 删除 / 状态流转
 * 只给销售岗与管理级 —— 录单是销售专员的日常操作，不能按层级一刀切挡在门外。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SalesOrderService {

    private static final String NO_PREFIX = "SO";
    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter REMARK_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    /** 备注列长度上限，超出时截掉最早的内容、保留最新留痕 */
    private static final int REMARK_MAX_LENGTH = 500;
    /** 客户购买记录单次最多回多少笔，防止极端客户一次拉爆页面 */
    private static final int HISTORY_LIMIT = 200;
    /** receiver_address 列宽，拼接后超长直接报错，避免静默截断 */
    private static final int ADDRESS_MAX_LENGTH = 500;
    /**
     * 市级占位节点：北京 / 上海 / 天津 / 重庆 的「市辖区」，以及省直辖县。
     * 这些名字对收货地址没有意义（会拼成「北京市 市辖区 朝阳区」），拼接时跳过；
     * 但原始值照样存进 city 列，编辑回填联动框要靠它定位到第三级。
     */
    private static final Set<String> PLACEHOLDER_CITIES =
            Set.of("市辖区", "县", "省直辖县级行政区划", "自治区直辖县级行政区划");

    private final SalesOrderMapper orderMapper;
    private final SalesOrderItemMapper itemMapper;
    private final CurrentUserService currentUserService;
    /**
     * 只用来校验 customer_id 是否存在、以及补齐姓名电话。
     * <p>
     * 方向是「订单 → 大客户」单向依赖：客户模块只在 SQL 里读 sales_order 做成交统计，
     * 不反过来注入订单的 Service，所以不会形成循环依赖。
     */
    private final KeyCustomerMapper keyCustomerMapper;
    /**
     * 发货地址（发货仓库）。与客户档案同理，只读仓库主数据，不注入仓储 Service：
     * 避免订单与库存之间形成循环依赖（库存这边以后若要按订单出库，也让库存单向依赖订单）。
     */
    private final WarehouseMapper warehouseMapper;
    /**
     * 只用来在保存明细时回查商品建议零售价（快照进 sales_order_item.retail_price），
     * 并判定订单是否需要走低价审批。
     */
    private final FigureProductMapper figureProductMapper;

    /* ================= 查询 ================= */

    /**
     * 分页查询订单，按下单时间倒序（最新卖出的在最上面）。
     * <p>
     * keyword 除订单号 / 客户 / 电话外还会去明细里找商品名：
     * 买家常只报「那款初音到了没」，按商品名能直接定位到单。
     * 商品名匹配先在明细表取出一批 order_id 再回主表 or，避免大表 join。
     */
    public PageResult<SalesOrderVO> page(SalesOrderQuery query) {
        LambdaQueryWrapper<SalesOrder> wrapper = Wrappers.lambdaQuery();

        if (StringUtils.hasText(query.getChannel())) {
            wrapper.eq(SalesOrder::getChannel, query.getChannel().trim());
        }
        if (StringUtils.hasText(query.getStatus())) {
            wrapper.eq(SalesOrder::getStatus, query.getStatus().trim());
        }
        if (query.getStartDate() != null) {
            wrapper.ge(SalesOrder::getOrderTime, query.getStartDate().atStartOfDay());
        }
        if (query.getEndDate() != null) {
            // 用「次日零点前」而不是 <= 当天零点，否则当天的单会被漏掉
            wrapper.lt(SalesOrder::getOrderTime, query.getEndDate().plusDays(1).atStartOfDay());
        }
        if (query.getCustomerId() != null) {
            wrapper.eq(SalesOrder::getCustomerId, query.getCustomerId());
        }

        String keyword = StringUtils.hasText(query.getKeyword()) ? query.getKeyword().trim() : null;
        if (keyword != null) {
            List<Long> matchedOrderIds = orderIdsByProductName(keyword);
            wrapper.and(w -> {
                w.like(SalesOrder::getOrderNo, keyword)
                        .or().like(SalesOrder::getCustomerName, keyword)
                        .or().like(SalesOrder::getCustomerPhone, keyword);
                if (!matchedOrderIds.isEmpty()) {
                    w.or().in(SalesOrder::getId, matchedOrderIds);
                }
            });
        }

        wrapper.orderByDesc(SalesOrder::getOrderTime).orderByDesc(SalesOrder::getId);

        Page<SalesOrder> page = orderMapper.selectPage(new Page<>(query.getPage(), query.getSize()), wrapper);
        SysUser me = currentUserService.require();
        boolean approver = UserRole.canManage(me.getRole());
        PageResult<SalesOrderVO> result = PageResult.of(page, order -> {
            SalesOrderVO vo = SalesOrderConverter.toVO(order, false);
            vo.setCanApprove(approver && SalesOrderStatus.PENDING_APPROVAL.equals(order.getStatus()));
            return vo;
        });
        annotateItems(result.records());
        annotateWarehouses(result.records());
        return result;
    }

    /** 订单详情：主表 + 完整明细 */
    public SalesOrderVO detail(Long id) {
        SalesOrder order = getExisting(id);
        SalesOrderVO vo = SalesOrderConverter.toVO(order, true);
        List<SalesOrderItem> items = itemsOf(id);
        vo.setItems(items.stream().map(SalesOrderConverter::toItemVO).toList());
        vo.setItemCount(items.size());
        vo.setProductSummary(SalesOrderConverter.summaryOf(items));
        vo.setBelowRetail(hasBelowRetail(items));
        SysUser me = currentUserService.require();
        vo.setCanApprove(UserRole.canManage(me.getRole())
                && SalesOrderStatus.PENDING_APPROVAL.equals(order.getStatus()));
        annotateWarehouses(List.of(vo));
        return vo;
    }

    /**
     * 某位大客户的购买记录（大客户页面点「查看」）。
     * <p>
     * 一次查回「汇总 + 订单 + 每单明细」，不让前端先拿订单列表再逐单查明细。
     * <p>
     * 两个口径要分清：
     * <ul>
     *   <li><b>汇总</b>（orderCount / totalAmount）剔除已取消单 —— 取消单没产生实际成交；</li>
     *   <li><b>列表</b>仍带上已取消单，并标注「已取消」—— 直接藏起来会让人以为漏单了。</li>
     * </ul>
     * 单次最多回 {@value #HISTORY_LIMIT} 笔：极端客户上千单时，一次全量返回会拖死页面，
     * 真要翻更早的单，去订单列表按客户筛选更合适。
     */
    public CustomerPurchaseHistoryVO purchaseHistory(Long customerId) {
        currentUserService.require();

        KeyCustomer customer = keyCustomerMapper.selectById(customerId);
        if (customer == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, "客户不存在或已被删除");
        }

        List<SalesOrder> orders = orderMapper.selectList(Wrappers.<SalesOrder>lambdaQuery()
                .eq(SalesOrder::getCustomerId, customerId)
                .orderByDesc(SalesOrder::getOrderTime)
                .orderByDesc(SalesOrder::getId)
                .last("LIMIT " + HISTORY_LIMIT));
        if (orders.isEmpty()) {
            return new CustomerPurchaseHistoryVO(customerId, customer.getName(), 0,
                    BigDecimal.ZERO, null, null, List.of());
        }

        List<Long> ids = orders.stream().map(SalesOrder::getId).toList();
        Map<Long, List<SalesOrderItem>> grouped = itemMapper.selectList(Wrappers.<SalesOrderItem>lambdaQuery()
                        .in(SalesOrderItem::getOrderId, ids)
                        .orderByAsc(SalesOrderItem::getSortNo))
                .stream()
                .collect(Collectors.groupingBy(SalesOrderItem::getOrderId));

        List<SalesOrder> valid = orders.stream()
                .filter(o -> !SalesOrderStatus.CANCELLED.equals(o.getStatus()))
                .toList();
        BigDecimal total = valid.stream()
                .map(o -> nz(o.getPayAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        LocalDateTime firstOrderTime = valid.stream()
                .map(SalesOrder::getOrderTime).filter(Objects::nonNull)
                .min(Comparator.naturalOrder()).orElse(null);
        LocalDateTime lastOrderTime = valid.stream()
                .map(SalesOrder::getOrderTime).filter(Objects::nonNull)
                .max(Comparator.naturalOrder()).orElse(null);

        List<CustomerPurchaseHistoryVO.Order> rows = orders.stream().map(o -> {
            List<CustomerPurchaseHistoryVO.Line> lines = grouped.getOrDefault(o.getId(), List.of()).stream()
                    .map(i -> new CustomerPurchaseHistoryVO.Line(
                            i.getProductName(), i.getProductCode(), i.getQuantity(), i.getUnitPrice(), i.getAmount()))
                    .toList();
            return new CustomerPurchaseHistoryVO.Order(
                    o.getId(), o.getOrderNo(), o.getChannel(), SalesChannel.labelOf(o.getChannel()),
                    o.getStatus(), SalesOrderStatus.labelOf(o.getStatus()),
                    o.getOrderTime(), o.getPayAmount(), o.getTotalQuantity(), lines);
        }).toList();

        return new CustomerPurchaseHistoryVO(customerId, customer.getName(), valid.size(),
                total.setScale(2, RoundingMode.HALF_UP), firstOrderTime, lastOrderTime, rows);
    }

    /**
     * 顶部指标。
     * <p>
     * 本月销售额按实付金额求和、排除已取消 —— 取消 / 退款的单算进来会让报表虚高。
     */
    public SalesOrderSummaryVO summary() {
        LocalDateTime monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay();

        SalesOrderSummaryVO vo = new SalesOrderSummaryVO();
        vo.setTotal(orderMapper.selectCount(null));
        vo.setPending(orderMapper.selectCount(Wrappers.<SalesOrder>lambdaQuery()
                .eq(SalesOrder::getStatus, SalesOrderStatus.PENDING)));
        vo.setPendingApproval(orderMapper.selectCount(Wrappers.<SalesOrder>lambdaQuery()
                .eq(SalesOrder::getStatus, SalesOrderStatus.PENDING_APPROVAL)));

        // 本月订单 / 销售额排除已取消与已驳回：取消 / 驳回的单没有产生实际成交
        List<SalesOrder> monthOrders = orderMapper.selectList(Wrappers.<SalesOrder>lambdaQuery()
                .ge(SalesOrder::getOrderTime, monthStart)
                .notIn(SalesOrder::getStatus, SalesOrderStatus.CANCELLED, SalesOrderStatus.REJECTED));
        vo.setMonthOrders(monthOrders.size());
        BigDecimal amount = monthOrders.stream()
                .map(SalesOrder::getPayAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        vo.setMonthAmount(amount.setScale(2, RoundingMode.HALF_UP));
        return vo;
    }

    /** 渠道 + 状态下拉字典 */
    public Map<String, Object> dicts() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("channels", SalesChannel.dict());
        result.put("statuses", SalesOrderStatus.dict());
        return result;
    }

    /* ================= 写操作 ================= */

    @Transactional(rollbackFor = Exception.class)
    public Long create(SalesOrderSaveRequest req) {
        SysUser user = requireWriter("新增订单");
        String channel = requireChannel(req.getChannel());

        String no = StringUtils.hasText(req.getOrderNo()) ? req.getOrderNo().trim() : generateNo();
        checkNoUnique(channel, no, null);

        SalesOrder order = new SalesOrder();
        order.setOrderNo(no);
        order.setChannel(channel);
        order.setOperator(user.getRealName());
        applyHeader(order, req);

        List<SalesOrderItem> items = buildItems(req.getItems());
        fillTotals(order, items);
        // 任一行成交单价低于商品建议零售价 → 进入待审批，主管通过后才变成待发货
        boolean belowRetail = hasBelowRetail(items);
        order.setStatus(belowRetail ? SalesOrderStatus.PENDING_APPROVAL : SalesOrderStatus.PENDING);

        orderMapper.insert(order);
        saveItems(order.getId(), items);
        log.info("新增订单 {}（{}）金额 {} 元，{}", no, SalesChannel.labelOf(channel), order.getPayAmount(),
                belowRetail ? "含低于建议零售价的明细，状态：待审批" : "状态：待发货");
        return order.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, SalesOrderSaveRequest req) {
        requireWriter("编辑订单");
        SalesOrder order = getExisting(id);
        if (!SalesOrderStatus.isEditable(order.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "「" + SalesOrderStatus.labelOf(order.getStatus()) + "」的订单不能改商品明细，"
                            + "只有「待发货」可以编辑");
        }

        String channel = requireChannel(req.getChannel());
        String no = StringUtils.hasText(req.getOrderNo()) ? req.getOrderNo().trim() : order.getOrderNo();
        checkNoUnique(channel, no, id);

        order.setOrderNo(no);
        order.setChannel(channel);
        applyHeader(order, req);

        List<SalesOrderItem> items = buildItems(req.getItems());
        fillTotals(order, items);
        // 只有待发货可编辑；改完若出现低于零售价的明细 → 重新进入待审批，并清空旧审批留痕
        boolean belowRetail = hasBelowRetail(items);
        order.setStatus(belowRetail ? SalesOrderStatus.PENDING_APPROVAL : SalesOrderStatus.PENDING);
        order.setApproveUserId(null);
        order.setApproveUserName(null);
        order.setApproveTime(null);
        order.setApproveRemark(null);
        orderMapper.updateById(order);

        // 明细整体替换：先删后插，同一事务内，失败回滚不会留下半截数据
        itemMapper.delete(Wrappers.<SalesOrderItem>lambdaQuery().eq(SalesOrderItem::getOrderId, id));
        saveItems(id, items);
    }

    /**
     * 低价单审批：通过 → 待发货（P）；驳回 → 已驳回（R，终态）。
     * <p>
     * 审批权只给主管级及以上（{@link UserRole#canManage}）：销售专员可录低价单但不能自审。
     * 已通过 / 已驳回 / 已取消的单不允许再次审批；驳回必须写明原因。
     */
    @Transactional(rollbackFor = Exception.class)
    public void approve(Long id, SalesOrderApprovalRequest req) {
        SysUser user = currentUserService.require();
        if (!UserRole.canManage(user.getRole())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只有主管级及以上可以审批订单");
        }
        SalesOrder order = getExisting(id);
        if (!SalesOrderStatus.PENDING_APPROVAL.equals(order.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "订单当前是「" + SalesOrderStatus.labelOf(order.getStatus()) + "」，不需要审批");
        }
        boolean approved = Boolean.TRUE.equals(req.getApproved());
        String remark = trimToNull(req.getRemark());
        if (!approved && remark == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "驳回请填写原因");
        }

        LocalDateTime now = LocalDateTime.now();
        String to = approved ? SalesOrderStatus.PENDING : SalesOrderStatus.REJECTED;
        order.setStatus(to);
        order.setApproveUserId(user.getId());
        order.setApproveUserName(user.getRealName());
        order.setApproveTime(now);
        order.setApproveRemark(remark);
        appendRemark(order, "[" + now.format(REMARK_TIME) + "] "
                + (approved ? "审批通过" : "审批驳回") + (remark == null ? "" : "：" + remark));
        orderMapper.updateById(order);
        log.info("订单 {} 审批{}，操作人 {}", order.getOrderNo(), approved ? "通过" : "驳回", user.getRealName());
    }

    /**
     * 状态流转：P→S 发货、S→D 完成、P/S→X 取消。
     * <p>
     * 顺带把发生时点写进 ship_time / finish_time，
     * 备注追加一行留痕，方便以后追「谁在什么时候改的」。
     */
    @Transactional(rollbackFor = Exception.class)
    public void changeStatus(Long id, SalesOrderStatusRequest req) {
        requireWriter("更新订单状态");
        SalesOrder order = getExisting(id);

        String from = order.getStatus();
        String to = req.getStatus() == null ? null : req.getStatus().trim();
        if (SalesOrderStatus.PENDING_APPROVAL.equals(from)
                && (SalesOrderStatus.PENDING.equals(to) || SalesOrderStatus.REJECTED.equals(to))) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "待审批订单请使用「审批通过 / 审批驳回」，不能直接改状态");
        }
        if (!SalesOrderStatus.canTransit(from, to)) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "订单当前是「" + SalesOrderStatus.labelOf(from) + "」，不能改成「"
                            + SalesOrderStatus.labelOf(to) + "」");
        }

        LocalDateTime now = LocalDateTime.now();
        order.setStatus(to);
        if (SalesOrderStatus.SHIPPED.equals(to)) {
            order.setShipTime(now);
        }
        if (SalesOrderStatus.FINISHED.equals(to)) {
            order.setFinishTime(now);
        }
        if (StringUtils.hasText(req.getRemark())) {
            appendRemark(order, "[" + now.format(REMARK_TIME) + "] "
                    + SalesOrderStatus.labelOf(to) + "：" + req.getRemark().trim());
        }
        orderMapper.updateById(order);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        requireWriter("删除订单");
        SalesOrder order = getExisting(id);
        if (!SalesOrderStatus.isDeletable(order.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "「" + SalesOrderStatus.labelOf(order.getStatus()) + "」的订单不能删除："
                            + "已经发货或完成，产生了真实履约记录。要作废请先取消，已完成的建议保留以便对账");
        }
        itemMapper.delete(Wrappers.<SalesOrderItem>lambdaQuery().eq(SalesOrderItem::getOrderId, id));
        orderMapper.deleteById(id);
    }

    /* ================= 内部方法 ================= */

    /**
     * 写权限：销售岗（销售主管 / 销售专员）或主管级及以上。
     * <p>
     * 销售专员是执行级，但录单本来就是他的活，所以按角色编码放行而不是按层级。
     */
    private SysUser requireWriter(String action) {
        SysUser user = currentUserService.require();
        String role = user.getRole();
        if (UserRole.isSales(role) || UserRole.canManage(role)) {
            return user;
        }
        throw new BusinessException(ResultCode.FORBIDDEN, "只有销售岗或主管可以" + action);
    }

    private String requireChannel(String channel) {
        String code = channel == null ? "" : channel.trim();
        if (!SalesChannel.isValid(code)) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "销售渠道不存在：" + channel);
        }
        return code;
    }

    private SalesOrder getExisting(Long id) {
        SalesOrder order = orderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, "订单不存在或已删除");
        }
        return order;
    }

    private List<SalesOrderItem> itemsOf(Long orderId) {
        return itemMapper.selectList(Wrappers.<SalesOrderItem>lambdaQuery()
                .eq(SalesOrderItem::getOrderId, orderId)
                .orderByAsc(SalesOrderItem::getSortNo)
                .orderByAsc(SalesOrderItem::getId));
    }

    /** 把客户、时间、运费优惠、备注这些表头字段套到实体上（新增与编辑共用） */
    private void applyHeader(SalesOrder order, SalesOrderSaveRequest req) {
        // 关联大客户：先确认档案存在（逻辑删除的取不到），再用档案补齐姓名电话
        KeyCustomer customer = req.getCustomerId() == null ? null : keyCustomerMapper.selectById(req.getCustomerId());
        if (req.getCustomerId() != null && customer == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "关联的大客户不存在或已被删除");
        }
        order.setCustomerId(customer == null ? null : customer.getId());
        // 入参优先、档案兜底：渠道单上的昵称往往和档案姓名不同，用户填了就以用户为准
        order.setCustomerName(trimToNull(req.getCustomerName()) != null
                ? trimToNull(req.getCustomerName())
                : (customer == null ? null : trimToNull(customer.getName())));
        order.setCustomerPhone(trimToNull(req.getCustomerPhone()) != null
                ? trimToNull(req.getCustomerPhone())
                : (customer == null ? null : trimToNull(customer.getPhone())));
        applyWarehouse(order, req);
        order.setProvince(trimToNull(req.getProvince()));
        order.setCity(trimToNull(req.getCity()));
        order.setDistrict(trimToNull(req.getDistrict()));
        order.setAddressDetail(trimToNull(req.getAddressDetail()));
        order.setReceiverAddress(resolveReceiverAddress(req));
        order.setOrderTime(req.getOrderTime());
        order.setFreightAmount(nz(req.getFreightAmount()));
        order.setDiscountAmount(nz(req.getDiscountAmount()));
        order.setRemark(trimToNull(req.getRemark()));
    }

    /* ---------- 发货地址（发货仓库） ---------- */

    /**
     * 发货仓库：入参传了校验后写入；没传时——新增默认取首个「使用中 + 正常仓」（上海库），
     * 编辑保留原值。退货仓不能作为发货地址。
     */
    private void applyWarehouse(SalesOrder order, SalesOrderSaveRequest req) {
        Long requested = req.getWarehouseId();
        if (requested != null) {
            Warehouse warehouse = warehouseMapper.selectById(requested);
            if (warehouse == null) {
                throw new BusinessException(ResultCode.PARAM_INVALID, "发货仓库不存在或已被删除");
            }
            if ("Y".equalsIgnoreCase(warehouse.getIsReturn())) {
                throw new BusinessException(ResultCode.PARAM_INVALID, "退货仓不能作为发货地址");
            }
            order.setWarehouseId(warehouse.getId());
            return;
        }
        if (order.getWarehouseId() == null) {
            order.setWarehouseId(defaultWarehouseId());
        }
    }

    /** 默认发货仓：首个「使用中 + 正常仓」，按 sort_no、id 升序（当前即上海库） */
    private Long defaultWarehouseId() {
        List<Warehouse> list = warehouseMapper.selectList(Wrappers.<Warehouse>lambdaQuery()
                .eq(Warehouse::getIsReturn, "N")
                .eq(Warehouse::getStatus, "A")
                .orderByAsc(Warehouse::getSortNo)
                .orderByAsc(Warehouse::getId)
                .last("LIMIT 1"));
        return list.isEmpty() ? null : list.get(0).getId();
    }

    /**
     * 补齐发货仓库名称 / 地址（列表、详情共用）。
     * 一次批量查出整页用到的仓库，避免逐单查询；仓库被删除时名称留空，前端显示「—」。
     */
    private void annotateWarehouses(List<SalesOrderVO> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        Set<Long> warehouseIds = records.stream()
                .map(SalesOrderVO::getWarehouseId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (warehouseIds.isEmpty()) {
            return;
        }
        Map<Long, Warehouse> warehouses = warehouseMapper.selectBatchIds(warehouseIds).stream()
                .collect(Collectors.toMap(Warehouse::getId, w -> w));
        for (SalesOrderVO vo : records) {
            Warehouse warehouse = vo.getWarehouseId() == null ? null : warehouses.get(vo.getWarehouseId());
            if (warehouse != null) {
                vo.setWarehouseName(warehouse.getWarehouseName());
                vo.setWarehouseAddress(warehouse.getWarehouseAddress());
            }
        }
    }

    /* ---------- 收货地址 ---------- */

    /**
     * 收货地址：省 / 市 / 区三段 + 门牌号 → 完整地址。
     * <p>
     * 为什么由后端拼：前端多处要显示地址（列表、详情、物流面单、导出），
     * 每处拼一遍必然出现「广东省深圳市南山区」和「广东省 深圳市 南山区」两种格式。
     * 三段原始值另外存列，以后按省统计运费、改地址回填联动框都能直接用，不用再解析字符串。
     * <p>
     * 兼容两路入参：
     * <ul>
     *   <li>新前端：传 province / city / district / addressDetail，完整地址这里拼；</li>
     *   <li>老前端或接口直传：三段都没有，读 receiverAddress 整串原样保存（含「公司前台代收」这类写法）。</li>
     * </ul>
     * 直辖市与省直辖县的市级节点是「市辖区 / 县」这种占位层，地址里不写，拼接时跳过。
     */
    private String resolveReceiverAddress(SalesOrderSaveRequest req) {
        String province = trimToNull(req.getProvince());
        String city = trimToNull(req.getCity());
        String district = trimToNull(req.getDistrict());
        String detail = trimToNull(req.getAddressDetail());
        String legacy = trimToNull(req.getReceiverAddress());

        if (province == null && city == null && district == null) {
            // 没走三级联动：只填了门牌号（可能是一整串地址），或者根本没填
            return detail != null ? detail : legacy;
        }
        if (province == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "收货地址请先选择省份，再选城市");
        }
        if (city == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "收货地址请选择城市");
        }
        if (district == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "收货地址请选择区 / 县");
        }

        StringBuilder address = new StringBuilder();
        appendAddressPart(address, province);
        if (!PLACEHOLDER_CITIES.contains(city)) {
            appendAddressPart(address, city);
        }
        appendAddressPart(address, district);
        appendAddressPart(address, detail);

        String value = address.toString();
        if (value.length() > ADDRESS_MAX_LENGTH) {
            throw new BusinessException(ResultCode.PARAM_INVALID,
                    "收货地址过长（" + value.length() + " 字），请精简门牌号（最多 " + ADDRESS_MAX_LENGTH + " 字）");
        }
        return value.isEmpty() ? null : value;
    }

    private static void appendAddressPart(StringBuilder sb, String part) {
        if (part == null || part.isBlank()) {
            return;
        }
        if (sb.length() > 0) {
            sb.append(' ');
        }
        sb.append(part);
    }

    /**
     * 明细入参 → 实体（小计在这里算，落库后即固定）。
     * <p>
     * 顺带回查商品档案写建议零售价快照：前端传的单价可能被改，但零售价基准只认商品档案，
     * 保证「是否低于零售价」的判定不被前端绕过；未关联商品 / 商品已删除 / 未设零售价时为 null。
     */
    private List<SalesOrderItem> buildItems(List<SalesOrderItemRequest> requests) {
        if (requests == null || requests.isEmpty()) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "请至少添加一款商品");
        }
        Set<Long> productIds = requests.stream()
                .map(SalesOrderItemRequest::getProductId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, FigureProduct> products = productIds.isEmpty()
                ? Map.of()
                : figureProductMapper.selectBatchIds(productIds).stream()
                        .collect(Collectors.toMap(FigureProduct::getId, p -> p));

        List<SalesOrderItem> items = new ArrayList<>(requests.size());
        for (SalesOrderItemRequest req : requests) {
            SalesOrderItem item = new SalesOrderItem();
            item.setProductId(req.getProductId());
            item.setProductName(req.getProductName().trim());
            item.setProductCode(trimToNull(req.getProductCode()));
            BigDecimal price = nz(req.getUnitPrice());
            int qty = req.getQuantity() == null ? 0 : req.getQuantity();
            if (qty < 1) {
                throw new BusinessException(ResultCode.PARAM_INVALID, "「" + item.getProductName() + "」的件数至少为 1");
            }
            item.setUnitPrice(price.setScale(2, RoundingMode.HALF_UP));
            FigureProduct product = req.getProductId() == null ? null : products.get(req.getProductId());
            item.setRetailPrice(product == null || product.getRetailPrice() == null
                    ? null
                    : product.getRetailPrice().setScale(2, RoundingMode.HALF_UP));
            item.setQuantity(qty);
            item.setAmount(price.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP));
            item.setRemark(trimToNull(req.getRemark()));
            items.add(item);
        }
        return items;
    }

    /** 明细里是否存在低于建议零售价的行（低价单审批触发条件） */
    private static boolean hasBelowRetail(List<SalesOrderItem> items) {
        return items != null && items.stream().anyMatch(SalesOrderConverter::isBelowRetail);
    }

    /**
     * 汇总金额。
     * <p>
     * 实付 = 商品金额 + 运费 - 优惠；优惠大于货款时按 0 收口，
     * 不写负数（负数实付对账时会被当成退款，容易看错）。
     */
    private void fillTotals(SalesOrder order, List<SalesOrderItem> items) {
        int qty = items.stream()
                .mapToInt(i -> i.getQuantity() == null ? 0 : i.getQuantity())
                .sum();
        BigDecimal itemAmount = items.stream()
                .map(SalesOrderItem::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal freight = nz(order.getFreightAmount());
        BigDecimal discount = nz(order.getDiscountAmount());
        BigDecimal pay = itemAmount.add(freight).subtract(discount);
        if (pay.signum() < 0) {
            pay = BigDecimal.ZERO;
        }

        order.setTotalQuantity(qty);
        order.setItemAmount(itemAmount.setScale(2, RoundingMode.HALF_UP));
        order.setFreightAmount(freight.setScale(2, RoundingMode.HALF_UP));
        order.setDiscountAmount(discount.setScale(2, RoundingMode.HALF_UP));
        order.setPayAmount(pay.setScale(2, RoundingMode.HALF_UP));
    }

    private void saveItems(Long orderId, List<SalesOrderItem> items) {
        int sort = 0;
        for (SalesOrderItem item : items) {
            item.setOrderId(orderId);
            item.setSortNo(sort++);
            itemMapper.insert(item);
        }
    }

    /**
     * 列表补明细摘要（行数 + 商品名摘要）。
     * <p>
     * 一次把当前页所有订单的明细查回来按 orderId 分组，
     * 不要每条订单查一次 —— 那是典型的 N+1。
     */
    private void annotateItems(List<SalesOrderVO> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        List<Long> ids = records.stream().map(SalesOrderVO::getId).toList();
        Map<Long, List<SalesOrderItem>> grouped = itemMapper.selectList(Wrappers.<SalesOrderItem>lambdaQuery()
                        .in(SalesOrderItem::getOrderId, ids)
                        .orderByAsc(SalesOrderItem::getSortNo))
                .stream()
                .collect(Collectors.groupingBy(SalesOrderItem::getOrderId));

        for (SalesOrderVO vo : records) {
            List<SalesOrderItem> items = grouped.getOrDefault(vo.getId(), List.of());
            vo.setItemCount(items.size());
            vo.setProductSummary(SalesOrderConverter.summaryOf(items));
            vo.setBelowRetail(hasBelowRetail(items));
        }
    }

    /** 明细里按商品名反查订单 ID（关键字搜索用） */
    private List<Long> orderIdsByProductName(String keyword) {
        return itemMapper.selectList(Wrappers.<SalesOrderItem>lambdaQuery()
                        .like(SalesOrderItem::getProductName, keyword))
                .stream()
                .map(SalesOrderItem::getOrderId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    /** 单号：SO + yyyyMMdd + 4 位序号，跳过当天已用的号 */
    private String generateNo() {
        String prefix = NO_PREFIX + LocalDate.now().format(NO_DATE);
        for (int seq = 1; seq <= 9999; seq++) {
            String candidate = prefix + String.format("%04d", seq);
            if (orderMapper.selectCount(Wrappers.<SalesOrder>lambdaQuery()
                    .eq(SalesOrder::getOrderNo, candidate)) == 0) {
                return candidate;
            }
        }
        throw new BusinessException(ResultCode.BUSINESS_ERROR, "当日订单号已用尽，请手动填写订单号");
    }

    /**
     * 同一渠道内订单号不许重复。
     * <p>
     * 不做成数据库唯一索引：不同渠道的原始单号可能撞车（都是 8 位数字很常见），
     * 唯一性只在「渠道 + 单号」这层成立，而且逻辑删除后允许重新录同一个号。
     */
    private void checkNoUnique(String channel, String orderNo, Long excludeId) {
        LambdaQueryWrapper<SalesOrder> wrapper = Wrappers.<SalesOrder>lambdaQuery()
                .eq(SalesOrder::getChannel, channel)
                .eq(SalesOrder::getOrderNo, orderNo);
        if (excludeId != null) {
            wrapper.ne(SalesOrder::getId, excludeId);
        }
        if (orderMapper.selectCount(wrapper) > 0) {
            throw new BusinessException(ResultCode.DATA_ALREADY_EXISTS,
                    "该渠道下已存在订单号：" + orderNo);
        }
    }

    /** 备注追加一行；超过列长时截掉最早的内容，保住最近的操作留痕 */
    private void appendRemark(SalesOrder order, String line) {
        String old = StringUtils.hasText(order.getRemark()) ? order.getRemark() : "";
        String next = old.isBlank() ? line : old + "\n" + line;
        if (next.length() > REMARK_MAX_LENGTH) {
            next = next.substring(next.length() - REMARK_MAX_LENGTH);
        }
        order.setRemark(next);
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
