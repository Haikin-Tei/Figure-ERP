-- ============================================================
-- 手办管家 Figure-ERP 数据库初始化脚本
-- 说明：可重复执行（IF NOT EXISTS），不会删除已有数据
-- ============================================================

CREATE DATABASE IF NOT EXISTS `figure_erp`
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_general_ci;

USE `figure_erp`;

-- ------------------------------------------------------------
-- 系统用户（员工）
-- 一条记录 = 一名员工，登录用 username + password，
-- 其余字段用于展示。
-- 初始管理员由后端 DataInitializer 在用户表为空时自动创建。
-- ------------------------------------------------------------
-- 角色（role）说明：
--   角色的可选值与权限层级由后端 UserRole 枚举维护，表里只存编码，不存文案：
--     管理级 3：ADMIN 管理员、GM 总经理           → 可维护员工账号 + 全部业务
--     主管级 2：FINANCE/SALES/LOGISTICS/HR_MANAGER → 可维护业务数据
--     执行级 1：对应的 *_STAFF 专员                → 只读业务数据
--     MANAGER / STAFF 是旧版通用角色，仅为兼容存量账号保留
--   新增角色只在枚举里加一行，不用改表结构（varchar 存编码）。
--   role 不设默认值：员工录入时必须明确选择，避免新账号默认拿到某个角色。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_user`
(
    `id`             bigint       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `username`       varchar(50)  NOT NULL COMMENT '登录账号',
    `real_name`      varchar(50)  NOT NULL COMMENT '员工姓名',
    `password`       varchar(100) NOT NULL COMMENT '密码（BCrypt 哈希，非明文）',
    `role`           varchar(20)  NOT NULL COMMENT '角色（必填）：ADMIN管理员 GM总经理 / 财务、销售、物流、人事各自主管与专员 / MANAGER主管(旧) STAFF员工(旧)，取值见 UserRole 枚举',
    `avatar`         varchar(255)          DEFAULT NULL COMMENT '头像地址',
    `gender`         varchar(10)           DEFAULT NULL COMMENT '性别：MALE男 FEMALE女 UNKNOWN未知；明文可见',
    `birth_date`     date                  DEFAULT NULL COMMENT '出生日期；明文可见',
    `id_card`        varchar(32)           DEFAULT NULL COMMENT '身份证号（明文入库，出参按权限掩码：仅管理级可见完整）',
    `native_place`   varchar(100)          DEFAULT NULL COMMENT '籍贯；明文可见',
    `household_address` varchar(300)       DEFAULT NULL COMMENT '户籍地址；明文可见',
    `intro`          varchar(500)          DEFAULT NULL COMMENT '员工介绍',
    `remark`         varchar(500)          DEFAULT NULL COMMENT '备注',
    `status`         tinyint      NOT NULL DEFAULT 1 COMMENT '状态：1启用 0停用',
    `last_login_time` datetime             DEFAULT NULL COMMENT '最后登录时间',
    `create_time`    datetime              DEFAULT NULL COMMENT '创建时间',
    `update_time`    datetime              DEFAULT NULL COMMENT '更新时间',
    `deleted`        tinyint      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_username` (`username`),
    KEY `idx_role` (`role`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='系统用户（员工）';

-- ------------------------------------------------------------
-- 员工信息变更单
-- 一条记录 = 人事专员提交的一次员工档案修改申请。
--   提交后原员工档案不动；人事主管审批通过才把 after_data 写回 sys_user。
--   驳回 / 撤销都不留改动，只保留单据痕迹。
--   before_data / after_data 存整份可编辑字段的 JSON 快照（含身份证号明文），
--   出参时按当前登录人权限对身份证号做掩码，人事岗拿不到明文。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_user_change`
(
    `id`              bigint       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `change_no`       varchar(32)  NOT NULL COMMENT '变更单号：UPC+yyyyMMdd+4位',
    `target_user_id`  bigint       NOT NULL COMMENT '被修改的员工 sys_user.id',
    `target_name`     varchar(50)           DEFAULT NULL COMMENT '被修改员工姓名快照（列表展示用）',
    `applicant_id`    bigint       NOT NULL COMMENT '提交人 sys_user.id',
    `applicant_name`  varchar(50)           DEFAULT NULL COMMENT '提交人姓名快照',
    `status`          varchar(2)   NOT NULL DEFAULT 'P' COMMENT '状态：P待审批 A已通过 R已驳回 C已撤销',
    `before_data`     text         NOT NULL COMMENT '提交前员工可编辑字段快照（JSON）',
    `after_data`      text         NOT NULL COMMENT '申请修改后的字段快照（JSON）',
    `reason`          varchar(500)          DEFAULT NULL COMMENT '申请事由',
    `approver_id`     bigint                DEFAULT NULL COMMENT '审批人 sys_user.id',
    `approver_name`   varchar(50)           DEFAULT NULL COMMENT '审批人姓名快照',
    `approve_remark`  varchar(500)          DEFAULT NULL COMMENT '审批意见',
    `apply_time`      datetime              DEFAULT NULL COMMENT '提交时间',
    `approve_time`    datetime              DEFAULT NULL COMMENT '审批时间',
    `create_time`     datetime              DEFAULT NULL COMMENT '创建时间',
    `update_time`     datetime              DEFAULT NULL COMMENT '更新时间',
    `deleted`         tinyint      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_change_no` (`change_no`),
    KEY `idx_status_apply` (`status`, `apply_time`),
    KEY `idx_target_user` (`target_user_id`),
    KEY `idx_applicant` (`applicant_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='员工信息变更单（专员申请，人事主管审批）';

-- ------------------------------------------------------------
-- 物流价格
-- 一条记录 = 某供应商 从某出发地 到某目的地 的一档价格。
--
-- 计价模型：国内快递通用的「首重 + 续重」
--   重量 ≤ first_weight                 → 总价 = first_price
--   重量 > first_weight                 → 总价 = first_price
--                                        + ceil((重量 - first_weight) / additional_weight) * additional_price
--
-- dest_city 为空表示「该省全省统一价」，填了城市则只对该城市生效
-- （查询时城市级优先于省级，用于新疆/西藏等需要按城市细调的场景）。
--
-- 初始数据由后端 LogisticsDataInitializer 在表为空时按区域基准价生成，
-- 覆盖 8 家供应商 × 34 个省级行政区。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `logistics_price`
(
    `id`                bigint       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `supplier_code`     varchar(20)  NOT NULL COMMENT '物流供应商编码，见 LogisticsSupplier 枚举',
    `origin_province`   varchar(30)  NOT NULL DEFAULT '上海市' COMMENT '出发地-省',
    `origin_city`       varchar(30)  NOT NULL DEFAULT '上海市' COMMENT '出发地-市',
    `origin_district`   varchar(30)           DEFAULT '浦东新区' COMMENT '出发地-区/县',
    `dest_province`     varchar(30)  NOT NULL COMMENT '目的地-省',
    `dest_city`         varchar(30)           DEFAULT NULL COMMENT '目的地-市，为空表示全省统一价',
    `first_weight`      decimal(6, 2) NOT NULL DEFAULT 1.00 COMMENT '首重重量（kg）',
    `first_price`       decimal(8, 2) NOT NULL COMMENT '首重价格（元）',
    `additional_weight` decimal(6, 2) NOT NULL DEFAULT 1.00 COMMENT '续重单位（kg）',
    `additional_price`  decimal(8, 2) NOT NULL COMMENT '续重单价（元）',
    `estimated_days`    int                   DEFAULT NULL COMMENT '预计时效（天）',
    `status`            tinyint      NOT NULL DEFAULT 1 COMMENT '状态：1启用 0停用',
    `remark`            varchar(255)          DEFAULT NULL COMMENT '备注',
    `create_time`       datetime              DEFAULT NULL COMMENT '创建时间',
    `update_time`       datetime              DEFAULT NULL COMMENT '更新时间',
    `deleted`           tinyint      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    KEY `idx_supplier_dest` (`supplier_code`, `dest_province`, `dest_city`),
    KEY `idx_origin` (`origin_province`, `origin_city`),
    KEY `idx_status` (`status`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='物流价格（首重+续重）';

-- ------------------------------------------------------------
-- 物流价格变更单（审批流主表）
-- 一次提交 = 一张变更单，单里可以有多条价格改动（批量设置全国价就是 34 条）。
--
-- 为什么单独建表而不是给 logistics_price 加个「待审批状态」：
--   1) 批量设置一次改 34 条，按条审批会刷出 34 条待办，审批人无法判断这是不是同一次调整；
--   2) 变更期间的旧价与变更后的新价必须同时存在，否则驳回时没有依据可以还原；
--   3) 变更单是「谁提的、谁审的、为什么」的留痕载体，价格表本身不该混入流程字段。
--
-- 审批层级（required_level）：
--   1 物流专员提交 → 2，由物流主管或管理级审批；
--   2 物流主管提交 → 3，由管理级审批；
--   3 管理级提交   → 3，由另一名管理级审批（申请人不能审自己的单）。
--
-- 状态沿用 ApplyStatus：P 待审批 / A 已通过 / R 已驳回 / C 已撤销。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `logistics_price_change`
(
    `id`                 bigint       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `change_no`          varchar(30)  NOT NULL COMMENT '变更单号：LPC + yyyyMMdd + 4 位序号',
    `change_type`        char(1)      NOT NULL COMMENT '变更类型：S单条新增 U单条修改 D单条删除 T启停 B批量设置',
    `supplier_code`      varchar(20)           DEFAULT NULL COMMENT '涉及的物流供应商（批量与单条都有值）',
    `origin_province`    varchar(30)           DEFAULT NULL COMMENT '出发地-省，用于列表摘要',
    `origin_city`        varchar(30)           DEFAULT NULL COMMENT '出发地-市',
    `origin_district`    varchar(30)           DEFAULT NULL COMMENT '出发地-区/县',
    `item_count`         int          NOT NULL DEFAULT 0 COMMENT '明细条数',
    `title`              varchar(200)          DEFAULT NULL COMMENT '摘要：如「顺丰速运 · 上海市 → 全国 34 条」',
    `reason`             varchar(255)          DEFAULT NULL COMMENT '提交说明 / 变更原因',
    `status`             char(1)      NOT NULL DEFAULT 'P' COMMENT 'P待审批 A已通过 R已驳回 C已撤销',
    `required_level`     int          NOT NULL COMMENT '需要的审批层级：2 物流主管 / 3 管理级',
    `apply_user_id`      bigint       NOT NULL COMMENT '申请人，sys_user.id',
    `apply_user_name`    varchar(50)           DEFAULT NULL COMMENT '申请人姓名快照',
    `apply_role`         varchar(30)           DEFAULT NULL COMMENT '申请人角色编码快照',
    `apply_time`         datetime              DEFAULT NULL COMMENT '提交时间',
    `approve_user_id`    bigint                DEFAULT NULL COMMENT '审批人，sys_user.id',
    `approve_user_name`  varchar(50)           DEFAULT NULL COMMENT '审批人姓名快照',
    `approve_time`       datetime              DEFAULT NULL COMMENT '审批时间',
    `approve_remark`     varchar(255)          DEFAULT NULL COMMENT '审批意见 / 驳回原因',
    `create_time`        datetime              DEFAULT NULL COMMENT '创建时间',
    `update_time`        datetime              DEFAULT NULL COMMENT '更新时间',
    `deleted`            tinyint      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    KEY `idx_change_no` (`change_no`),
    KEY `idx_status_apply` (`status`, `apply_time`),
    KEY `idx_apply_user` (`apply_user_id`),
    KEY `idx_supplier_code` (`supplier_code`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='物流价格变更单（审批流）';

-- ------------------------------------------------------------
-- 物流价格变更明细
-- 一行 = 一条价格的改动。before_* 存提交那一刻的旧值，
-- 驳回 / 撤销时按它把 logistics_price 还原，详情页也用它显示「12.00 → 15.00」。
--
-- action：
--   CREATE 新增（price_id 为空）
--   UPDATE 修改（price_id 有值）
--   DELETE 删除（审批通过才真正逻辑删除）
--   STATUS 启用/停用（只改 status）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `logistics_price_change_item`
(
    `id`                    bigint         NOT NULL AUTO_INCREMENT COMMENT '主键',
    `change_id`             bigint         NOT NULL COMMENT '所属变更单 logistics_price_change.id',
    `price_id`              bigint                  DEFAULT NULL COMMENT '目标价格 logistics_price.id；新增时为空',
    `action`                varchar(6)     NOT NULL COMMENT 'CREATE新增 UPDATE修改 DELETE删除 STATUS启停',
    `supplier_code`         varchar(20)    NOT NULL COMMENT '物流供应商编码',
    `origin_province`       varchar(30)    NOT NULL COMMENT '出发地-省',
    `origin_city`           varchar(30)    NOT NULL COMMENT '出发地-市',
    `origin_district`       varchar(30)             DEFAULT NULL COMMENT '出发地-区/县',
    `dest_province`         varchar(30)    NOT NULL COMMENT '目的地-省',
    `dest_city`             varchar(30)             DEFAULT NULL COMMENT '目的地-市，空表示全省统一价',
    `first_weight`          decimal(6, 2)           DEFAULT NULL COMMENT '变更后首重重量 kg',
    `first_price`           decimal(8, 2)           DEFAULT NULL COMMENT '变更后首重价',
    `additional_weight`     decimal(6, 2)           DEFAULT NULL COMMENT '变更后续重单位 kg',
    `additional_price`      decimal(8, 2)           DEFAULT NULL COMMENT '变更后续重单价',
    `estimated_days`        int                     DEFAULT NULL COMMENT '变更后时效（天）',
    `status`                tinyint                 DEFAULT NULL COMMENT '变更后状态：1启用 0停用',
    `remark`                varchar(255)            DEFAULT NULL COMMENT '变更后备注',
    `before_first_weight`   decimal(6, 2)           DEFAULT NULL COMMENT '变更前首重重量 kg',
    `before_first_price`    decimal(8, 2)           DEFAULT NULL COMMENT '变更前首重价',
    `before_additional_weight` decimal(6, 2)        DEFAULT NULL COMMENT '变更前续重单位 kg',
    `before_additional_price`  decimal(8, 2)        DEFAULT NULL COMMENT '变更前续重单价',
    `before_estimated_days` int                     DEFAULT NULL COMMENT '变更前时效（天）',
    `before_status`         tinyint                 DEFAULT NULL COMMENT '变更前状态，驳回/撤销时据此还原',
    `before_remark`         varchar(255)            DEFAULT NULL COMMENT '变更前备注',
    `before_dest_province`  varchar(30)             DEFAULT NULL COMMENT '变更前目的地-省，用于判断「只改了目的地」也算有效变更',
    `before_dest_city`      varchar(30)             DEFAULT NULL COMMENT '变更前目的地-市',
    `create_time`           datetime                DEFAULT NULL COMMENT '创建时间',
    `update_time`           datetime                DEFAULT NULL COMMENT '更新时间',
    `deleted`               tinyint        NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    KEY `idx_change_id` (`change_id`),
    KEY `idx_price_id` (`price_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='物流价格变更明细';

-- ------------------------------------------------------------
-- 物流单（菜单：物流管理 → 物流单列表）
-- 一条记录 = 一次发货：把若干手办从发货地寄到收货地。
--
-- 为什么单独立表，不复用 inbound_order / transfer_order：
--   出入库单管的是「库存增减」，物流单管的是「包裹在路上的状态」。
--   一张出库单可能拆成多个包裹，一个包裹也可能合并多张出库单的货，
--   两者是多对多关系，硬塞进出入库单会让「库存」和「运输」两种事实互相打架。
--   这张表只记录运输事实，不碰库存。
--
-- status 状态流转（单向，不可回退）：
--   C 已创建 → T 运输中 → A 已到达（终态）
--   C / T → X 已取消（终态）
--   发货时写 ship_time，到达时写 arrive_time；A / X 之后不允许再改单。
--
-- total_quantity / total_weight 由后端按明细重算，前端传什么都不认：
--   件数 = Σ 明细数量，重量 = Σ 明细数量 × 商品带盒重量。
--
-- 单号 order_no：LO + yyyyMMdd + 4 位序号（同一天从 0001 起，撞号往后找）。
--   本表逻辑删除，不建 UNIQUE，唯一性由 LogisticsOrderService 校验。
-- 运单号 waybill_no 是快递公司给的号，手填，可空（下单时还没出单号的情况很常见）。
--
-- 明细表在下一段；product_id 引用 figure_product.id，这里不建外键（与项目其他表一致）。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `logistics_order`
(
    `id`              bigint         NOT NULL AUTO_INCREMENT COMMENT '主键',
    `order_no`        varchar(30)    NOT NULL COMMENT '物流单号：LO + yyyyMMdd + 4 位序号，未删除记录中唯一',
    `supplier_code`   varchar(20)             DEFAULT NULL COMMENT '物流供应商编码，见 LogisticsSupplier 枚举',
    `waybill_no`      varchar(50)             DEFAULT NULL COMMENT '快递运单号，手填，可空',
    `status`          char(1)        NOT NULL DEFAULT 'C' COMMENT '状态：C已创建 T运输中 A已到达 X已取消',
    `origin_province` varchar(30)    NOT NULL DEFAULT '上海市' COMMENT '发货地-省',
    `origin_city`     varchar(30)    NOT NULL DEFAULT '上海市' COMMENT '发货地-市',
    `origin_district` varchar(30)             DEFAULT NULL COMMENT '发货地-区/县',
    `dest_province`   varchar(30)    NOT NULL COMMENT '收货地-省',
    `dest_city`       varchar(30)             DEFAULT NULL COMMENT '收货地-市',
    `dest_district`   varchar(30)             DEFAULT NULL COMMENT '收货地-区/县',
    `dest_address`    varchar(255)            DEFAULT NULL COMMENT '详细收货地址（街道、门牌）',
    `receiver_name`   varchar(50)             DEFAULT NULL COMMENT '收件人姓名',
    `receiver_phone`  varchar(30)             DEFAULT NULL COMMENT '收件人电话',
    `total_quantity`  int            NOT NULL DEFAULT 0 COMMENT '件数合计，后端按明细重算',
    `total_weight`    int            NOT NULL DEFAULT 0 COMMENT '重量合计（g），后端按明细「数量 × 带盒重量」重算',
    `freight_amount`  decimal(10, 2)          DEFAULT NULL COMMENT '运费（元），可空；实际以物流账单为准',
    `ship_time`       datetime                DEFAULT NULL COMMENT '发货时间：C → T 时写入',
    `arrive_time`     datetime                DEFAULT NULL COMMENT '到达时间：T → A 时写入',
    `operator`        varchar(50)             DEFAULT NULL COMMENT '经办人姓名，默认取当前登录用户',
    `remark`          varchar(500)            DEFAULT NULL COMMENT '备注',
    `create_time`     datetime                DEFAULT NULL COMMENT '创建时间',
    `update_time`     datetime                DEFAULT NULL COMMENT '更新时间',
    `deleted`         tinyint        NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    KEY `idx_order_no` (`order_no`),
    KEY `idx_waybill_no` (`waybill_no`),
    KEY `idx_status_create` (`status`, `create_time`),
    KEY `idx_supplier_code` (`supplier_code`),
    KEY `idx_dest` (`dest_province`, `dest_city`),
    KEY `idx_ship_time` (`ship_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='物流单（发货运输单）';

-- ------------------------------------------------------------
-- 物流单明细（一行 = 一款手办 + 数量）
-- logistics_id 关联 logistics_order.id；明细随单保存，编辑时先删后插（同一事务内）。
-- product_id 指向 figure_product.id；product_name / product_code / unit_weight 是下单时的快照：
--   商品后来改名，历史物流单仍显示发货时的名字；商品被删也不影响历史单。
-- unit_weight 存「单件带盒重量（g）」，重量合计 = Σ quantity × unit_weight。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `logistics_order_item`
(
    `id`           bigint       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `logistics_id` bigint       NOT NULL COMMENT '所属物流单，logistics_order.id',
    `product_id`   bigint       NOT NULL COMMENT '手办商品，figure_product.id',
    `product_name` varchar(200) NOT NULL COMMENT '手办名称快照',
    `product_code` varchar(50)           DEFAULT NULL COMMENT '货号快照',
    `quantity`     int          NOT NULL COMMENT '件数，必须大于 0',
    `unit_weight`  int          NOT NULL DEFAULT 0 COMMENT '单件带盒重量（g）快照',
    `remark`       varchar(255)          DEFAULT NULL COMMENT '备注',
    `sort_no`      int          NOT NULL DEFAULT 0 COMMENT '排序号',
    `create_time`  datetime              DEFAULT NULL COMMENT '创建时间',
    `update_time`  datetime              DEFAULT NULL COMMENT '更新时间',
    `deleted`      tinyint      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    KEY `idx_logistics_id` (`logistics_id`),
    KEY `idx_product_id` (`product_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='物流单明细';

-- ------------------------------------------------------------
-- 手办商品（档案 / 主数据）
-- 一条记录 = 一个手办商品（含图片、长宽高、带盒重量等档案信息）。
--
-- images 以英文逗号分隔的 URL 列表存储（最多 4 张，至少 3 张），
-- 由后端在保存时做数量校验，查询时拆成数组返回给前端。
-- 图片文件本身由后端上传接口落到 uploads/products/ 目录并返回 URL。
--
-- 初始演示数据由后端 ProductDataInitializer 在表为空时写入。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `figure_product`
(
    `id`              bigint        NOT NULL AUTO_INCREMENT COMMENT '主键',
    `name`            varchar(200)  NOT NULL COMMENT '商品名称（手办全称）',
    `code`            varchar(50)            DEFAULT NULL COMMENT 'SKU 唯一编码，留空时系统自动生成 FP000001 起；手填不可重复',
    `barcode`         varchar(50)            DEFAULT NULL COMMENT '品类条形码（EAN/UPC），可空；同品类可共用，不设唯一',
    `manufacturer_id` bigint                 DEFAULT NULL COMMENT '厂商ID（manufacturer.id），商品品牌来源',
    `brand`           varchar(100)           DEFAULT NULL COMMENT '品牌名称快照，保存时写入厂商正式名称；老数据可能只有该列',
    `series`          varchar(100)           DEFAULT NULL COMMENT '系列，如 Nendoroid / Scale',
    `character_name`  varchar(100)           DEFAULT NULL COMMENT '角色名',
    `work_id`         bigint                 DEFAULT NULL COMMENT 'ACG作品ID（acg_work.id），商品来自哪部作品；为空表示未关联作品目录',
    `material`        varchar(50)            DEFAULT NULL COMMENT '材质，如 PVC/ABS',
    `length_cm`       decimal(6, 1)          DEFAULT NULL COMMENT '长（cm）',
    `width_cm`        decimal(6, 1)          DEFAULT NULL COMMENT '宽（cm）',
    `height_cm`       decimal(6, 1)          DEFAULT NULL COMMENT '高（cm）',
    `weight_with_box` int           NOT NULL COMMENT '带盒重量（g），含包装盒',
    `images`          text                   DEFAULT NULL COMMENT '商品图片 URL 列表，逗号分隔，3~4 张',
    `remark`          varchar(500)           DEFAULT NULL COMMENT '备注',
    `status`          tinyint       NOT NULL DEFAULT 1 COMMENT '状态：1启用 0停用',
    `create_time`     datetime               DEFAULT NULL COMMENT '创建时间',
    `update_time`     datetime               DEFAULT NULL COMMENT '更新时间',
    `deleted`         tinyint       NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_code` (`code`),
    KEY `idx_name` (`name`),
    KEY `idx_barcode` (`barcode`),
    KEY `idx_manufacturer_id` (`manufacturer_id`),
    KEY `idx_work_id` (`work_id`),
    KEY `idx_brand_series` (`brand`, `series`),
    KEY `idx_status` (`status`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='手办商品档案';

-- ------------------------------------------------------------
-- 仓库档案（库存管理 → 仓库设置 → 库位管理 页面维护的数据）
-- 一条记录 = 一个仓库（正常仓或退货仓）。
--
-- 为什么 warehouse_code 用普通索引而不是 UNIQUE：
--   本表使用逻辑删除（deleted=1），若建 UNIQUE(code)，删掉的记录仍占用索引，
--   用户就无法再新建同代码的仓库（改错后重建是常见操作）。
--   唯一性改由 Service 层校验「未删除记录中代码不重复」来保证。
--
-- status 用单字符，与前端 el-tag 映射保持一致：
--   A 使用中 / C 盘库中 / D 停用中
-- is_return：
--   N 正常仓 / Y 退货仓
--
-- 初始 12 条数据由后端 WarehouseDataInitializer 在表为空时写入，
-- 之后页面上新增/编辑/删除都直接写库，重启不会还原。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `warehouse`
(
    `id`                bigint       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `warehouse_code`    varchar(50)  NOT NULL COMMENT '仓库代码，如 3101，未删除记录中唯一',
    `warehouse_name`    varchar(100) NOT NULL COMMENT '仓库名称',
    `warehouse_address` varchar(255)          DEFAULT NULL COMMENT '仓库地址',
    `is_return`         char(1)      NOT NULL DEFAULT 'N' COMMENT '是否退货库：N正常仓 Y退货仓',
    `status`            char(1)      NOT NULL DEFAULT 'A' COMMENT '状态：A使用中 C盘库中 D停用中',
    `remark`            varchar(500)          DEFAULT NULL COMMENT '备注',
    `sort_no`           int          NOT NULL DEFAULT 0 COMMENT '排序号，数值越小越靠前',
    `create_time`       datetime              DEFAULT NULL COMMENT '创建时间',
    `update_time`       datetime              DEFAULT NULL COMMENT '更新时间',
    `deleted`           tinyint      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    KEY `idx_warehouse_code` (`warehouse_code`),
    KEY `idx_warehouse_name` (`warehouse_name`),
    KEY `idx_status` (`status`),
    KEY `idx_is_return` (`is_return`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='仓库档案';

-- ------------------------------------------------------------
-- 货架档案（菜单：库存管理 → 仓库设置 → 货架管理）
-- 一条记录 = 某个仓库下的一个货架，是「仓库 → 货架 → 库位」层级里的中间一层。
--
-- 唯一性：shelf_code 只在「同一仓库 + 未删除」范围内唯一（3101 的 01-1 和 3301 的 01-1 可以并存），
--   所以不建 UNIQUE 索引（逻辑删除会让已删记录继续占用索引），由 ShelfService 校验。
--
-- status：A 正常 / B 维护中 / D 停用
-- 初始 3 条数据由后端 ShelfDataInitializer 在表为空时写入，之后页面上的增删改都直接写库。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `shelf`
(
    `id`           bigint       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `shelf_code`   varchar(50)  NOT NULL COMMENT '货架编号，如 01-1，同一仓库未删除记录中唯一',
    `warehouse_id` bigint       NOT NULL COMMENT '所属仓库，warehouse.id',
    `location`     varchar(100)          DEFAULT NULL COMMENT '库位信息，如 01区-1层',
    `status`       char(1)      NOT NULL DEFAULT 'A' COMMENT '状态：A正常 B维护中 D停用',
    `remark`       varchar(255)          DEFAULT NULL COMMENT '状态描述 / 备注',
    `sort_no`      int          NOT NULL DEFAULT 0 COMMENT '排序号，数值越小越靠前',
    `create_time`  datetime              DEFAULT NULL COMMENT '创建时间',
    `update_time`  datetime              DEFAULT NULL COMMENT '更新时间',
    `deleted`      tinyint      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    KEY `idx_shelf_code` (`shelf_code`),
    KEY `idx_warehouse_id` (`warehouse_id`),
    KEY `idx_status` (`status`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='货架档案';

-- ------------------------------------------------------------
-- 出入库单（菜单：库存管理 → 出入库记录）
-- 一张单 = 一次入库或出库业务，手办明细放在 inbound_item。
--
-- 表名沿用 inbound_order（历史原因，改名要动 20+ 文件并迁移存量数据，收益不抵风险），
-- 但它现在同时承载入库与出库两个方向，靠 direction 区分：
--   direction = IN  入库：草稿（D）→ 确认入库（C，库存加）→ 作废（X，库存回退）
--   direction = OUT 出库：保存即生效（C，库存减，没有草稿态）→ 作废（X，库存加回）
-- 出库之所以不做草稿：报损、领用这类动作当场就要落账，两步反而容易忘了确认，
-- 而且出库单填错可以直接作废再开一张，代价可控。
--
-- 为什么拆主表 + 明细：
--   一次到货通常包含多款手办，若把「手办 + 数量」塞进主表，
--   同一批货要么记成多条互不关联的记录，要么把商品名拼成一坨文本，无法统计单品入库量。
--
-- inbound_no 不建 UNIQUE：本表逻辑删除，已删单号仍占用索引，
--   唯一性由 InboundService 校验「未删除记录中单号不重复」。
--   留空时入库按 RK + 日期 + 序号生成，出库按 CK + 日期 + 序号生成。
--
-- status：D 待入库（仅入库有）/ C 已入库或已出库 / X 已作废
-- inbound_type 按方向取值：
--   入库：P 采购 / R 退货 / T 调拨 / O 其他
--   出库：S 销售 / D 报损 / U 领用 / A 盘点盘亏
-- total_quantity / total_amount 是明细的合计，由后端按明细重算后写入，
--   不接受前端传值，避免出现「列表数量和明细对不上」。
--
-- warehouse_id 必填：一张单只属于一个仓库（库位 = 仓库 + 货架，跨仓库请分开开单）。
-- shelf_id 是「整单同货架」时的快照，可空：
--   一张单允许明细分布在不同货架（同一款手办也可能拆成两行从两个货架出），
--   此时本列写 NULL，真正的库位在 inbound_item.shelf_id 上，库存增减按明细行定位；
--   所有明细同货架（含全部未分配货架）时本列冗余写入该货架，方便历史报表直接读主表。
-- product_name 在明细里做了快照：手办改名或下架后，历史单据仍显示当时的名字。
--
-- transfer_id：转储确认时会在本表自动生成「转储出 / 转储入」两条记录，
--   这两条的 transfer_id 指向来源转储单，只能看不能单独改，作废要在转储页操作。
-- 初始演示单由 InboundDataInitializer 在表为空时写入，之后页面上的增删改都直接写库。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `inbound_order`
(
    `id`             bigint         NOT NULL AUTO_INCREMENT COMMENT '主键',
    `inbound_no`     varchar(50)    NOT NULL COMMENT '单号：入库 RK…/ 出库 CK…，未删除记录中唯一',
    `direction`      char(3)        NOT NULL DEFAULT 'IN' COMMENT '方向：IN 入库 / OUT 出库',
    `inbound_type`   char(1)        NOT NULL DEFAULT 'P' COMMENT '入库 P采购 R退货 T调拨 O其他；出库 S销售 D报损 U领用 A盘点盘亏',
    `warehouse_id`   bigint         NOT NULL COMMENT '仓库，warehouse.id',
    `shelf_id`       bigint                  DEFAULT NULL COMMENT '货架，shelf.id，可空；须与 warehouse_id 同仓库',
    `supplier`       varchar(100)            DEFAULT NULL COMMENT '供应商名称快照（仅入库使用）；选中目录后写入名称，历史单只有文本',
    `supplier_id`    bigint                  DEFAULT NULL COMMENT '供应商 supplier.id，可空；为空表示历史自由文本或未关联',
    `status`         char(1)        NOT NULL DEFAULT 'D' COMMENT '状态：D待入库 C已入库/已出库 X已作废',
    `total_quantity` int            NOT NULL DEFAULT 0 COMMENT '明细数量合计，后端按明细重算',
    `total_amount`   decimal(12, 2) NOT NULL DEFAULT 0.00 COMMENT '明细金额合计，后端按明细重算',
    `inbound_time`   datetime                DEFAULT NULL COMMENT '业务时间（入库时间 / 出库时间）',
    `operator`       varchar(50)             DEFAULT NULL COMMENT '经办人姓名，默认取当前登录用户',
    `transfer_id`    bigint                  DEFAULT NULL COMMENT '来源转储单，转储自动生成的两条记录才有',
    `remark`         varchar(500)            DEFAULT NULL COMMENT '备注',
    `create_time`    datetime                DEFAULT NULL COMMENT '创建时间',
    `update_time`    datetime                DEFAULT NULL COMMENT '更新时间',
    `deleted`        tinyint        NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    KEY `idx_inbound_no` (`inbound_no`),
    KEY `idx_direction` (`direction`),
    KEY `idx_warehouse_id` (`warehouse_id`),
    KEY `idx_status` (`status`),
    KEY `idx_inbound_time` (`inbound_time`),
    KEY `idx_transfer_id` (`transfer_id`),
    KEY `idx_supplier_id` (`supplier_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='出入库单';

-- ------------------------------------------------------------
-- 入库单明细（一行 = 一款手办 + 所在货架 + 数量 + 单价）
-- inbound_id 关联 inbound_order.id；明细随单保存，编辑时先删后插（同一事务内）。
-- product_id 指向 figure_product.id；product_name / product_code 是下单时的快照。
--
-- shelf_id 是「这一行货的货架」，不是表头字段的副本：
--   同一个仓库里，同一款手办可能分布在多个货架，出库时要从不同货架各扣一部分，
--   一张单因此可能出现两行「同一款手办 + 不同货架」。库存增减按 (product_id, shelf_id) 定位。
--   可为空：老数据或「未分配货架」那一层库存没有货架，扣减时按仓库 + 空货架组合处理。
--   inbound_order.shelf_id 同时保留，作为「整单同货架」时的冗余快照（多货架时写 NULL），
--   历史报表与转储台账仍然可以直接读主表，不用回查明细。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `inbound_item`
(
    `id`           bigint         NOT NULL AUTO_INCREMENT COMMENT '主键',
    `inbound_id`   bigint         NOT NULL COMMENT '所属入库单，inbound_order.id',
    `product_id`   bigint         NOT NULL COMMENT '手办商品，figure_product.id',
    `product_name` varchar(200)   NOT NULL COMMENT '手办名称快照',
    `product_code` varchar(50)             DEFAULT NULL COMMENT '货号快照',
    `shelf_id`     bigint                  DEFAULT NULL COMMENT '本行库存所在货架，shelf.id；空表示未分配货架那一层',
    `quantity`     int            NOT NULL COMMENT '入库数量，必须大于 0',
    `unit_price`   decimal(10, 2)          DEFAULT NULL COMMENT '单价（元）',
    `amount`       decimal(12, 2) NOT NULL DEFAULT 0.00 COMMENT '小计金额 = 数量 × 单价，后端计算',
    `remark`       varchar(255)            DEFAULT NULL COMMENT '备注',
    `sort_no`      int            NOT NULL DEFAULT 0 COMMENT '排序号',
    `create_time`  datetime                DEFAULT NULL COMMENT '创建时间',
    `update_time`  datetime                DEFAULT NULL COMMENT '更新时间',
    `deleted`      tinyint        NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    KEY `idx_inbound_id` (`inbound_id`),
    KEY `idx_product_id` (`product_id`),
    KEY `idx_shelf_id` (`shelf_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='入库单明细';

-- ------------------------------------------------------------
-- 转储单（菜单：库存管理 → 转储）
-- 一条记录 = 一次库位之间的库存转移：源库位减、目标库位加，库存总量不变。
--
-- 为什么单独立表，不复用 inbound_order：
--   转储不是「进」也不是「出」，它有源和目标两组库位，用出入库单表达不了；
--   硬塞进去就得加 from_/to_ 两套字段，让入库单也背上一半永远用不到的空列。
--   这里单独存，转储确认时再往 inbound_order 里补两条只读记录（转储出 / 转储入），
--   这样「出入库记录」页仍然一屏看到全部库存变动，不用跨页拼数据。
--
-- 典型场景：上海库某件手办破损 → 转到上海退货库；或上海库往外地仓调货。
--
-- status：C 已转储（保存即生效）/ X 已作废（作废时按明细反向回滚两端库存）
-- 与出库一样不做草稿：转储是对已知库存的操作，当场生效才有意义。
--
-- transfer_no 不建 UNIQUE（本表逻辑删除），唯一性由 TransferService 校验。
-- 单号格式 ZZ + yyyyMMdd + 4 位序号。
-- total_cost 按源库位的加权均价结转，作废回退时按同一金额冲销，两端账能对上。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `transfer_order`
(
    `id`                bigint         NOT NULL AUTO_INCREMENT COMMENT '主键',
    `transfer_no`       varchar(50)    NOT NULL COMMENT '转储单号，如 ZZ202611100001',
    `from_warehouse_id` bigint         NOT NULL COMMENT '源仓库，warehouse.id',
    `from_shelf_id`     bigint                  DEFAULT NULL COMMENT '源货架，shelf.id，可空',
    `to_warehouse_id`   bigint         NOT NULL COMMENT '目标仓库，warehouse.id',
    `to_shelf_id`       bigint                  DEFAULT NULL COMMENT '目标货架，shelf.id，可空',
    `status`            char(1)        NOT NULL DEFAULT 'C' COMMENT '状态：C已转储 X已作废',
    `total_quantity`    int            NOT NULL DEFAULT 0 COMMENT '明细件数合计，后端重算',
    `total_cost`        decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT '明细成本合计，按源库位均价结转',
    `transfer_time`     datetime                DEFAULT NULL COMMENT '转储时间',
    `operator`          varchar(50)             DEFAULT NULL COMMENT '经办人',
    `remark`            varchar(500)            DEFAULT NULL COMMENT '备注，如破损原因',
    `create_time`       datetime                DEFAULT NULL COMMENT '创建时间',
    `update_time`       datetime                DEFAULT NULL COMMENT '更新时间',
    `deleted`           tinyint        NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    KEY `idx_transfer_no` (`transfer_no`),
    KEY `idx_from_warehouse_id` (`from_warehouse_id`),
    KEY `idx_to_warehouse_id` (`to_warehouse_id`),
    KEY `idx_transfer_time` (`transfer_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='转储单';

-- ------------------------------------------------------------
-- 转储单明细（一行 = 一款手办 + 数量 + 结转成本）
-- transfer_id 关联 transfer_order.id；明细随单保存，编辑时先删后插（同一事务内）。
-- unit_cost 是源库位当时的加权均价，由后端算好后写死：
--   作废回退时按这个金额冲销，不能回算当前均价（后来入库过，均价已经变了）。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `transfer_item`
(
    `id`           bigint         NOT NULL AUTO_INCREMENT COMMENT '主键',
    `transfer_id`  bigint         NOT NULL COMMENT '所属转储单，transfer_order.id',
    `product_id`   bigint         NOT NULL COMMENT '手办商品，figure_product.id',
    `product_name` varchar(200)   NOT NULL COMMENT '手办名称快照',
    `product_code` varchar(50)            DEFAULT NULL COMMENT '货号快照',
    `quantity`     int            NOT NULL COMMENT '转储数量，必须大于 0',
    `unit_cost`    decimal(10, 2)         DEFAULT NULL COMMENT '结转单位成本（源库位均价）',
    `amount`       decimal(12, 2) NOT NULL DEFAULT 0.00 COMMENT '小计成本 = 数量 × 单位成本，后端计算',
    `remark`       varchar(255)           DEFAULT NULL COMMENT '备注',
    `sort_no`      int            NOT NULL DEFAULT 0 COMMENT '排序号',
    `create_time`  datetime                DEFAULT NULL COMMENT '创建时间',
    `update_time`  datetime                DEFAULT NULL COMMENT '更新时间',
    `deleted`      tinyint        NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    KEY `idx_transfer_id` (`transfer_id`),
    KEY `idx_product_id` (`product_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='转储单明细';

-- ------------------------------------------------------------
-- 库存（菜单：库存管理 → 手办列表）
-- 一行 = 某一款手办在某个库位（仓库 / 货架）上的在库数量。
--
-- 为什么按「手办 + 库位」拆行，而不是每个手办一行总量：
--   仓库里有多个货架，只知道「这款还有 5 件」没法拣货；拆到库位后，
--   页面既能按手办汇总（SUM），也能展开看「哪几件在哪个货架上」。
--
-- 数据来源：入库单「确认入库」时按明细累加（InboundService → StockService），
--   已入库单作废时按明细回退。库存不提供手工增删改接口，避免和入库记录对不上账。
--
-- stock 存成本总额而不是均价：
--   均价是「总额 / 数量」算出来的展示值，存它会在作废回退时除不干净
--   （先按 6 件 50 元入库、再按 4 件 100 元入库，均价变 70，作废后 6 件就被算成 420 元）。
--   成本总额只需加减，回退时按入库明细的单价冲销，账能对上。
--
-- 唯一性：同一手办 + 同一仓库 + 同一货架 只有一行，由 StockService 先查后插保证。
--   不建 UNIQUE 索引：shelf_id 可空，MySQL 唯一索引对 NULL 不去重；
--   且本表逻辑删除，已删行会继续占用索引。
--
-- product_name / product_code / brand 是入库时的快照：
--   商品被下架（逻辑删除）后，库存页仍要显示「这是什么货」，此时只能靠快照字段。
--   商品还在时，页面展示以商品档案的当前值为准（改名后自动同步）。
--
-- 首次启动时若表为空，StockDataInitializer 会用「已入库」的入库单补一遍，
--   让历史单据也能在库存页看到货；之后只随确认/作废变动，重启不会重复累加。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `stock`
(
    `id`                bigint         NOT NULL AUTO_INCREMENT COMMENT '主键',
    `product_id`        bigint         NOT NULL COMMENT '手办商品，figure_product.id',
    `product_name`      varchar(200)   NOT NULL COMMENT '手办名称快照',
    `product_code`      varchar(50)             DEFAULT NULL COMMENT '货号快照',
    `brand`             varchar(100)            DEFAULT NULL COMMENT '品牌快照，商品下架后仍能显示品牌',
    `warehouse_id`      bigint         NOT NULL COMMENT '所在仓库，warehouse.id',
    `shelf_id`          bigint                  DEFAULT NULL COMMENT '所在货架，shelf.id，可空',
    `quantity`          int            NOT NULL DEFAULT 0 COMMENT '在库件数，确认入库累加、作废回退',
    `total_cost`        decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT '库存成本总额 = Σ 入库数量 × 单价；均价由 总额/数量 算出',
    `last_inbound_time` datetime                DEFAULT NULL COMMENT '最近一次入库时间',
    `create_time`       datetime                DEFAULT NULL COMMENT '创建时间',
    `update_time`       datetime                DEFAULT NULL COMMENT '更新时间',
    `deleted`           tinyint        NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    KEY `idx_product_id` (`product_id`),
    KEY `idx_warehouse_id` (`warehouse_id`),
    KEY `idx_shelf_id` (`shelf_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='库存（手办 + 库位 + 数量）';

-- 后续业务表规划（暂不创建，先对齐字段再落库）：
--   location       库位（货架 → 库位）
--   outbound_order 出库单 / outbound_item 出库明细
--   order_info     订单
--   sys_oper_log   操作日志

-- ------------------------------------------------------------
-- ACG 作品目录（菜单：ACG 作品目录 → 作品目录）
-- 用途：
--   1) 维护作品主数据，供其他业务表（手办商品、订单等）作为下拉选项引用；
--   2) 记录作品当前热度，并通过 acg_heat_log 保留历史快照，支撑趋势与选品分析。
--
-- 为什么单独存 heat_log：
--   只存当前值无法算「热度是在涨还是在跌」，而"哪个作品会更畅销"恰恰取决于趋势。
--   每次录入热度写一条快照，主表的 heat_score / monthly_sales 保留最新值用于列表展示。
--
-- 为什么 work_code 不建 UNIQUE：同 warehouse，本表逻辑删除，唯一性由 Service 校验。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `acg_work`
(
    `id`              bigint       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `work_code`       varchar(50)           DEFAULT NULL COMMENT '作品编号，如 ACG-001，未删除记录中唯一',
    `name`            varchar(120) NOT NULL COMMENT '作品名称（中文）',
    `original_name`   varchar(160)          DEFAULT NULL COMMENT '原名（日文 / 英文）',
    `work_type`       varchar(20)  NOT NULL DEFAULT 'ANIME' COMMENT '类型：ANIME动画 MANGA漫画 GAME游戏 NOVEL轻小说 MOVIE剧场版 OTHER其他',
    `ip_owner`        varchar(100)          DEFAULT NULL COMMENT '版权方 / 发行方',
    `studio`          varchar(100)          DEFAULT NULL COMMENT '制作公司 / 开发商',
    `author`          varchar(100)          DEFAULT NULL COMMENT '作者 / 原作',
    `release_year`    int                   DEFAULT NULL COMMENT '首播 / 发行年份',
    `release_status`  varchar(20)  NOT NULL DEFAULT 'FINISHED' COMMENT '连载状态：ONGOING连载中 FINISHED已完结 UPCOMING待播出',
    `heat_score`      int          NOT NULL DEFAULT 0 COMMENT '当前热度指数 0-100',
    `monthly_sales`   int          NOT NULL DEFAULT 0 COMMENT '近 30 天周边销量（件）',
    `total_sales`     int          NOT NULL DEFAULT 0 COMMENT '累计销量（件）',
    `tags`            varchar(255)          DEFAULT NULL COMMENT '标签，逗号分隔，如 热血,战斗,少年漫',
    `cover_image`     varchar(255)          DEFAULT NULL COMMENT '封面图 URL',
    `heat_updated_at` datetime              DEFAULT NULL COMMENT '热度最近更新时间',
    `remark`          varchar(500)          DEFAULT NULL COMMENT '备注',
    `status`          tinyint      NOT NULL DEFAULT 1 COMMENT '状态：1可选（出现在下拉选项） 0停用',
    `create_time`     datetime              DEFAULT NULL COMMENT '创建时间',
    `update_time`     datetime              DEFAULT NULL COMMENT '更新时间',
    `deleted`         tinyint      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    KEY `idx_work_code` (`work_code`),
    KEY `idx_name` (`name`),
    KEY `idx_work_type` (`work_type`),
    KEY `idx_heat_score` (`heat_score`),
    KEY `idx_status` (`status`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='ACG 作品档案';



CREATE TABLE IF NOT EXISTS `acg_heat_log`
(
    `id`            bigint       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `work_id`       bigint       NOT NULL COMMENT '作品 ID（acg_work.id）',
    `record_date`   date         NOT NULL COMMENT '记录日期，同一天重复录入会覆盖当天值',
    `heat_score`    int          NOT NULL COMMENT '当日热度指数 0-100',
    `monthly_sales` int          NOT NULL DEFAULT 0 COMMENT '当日近 30 天销量（件）',
    `remark`        varchar(255)          DEFAULT NULL COMMENT '备注',
    `create_time`   datetime              DEFAULT NULL COMMENT '创建时间',
    `update_time`   datetime              DEFAULT NULL COMMENT '更新时间',
    `deleted`       tinyint      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    KEY `idx_work_date` (`work_id`, `record_date`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='ACG 作品热度快照（趋势分析用）';

-- ------------------------------------------------------------
-- 个人消息（右上角用户菜单 → 个人消息）
-- 一条记录 = 一条发给某个人的站内消息（审批 / 订单 / 库存 / 系统通知）。
--
-- 设计要点：
--   1) 消息按「接收人」隔离，接口只能查到 receiver_id = 当前登录用户 的记录；
--   2) msg_type 预留扩展：以后新增消息种类只需在 MessageType 枚举 + 前端字典里加一项，
--      不用改表结构；biz_type/biz_id 指向来源单据，biz_url 是「去处理」的前端路由；
--   3) status 三态：U未读 / R已读 / H已处理。已处理是终态，用于区分「看过了」和「办完了」；
--   4) 本表逻辑删除，故没有业务唯一键，也不需要 UNIQUE 索引。
--
-- 初始演示数据由后端 MessageDataInitializer 在表为空时写入。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_message`
(
    `id`            bigint       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `title`         varchar(120) NOT NULL COMMENT '消息标题',
    `content`       varchar(1000)         DEFAULT NULL COMMENT '消息正文',
    `msg_type`      varchar(20)  NOT NULL DEFAULT 'SYSTEM' COMMENT '类型：APPROVAL审批 ORDER订单 INVENTORY库存 SYSTEM系统',
    `biz_type`      varchar(30)           DEFAULT NULL COMMENT '业务对象类型，如 PRODUCT/ORDER/WAREHOUSE',
    `biz_id`        bigint                DEFAULT NULL COMMENT '业务对象 ID',
    `biz_url`       varchar(255)          DEFAULT NULL COMMENT '「去处理」跳转的前端路由，为空表示纯通知',
    `receiver_id`   bigint       NOT NULL COMMENT '接收人（sys_user.id）',
    `sender_id`     bigint                DEFAULT NULL COMMENT '发送人（sys_user.id），系统消息为空',
    `sender_name`   varchar(50)           DEFAULT NULL COMMENT '发送人姓名快照，避免用户删除后显示空白',
    `priority`      char(1)      NOT NULL DEFAULT 'N' COMMENT '优先级：N普通 U紧急',
    `status`        char(1)      NOT NULL DEFAULT 'U' COMMENT '状态：U未读 R已读 H已处理',
    `read_time`     datetime              DEFAULT NULL COMMENT '首次读取时间',
    `handle_time`   datetime              DEFAULT NULL COMMENT '处理完成时间',
    `handle_remark` varchar(255)          DEFAULT NULL COMMENT '处理备注 / 处理结果',
    `remark`        varchar(500)          DEFAULT NULL COMMENT '备注',
    `create_time`   datetime              DEFAULT NULL COMMENT '创建时间',
    `update_time`   datetime              DEFAULT NULL COMMENT '更新时间',
    `deleted`       tinyint      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    KEY `idx_receiver_status` (`receiver_id`, `status`),
    KEY `idx_receiver_type` (`receiver_id`, `msg_type`),
    KEY `idx_create_time` (`create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='个人消息（站内通知）';

-- ------------------------------------------------------------
-- 个人待办 / 今日工作计划（页面：工作台 → 今日工作计划）
--
-- 一条记录 = 某个员工给自己排的一件事，落在 plan_date 这一天。
-- 与 sys_message 的分工：
--   sys_message 是「别人推给你的」，处理完状态变 H；
--   work_todo   是「你自己记下来的」，勾掉后状态变 D。
-- 两者都在工作台出现，但互不生成 —— 消息点「去处理」不会自动建待办，
-- 避免把「谁该干什么」这件事变成系统臆测。
--
-- 为什么按 user_id + plan_date 存：
--   工作台只查「我 + 今天」，这个组合是最高频查询，直接给联合索引；
--   历史记录按日期区间翻页也走同一个索引，不需要额外的归档表。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `work_todo`
(
    `id`          bigint       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `user_id`     bigint       NOT NULL COMMENT '归属员工（sys_user.id），只能看自己的待办',
    `title`       varchar(120) NOT NULL COMMENT '待办标题',
    `content`     varchar(500)          DEFAULT NULL COMMENT '补充说明',
    `plan_date`   date         NOT NULL COMMENT '计划日期，工作台只展示当天',
    `priority`    char(1)      NOT NULL DEFAULT 'N' COMMENT '优先级：H高 N普通 L低',
    `status`      char(1)      NOT NULL DEFAULT 'P' COMMENT '状态：P待办 D已完成',
    `finish_time` datetime              DEFAULT NULL COMMENT '完成时间，状态回到 P 时清空',
    `sort_no`     int          NOT NULL DEFAULT 0 COMMENT '排序号，越小越靠前',
    `create_time` datetime              DEFAULT NULL COMMENT '创建时间',
    `update_time` datetime              DEFAULT NULL COMMENT '更新时间',
    `deleted`     tinyint      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    KEY `idx_user_date` (`user_id`, `plan_date`),
    KEY `idx_user_status` (`user_id`, `status`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='个人待办 / 今日工作计划';

-- 初始演示待办由后端 TodoDataInitializer 在表为空时写入。

-- ------------------------------------------------------------
-- 厂商目录（页面：目录维护 → 厂商目录维护）
-- 一条记录 = 一家手办 / 景品厂商（万代、万代南梦宫、BANPRESTO 眼镜厂…）。
-- 用途：维护厂商主数据（厂牌 Logo、公司名称、创立时间、国家地区），
--      供商品、入库等业务作为「厂商」下拉选项引用；停用后不再出现在下拉里。
--
-- 为什么 name 不建 UNIQUE：本表逻辑删除，唯一性由 Service 在未删除记录内校验，
-- 避免删掉一条后同名厂商再也建不回来（同 acg_work / warehouse 的做法）。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `manufacturer`
(
    `id`           bigint       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `name`         varchar(120) NOT NULL COMMENT '公司 / 厂牌名称，如 万代、BANPRESTO 眼镜厂，未删除记录内唯一',
    `logo`         varchar(255)          DEFAULT NULL COMMENT '公司厂牌 Logo 图片 URL',
    `founded_date` date                  DEFAULT NULL COMMENT '创立时间（年月日）',
    `country`      varchar(50)           DEFAULT NULL COMMENT '国家 / 地区，如 日本、中国、中国香港、美国',
    `remark`       varchar(500)          DEFAULT NULL COMMENT '备注',
    `status`       tinyint      NOT NULL DEFAULT 1 COMMENT '状态：1启用（出现在下拉选项） 0停用',
    `create_time`  datetime              DEFAULT NULL COMMENT '创建时间',
    `update_time`  datetime              DEFAULT NULL COMMENT '更新时间',
    `deleted`      tinyint      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    KEY `idx_name` (`name`),
    KEY `idx_country` (`country`),
    KEY `idx_status` (`status`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='厂商目录（手办 / 景品公司）';

-- 初始演示厂商由后端 ManufacturerDataInitializer 在表为空时写入。

-- ------------------------------------------------------------
-- 员工考勤记录（页面：员工权限管理 → 员工考勤记录）
-- 一行 = 一名员工某一天的考勤。
--
-- 录入方式：手动录入（页面上不做实时打卡按钮），
--   check_in_time / check_out_time 就是填报的上班 / 下班时刻，判定规则见下。
--
-- 一人一天只有一行。为什么不建 UNIQUE(user_id, attend_date)：
--   本表是逻辑删除，唯一索引对已删除的行照样生效，删掉一条后同一天就再也录不进去
--   （同 warehouse / acg_work / manufacturer 的处理），唯一性由 AttendanceService 先查后插保证。
--
-- 状态取值（char(1)）：
--   上班 check_in_status ：N 正常 / L 迟到（晚于 09:00）
--   下班 check_out_status：N 正常 / E 早退（早于 18:00）/ M 未打卡（没填下班时间）/ X 免打卡（销售岗）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `attendance_record`
(
    `id`                bigint      NOT NULL AUTO_INCREMENT COMMENT '主键',
    `user_id`           bigint      NOT NULL COMMENT '员工 sys_user.id',
    `user_name`         varchar(50) NOT NULL COMMENT '员工姓名快照，账号删除后仍能显示',
    `role`              varchar(20) NOT NULL COMMENT '员工角色编码快照，用于判断销售岗免下班卡',
    `attend_date`       date        NOT NULL COMMENT '考勤日期',
    `check_in_time`     datetime    NOT NULL COMMENT '上班时间（手动填报）',
    `check_out_time`    datetime             DEFAULT NULL COMMENT '下班时间，销售岗为空',
    `check_in_status`   char(1)     NOT NULL DEFAULT 'N' COMMENT '上班状态：N正常 L迟到',
    `check_out_status`  char(1)     NOT NULL DEFAULT 'N' COMMENT '下班状态：N正常 E早退 M未打卡 X免打卡',
    `work_minutes`      int                  DEFAULT NULL COMMENT '当日工时（分钟），下班时间为空时为空',
    `remark`            varchar(255)         DEFAULT NULL COMMENT '备注，如「外勤」「忘记打卡后补录」',
    `create_time`       datetime             DEFAULT NULL COMMENT '创建时间',
    `update_time`       datetime             DEFAULT NULL COMMENT '更新时间',
    `deleted`           tinyint     NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    KEY `idx_user_date` (`user_id`, `attend_date`),
    KEY `idx_attend_date` (`attend_date`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='员工考勤记录';

-- ------------------------------------------------------------
-- 员工请假申请（页面：员工权限管理 → 员工请假申请）
-- 一行 = 一张请假单。
--
-- 状态流转：P 待审批 →（主管审批）→ A 已通过 / R 已驳回；P 状态下本人可撤销 → C 已撤销。
-- 只有 P 状态能改、能删、能撤销；已通过 / 已驳回 / 已撤销都是终态。
--
-- 审批权限：主管级及以上（UserRole.level >= 2），且审批人不能是自己提交的单据，
--   避免自批自过；权限校验在 LeaveService 里做。
--
-- 天数 duration_days 由后端按起止时间算，不信任前端传值：
--   跨自然日 → 含首尾的天数；同一天 → 时长 > 4 小时记 1 天，否则 0.5 天。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `leave_apply`
(
    `id`             bigint        NOT NULL AUTO_INCREMENT COMMENT '主键',
    `apply_no`       varchar(30)   NOT NULL COMMENT '请假单号，LV + yyyyMMdd + 4 位序号，未删除记录内唯一',
    `user_id`        bigint        NOT NULL COMMENT '申请人 sys_user.id',
    `user_name`      varchar(50)   NOT NULL COMMENT '申请人姓名快照',
    `role`           varchar(20)   NOT NULL COMMENT '申请人角色编码快照，用于审批时的层级判断与展示',
    `leave_type`     char(1)       NOT NULL COMMENT '请假类型：A事假 B病假 C年假 D调休 E婚假 F产假 G其他',
    `start_time`     datetime      NOT NULL COMMENT '请假开始时间',
    `end_time`       datetime      NOT NULL COMMENT '请假结束时间',
    `duration_days`  decimal(5, 1) NOT NULL COMMENT '请假天数，后端按起止时间计算',
    `reason`         varchar(500)  NOT NULL COMMENT '请假事由',
    `status`         char(1)       NOT NULL DEFAULT 'P' COMMENT '状态：P待审批 A已通过 R已驳回 C已撤销',
    `approver_id`    bigint                 DEFAULT NULL COMMENT '审批人 sys_user.id',
    `approver_name`  varchar(50)            DEFAULT NULL COMMENT '审批人姓名快照',
    `approve_time`   datetime               DEFAULT NULL COMMENT '审批时间',
    `approve_remark` varchar(255)           DEFAULT NULL COMMENT '审批意见 / 驳回原因',
    `create_time`    datetime               DEFAULT NULL COMMENT '创建时间',
    `update_time`    datetime               DEFAULT NULL COMMENT '更新时间',
    `deleted`        tinyint       NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    KEY `idx_user_time` (`user_id`, `start_time`),
    KEY `idx_status` (`status`),
    KEY `idx_apply_no` (`apply_no`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='员工请假申请';

-- ------------------------------------------------------------
-- 员工加班申请（页面：员工权限管理 → 员工加班申请）
-- 结构、状态流转、审批权限与 leave_apply 完全一致，差别只在「类型 + 时长单位」：
--   加班类型 W 工作日 / O 休息日 / H 节假日；时长按小时（duration_hours，保留 1 位小数）。
-- 单号前缀 OT + yyyyMMdd + 4 位序号。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `overtime_apply`
(
    `id`             bigint        NOT NULL AUTO_INCREMENT COMMENT '主键',
    `apply_no`       varchar(30)   NOT NULL COMMENT '加班单号，OT + yyyyMMdd + 4 位序号，未删除记录内唯一',
    `user_id`        bigint        NOT NULL COMMENT '申请人 sys_user.id',
    `user_name`      varchar(50)   NOT NULL COMMENT '申请人姓名快照',
    `role`           varchar(20)   NOT NULL COMMENT '申请人角色编码快照',
    `overtime_type`  char(1)       NOT NULL COMMENT '加班类型：W工作日 O休息日 H节假日',
    `start_time`     datetime      NOT NULL COMMENT '加班开始时间',
    `end_time`       datetime      NOT NULL COMMENT '加班结束时间',
    `duration_hours` decimal(5, 1) NOT NULL COMMENT '加班时长（小时），后端按起止时间计算',
    `reason`         varchar(500)  NOT NULL COMMENT '加班事由',
    `status`         char(1)       NOT NULL DEFAULT 'P' COMMENT '状态：P待审批 A已通过 R已驳回 C已撤销',
    `approver_id`    bigint                 DEFAULT NULL COMMENT '审批人 sys_user.id',
    `approver_name`  varchar(50)            DEFAULT NULL COMMENT '审批人姓名快照',
    `approve_time`   datetime               DEFAULT NULL COMMENT '审批时间',
    `approve_remark` varchar(255)           DEFAULT NULL COMMENT '审批意见 / 驳回原因',
    `create_time`    datetime               DEFAULT NULL COMMENT '创建时间',
    `update_time`    datetime               DEFAULT NULL COMMENT '更新时间',
    `deleted`        tinyint       NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    KEY `idx_user_time` (`user_id`, `start_time`),
    KEY `idx_status` (`status`),
    KEY `idx_apply_no` (`apply_no`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='员工加班申请';

-- ------------------------------------------------------------
-- 供应商档案（目录维护 → 供应商目录维护）
-- 一条记录 = 一个进货渠道：从哪家进的货、谁来对接、货是从平台还是门店买的。
--
-- type 四类（见 SupplierType）：
--   C 企业合作 / I 个人商户 / P 电商平台 / S 线下门店
-- 拆这四类的实际意义：企业走合同与发票，个人商户多数只有微信，
--   平台和门店是一次性渠道、难复购，所以后两类额外要求填购买地点。
--
-- 地址为什么拆成「省 / 市 / 区县 + 详细地址」：
--   脱敏规则要求「只显示到区县」。拆开存可以直接取前三段，
--   塞在一个字段里就得靠正则猜行政区划，遇到「XX市YY区ZZ路」这种写法必然猜错。
--
-- buyer_id / buyer_name：责任人 = 实际经手买这批货的人。
--   buyer_name 存快照，用户改名、调岗或离职后，历史记录仍显示当时的名字。
--   责任人在列表里对本人可见明文（自己录入的自己能看全），其他人按脱敏规则处理。
--
-- name 不建 UNIQUE：本表逻辑删除，已删记录仍占用唯一索引，用户改错后想重建同名记录会失败。
--   唯一性由 SupplierService 校验「未删除记录中名称不重复」。
--
-- status：1 启用 / 0 停用。停用后不出现在入库单的供应商下拉里，但档案保留、列表可查。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `supplier`
(
    `id`                  bigint       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `name`                varchar(120) NOT NULL COMMENT '名称：企业全称 / 个体户或店名 / 平台店铺名',
    `type`                char(1)      NOT NULL COMMENT '渠道类型：C企业合作 I个人商户 P电商平台 S线下门店',
    `platform`            varchar(8)            DEFAULT NULL COMMENT '电商平台：PDD拼多多 DY抖音 TB淘宝 TM天猫 XY闲鱼 OTHER其他，仅 type=P',
    `shop_name`           varchar(120)          DEFAULT NULL COMMENT '平台店铺名，仅 type=P',
    `purchase_place`      varchar(200)          DEFAULT NULL COMMENT '购买地点：商场 / 门店 / 展会等，type=P 或 S 时填写',
    `buyer_id`            bigint                DEFAULT NULL COMMENT '责任人（实际经手购买的人）sys_user.id',
    `buyer_name`          varchar(60)           DEFAULT NULL COMMENT '责任人姓名快照',
    `contact_name`        varchar(60)           DEFAULT NULL COMMENT '对方联系人',
    `contact_phone`       varchar(30)           DEFAULT NULL COMMENT '联系电话',
    `province`            varchar(50)           DEFAULT NULL COMMENT '省 / 直辖市',
    `city`                varchar(50)           DEFAULT NULL COMMENT '市',
    `district`            varchar(50)           DEFAULT NULL COMMENT '区 / 县',
    `address`             varchar(200)          DEFAULT NULL COMMENT '详细地址（门牌），脱敏时对普通员工隐藏',
    `tax_no`              varchar(50)           DEFAULT NULL COMMENT '纳税人识别号，仅企业合作可能需要',
    `remark`              varchar(500)          DEFAULT NULL COMMENT '备注',
    `status`              tinyint      NOT NULL DEFAULT 1 COMMENT '状态：1启用 0停用',
    `create_time`         datetime              DEFAULT NULL COMMENT '创建时间',
    `update_time`         datetime              DEFAULT NULL COMMENT '更新时间',
    `deleted`             tinyint      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除 1已删除',
    PRIMARY KEY (`id`),
    KEY `idx_name` (`name`),
    KEY `idx_type` (`type`),
    KEY `idx_platform` (`platform`),
    KEY `idx_buyer` (`buyer_id`),
    KEY `idx_status` (`status`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='供应商 / 进货渠道档案';


-- ------------------------------------------------------------
-- 增量变更（对已经建好的库需要手工执行一次；新库由上面的建表语句直接包含）
--
-- v2.8：入库单关联供应商目录
--   旧的 supplier 文本列保留不动，作为名称快照；
--   supplier_id 指向 supplier.id，历史单据为 NULL，页面照常显示文本名。
--   重复执行会报「Duplicate column」，说明已经加过了，忽略即可。
-- ------------------------------------------------------------
-- ALTER TABLE `inbound_order`
--     ADD COLUMN `supplier_id` bigint DEFAULT NULL COMMENT '供应商 supplier.id，可空' AFTER `supplier`,
--     ADD COLUMN INDEX `idx_supplier_id` (`supplier_id`);

-- ------------------------------------------------------------
-- v2.10：商品新增「作品来自」（关联目录维护 → 作品目录及维护）
--   可空：老商品没有关联作品，不强制回填；作品名不落快照，出参时按 work_id 回查 acg_work。
--   重复执行会报「Duplicate column」，说明已经加过了，忽略即可。
-- ------------------------------------------------------------
-- ALTER TABLE `figure_product`
--     ADD COLUMN `work_id` bigint DEFAULT NULL COMMENT 'ACG作品ID（acg_work.id），商品来自哪部作品；为空表示未关联作品目录' AFTER `character_name`,
--     ADD COLUMN INDEX `idx_work_id` (`work_id`);

-- ------------------------------------------------------------
-- v2.12：员工隐私字段 + 变更单
--   隐私字段全部可空，老员工不强制回填；身份证号明文入库、出参按权限掩码。
--   新建的 sys_user_change 表由上面的 CREATE TABLE 直接创建，老库需手工执行。
--   重复执行会报「Duplicate column」，说明已经加过了，忽略即可。
-- ------------------------------------------------------------
-- ALTER TABLE `sys_user`
--     ADD COLUMN `gender` varchar(10) DEFAULT NULL COMMENT '性别：MALE男 FEMALE女 UNKNOWN未知' AFTER `avatar`,
--     ADD COLUMN `birth_date` date DEFAULT NULL COMMENT '出生日期',
--     ADD COLUMN `id_card` varchar(32) DEFAULT NULL COMMENT '身份证号（明文入库，出参按权限掩码）',
--     ADD COLUMN `native_place` varchar(100) DEFAULT NULL COMMENT '籍贯',
--     ADD COLUMN `household_address` varchar(300) DEFAULT NULL COMMENT '户籍地址';

-- ------------------------------------------------------------
-- v2.16：商品新增「条形码」，并把 SKU 收敛为系统唯一标识
--
--   barcode：品类条形码（EAN-13 / UPC-A），可空。
--     不设唯一索引 —— 同一品类的不同商品可共用同一个码，且允许先录码后补型号。
--
--   code（SKU）：列不变，语义变化如下
--     新增商品时留空 → 后端自动生成 FP000001 起的流水号；
--     编辑商品时留空 → 沿用库里原值，不会把唯一标识清空；
--     手填仍受 uk_code 唯一约束。
--     历史上为空的 SKU 由 ProductSkuBackfillRunner 在启动时补齐，无需手工 UPDATE。
--
--   重复执行会报「Duplicate column」，说明已经加过了，忽略即可。
-- ------------------------------------------------------------
-- ALTER TABLE `figure_product`
--     ADD COLUMN `barcode` varchar(50) DEFAULT NULL COMMENT '品类条形码（EAN/UPC），可空；同品类可共用，不设唯一' AFTER `code`,
--     ADD INDEX `idx_barcode` (`barcode`);
