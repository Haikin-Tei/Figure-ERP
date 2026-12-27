#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 Figure-ERP 项目技术详情单文件 HTML。"""

import html
import os
import re
import json
import subprocess
from datetime import datetime

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(
    os.path.dirname(os.path.abspath(__file__)))))
CONTRACT = os.path.join(ROOT, "server/docs/api-contract.md")
OUT = os.path.join(ROOT, "docs/项目技术详情.html")
DB = "figure_erp"
MYSQL_ARGS = ["mysql", "-uroot", "-pGenshin20200915", "-S", "/tmp/mysql.sock", "-N", "-B", "-e"]

SLUG_USED = {}


def esc(s):
    return html.escape(str(s), quote=False)


def slug(text):
    s = re.sub(r"[^\w\u4e00-\u9fa5]+", "-", text).strip("-").lower() or "sec"
    if s in SLUG_USED:
        SLUG_USED[s] += 1
        return "%s-%d" % (s, SLUG_USED[s])
    SLUG_USED[s] = 1
    return s


RAW_TAG = re.compile(r"</?(?:i|b|em|span|strong|br|small|wbr)\b[^>]*>")


def inline(s):
    """行内 markdown -> html。自带的白名单标签先保护，避免被当成文本转义。"""
    s = str(s)
    raws = []

    def keep_raw(m):
        raws.append(m.group(0))
        return "\x02%d\x02" % (len(raws) - 1)

    s = RAW_TAG.sub(keep_raw, s)

    codes = []

    def keep(m):
        codes.append(m.group(1))
        return "\x00%d\x00" % (len(codes) - 1)

    s = re.sub(r"`([^`]+)`", keep, s)
    s = esc(s)
    s = re.sub(r"\*\*([^*]+)\*\*", r"<strong>\1</strong>", s)
    s = re.sub(r"\[([^\]]+)\]\(([^)]+)\)", r'<a href="\2" target="_blank">\1</a>', s)
    s = re.sub(r"\x00(\d+)\x00", lambda m: "<code>%s</code>" % esc(codes[int(m.group(1))]), s)
    s = re.sub(r"\x02(\d+)\x02", lambda m: raws[int(m.group(1))], s)
    return s


def split_row(line):
    line = line.strip()
    if line.startswith("|"):
        line = line[1:]
    if line.endswith("|"):
        line = line[:-1]
    return [p.replace("\\|", "|").strip() for p in re.split(r"(?<!\\)\|", line)]


SEP_RE = re.compile(r"^\s*\|?[\s:|-]+\|[\s:|-]*$")
BLOCK_RE = re.compile(r"^(#{1,6}\s|>|\||```|-{3,}$|[-*+]\s|\d+\.\s)")


def render_table(rows, cls="", header=True):
    if not rows:
        return ""
    out = ['<div class="tw"><table%s>' % (' class="%s"' % cls if cls else "")]
    body = rows
    if header:
        out.append("<thead><tr>" + "".join("<th>%s</th>" % inline(c) for c in rows[0]) + "</tr></thead>")
        body = rows[1:]
    out.append("<tbody>")
    for r in body:
        out.append("<tr>" + "".join("<td>%s</td>" % inline(c) for c in r) + "</tr>")
    out.append("</tbody></table></div>")
    return "".join(out)


def md_to_html(md):
    lines = md.split("\n")
    out, i, n = [], 0, len(lines)
    while i < n:
        line = lines[i]
        s = line.strip()

        if s.startswith("```"):
            lang = s[3:].strip()
            i += 1
            buf = []
            while i < n and not lines[i].strip().startswith("```"):
                buf.append(lines[i])
                i += 1
            i += 1
            cls = "code" + (" lang-" + re.sub(r"[^\w]", "", lang) if lang else "")
            out.append('<pre class="%s"><code>%s</code></pre>' % (cls, esc("\n".join(buf))))
            continue

        if s.startswith("|") and i + 1 < n and SEP_RE.match(lines[i + 1]):
            rows = [split_row(s)]
            i += 2
            while i < n:
                t = lines[i].strip()
                if t.startswith("|"):
                    rows.append(split_row(t))
                    i += 1
                elif not t:
                    # 表格中间被空行打断时，向下跳过空行继续（源文档常见瑕疵）
                    k = i
                    while k < n and not lines[k].strip():
                        k += 1
                    if k < n and lines[k].strip().startswith("|"):
                        i = k
                    else:
                        break
                else:
                    break
            out.append(render_table(rows))
            continue

        m = re.match(r"^(#{1,6})\s+(.*)$", s)
        if m:
            lv, text = len(m.group(1)), m.group(2).strip()
            sid = slug(text)
            tag = "h%d" % lv
            out.append('<%s id="%s">%s</%s>' % (tag, sid, inline(text), tag))
            i += 1
            continue

        if s.startswith(">"):
            buf = []
            while i < n and lines[i].strip().startswith(">"):
                buf.append(lines[i].strip()[1:].strip())
                i += 1
            out.append("<blockquote><p>%s</p></blockquote>" % inline(" ".join(buf)))
            continue

        if re.match(r"^-{3,}$", s):
            out.append("<hr>")
            i += 1
            continue

        if re.match(r"^[-*+]\s+", s):
            out.append("<ul>")
            while i < n and re.match(r"^[-*+]\s+", lines[i].strip()):
                out.append("<li>%s</li>" % inline(re.sub(r"^[-*+]\s+", "", lines[i].strip())))
                i += 1
            out.append("</ul>")
            continue

        if re.match(r"^\d+\.\s+", s):
            out.append("<ol>")
            while i < n and re.match(r"^\d+\.\s+", lines[i].strip()):
                out.append("<li>%s</li>" % inline(re.sub(r"^\d+\.\s+", "", lines[i].strip())))
                i += 1
            out.append("</ol>")
            continue

        if not s:
            i += 1
            continue

        if s.startswith("|"):
            rows = []
            while i < n and lines[i].strip().startswith("|"):
                rows.append(split_row(lines[i]))
                i += 1
            out.append(render_table(rows, header=False))
            continue

        buf = []
        while i < n and lines[i].strip() and not BLOCK_RE.match(lines[i].strip()):
            buf.append(lines[i].strip())
            i += 1
        if not buf:
            # 兜底：行首命中块级标记但前面的分支都没接住，原样输出并前进，避免死循环
            out.append("<p>%s</p>" % inline(lines[i].strip()))
            i += 1
        else:
            out.append("<p>%s</p>" % inline(" ".join(buf)))
    return "".join(out)


# ---------------------------------------------------------------- 元数据

def query(sql):
    r = subprocess.run(MYSQL_ARGS + [sql], capture_output=True, text=True)
    if r.returncode != 0:
        raise SystemExit("查询数据库失败：" + r.stderr.strip())
    return r.stdout.strip()


def load_tables():
    out = query(
        "select TABLE_NAME, TABLE_COMMENT, ifnull(TABLE_ROWS,0) from information_schema.TABLES "
        "where TABLE_SCHEMA='%s' and TABLE_TYPE='BASE TABLE' order by TABLE_NAME;" % DB
    )
    res = []
    for line in out.split("\n"):
        if line.strip():
            p = line.split("\t")
            res.append({"name": p[0], "comment": p[1], "rows": p[2]})
    return res


def load_cols():
    out = query(
        "select TABLE_NAME, ORDINAL_POSITION, COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, "
        "ifnull(COLUMN_DEFAULT,''), COLUMN_KEY, EXTRA, COLUMN_COMMENT "
        "from information_schema.COLUMNS where TABLE_SCHEMA='%s' "
        "order by TABLE_NAME, ORDINAL_POSITION;" % DB
    )
    cols = {}
    for line in out.split("\n"):
        p = line.split("\t")
        if len(p) < 9:
            continue
        cols.setdefault(p[0], []).append({
            "name": p[2], "type": p[3], "nullable": p[4] == "YES",
            "default": p[5], "key": p[6], "extra": p[7], "comment": p[8],
        })
    return cols


def load_idx():
    out = query(
        "select TABLE_NAME, INDEX_NAME, GROUP_CONCAT(COLUMN_NAME order by SEQ_IN_INDEX), NON_UNIQUE "
        "from information_schema.STATISTICS where TABLE_SCHEMA='%s' "
        "group by TABLE_NAME, INDEX_NAME, NON_UNIQUE order by TABLE_NAME, INDEX_NAME;" % DB
    )
    idx = {}
    for line in out.split("\n"):
        p = line.split("\t")
        if len(p) < 4:
            continue
        idx.setdefault(p[0], []).append({"name": p[1], "cols": p[2], "unique": p[3] == "0"})
    return idx


GROUPS = [
    ("系统与权限", "登录账号、员工档案变更审批、站内消息、个人待办。",
     ["sys_user", "sys_user_change", "sys_message", "work_todo"]),
    ("员工事务", "考勤打卡、请假申请与审批、加班申请与审批。",
     ["attendance_record", "leave_apply", "overtime_apply"]),
    ("商品与内容目录", "手办商品主档、ACG 作品档案、作品热度快照、厂商与供应商目录。",
     ["figure_product", "acg_work", "acg_heat_log", "manufacturer", "supplier"]),
    ("仓储与库存", "仓库/货架档案、实时库存、入库单、库内转储单及其明细。",
     ["warehouse", "shelf", "stock", "inbound_order", "inbound_item", "transfer_order", "transfer_item"]),
    ("物流运输", "物流价格表、价格变更审批单、物流单（发货运输单）及明细。",
     ["logistics_price", "logistics_price_change", "logistics_price_change_item",
      "logistics_order", "logistics_order_item"]),
    ("销售订单", "全渠道销售订单（拼多多/抖音/小程序等）及其商品明细，含建议零售价与低价单审批。",
     ["sales_order", "sales_order_item"]),
    ("拍卖与预售订单", "直播间一口价拍卖单（展示图片 + 产品状态多选 + 买家电话脱敏）与新货预售单（定金 + 尾款，交期不定，客户电话脱敏）。",
     ["auction_order", "presale_order"]),
    ("优惠管理", "优惠券规则（满减券 / 折扣券）与已发放到客户的券（发券时快照规则与客户资料，核销 / 作废与统计）。",
     ["promo_coupon", "promo_coupon_issue"]),
    ("历史遗留", "早期版本留下的表，当前 Java 代码已完全不再读写，仅保留数据。",
     ["area"]),
]

TABLE_DESC = {
    "sys_user": "所有能登录系统的人。一个员工 = 一条记录，带角色、部门、层级、状态；密码以 BCrypt 哈希存储，任何接口都不会返回密码字段。",
    "sys_user_change": "人事专员修改员工信息时不能直接改，必须先提交一张变更单，由人事主管审批通过后才落到 sys_user，前后值各存一份快照。",
    "sys_message": "站内通知。单据审批、任务指派等操作会给相关人写一条消息，前端顶栏的红点未读数就读这张表。",
    "work_todo": "个人待办 / 今日工作计划，每条挂在一个用户身上，带完成状态与优先级。",
    "attendance_record": "一人一天一条考勤，记录上下班时间、工时、异常类型（迟到 / 早退 / 缺卡等）。",
    "leave_apply": "请假申请单。带审批状态、审批人、审批意见；由谁审批取决于申请人的层级。",
    "overtime_apply": "加班申请单。结构与请假单类似，只能本人提交，按层级逐级审批。",
    "figure_product": "手办商品主档，整个系统的核心主数据。SKU（code）是唯一标识；带盒重量是运费报价的输入，图片是前端列表的展示源；建议零售价 retail_price（可空）在录单选择商品时带出作为单价，成交价低于它需主管审批。",
    "acg_work": "ACG 作品档案（动漫 / 游戏 IP）。商品可以挂到作品下，用于「作品目录」筛选和选品分析。",
    "acg_heat_log": "按天记录作品的热度值（搜索指数 / 讨论量等），只服务于「选品分析」的趋势对比，不参与任何交易。",
    "manufacturer": "手办 / 景品厂商目录（GSC、ALTER、寿屋这类）。商品填了厂商后，品牌名会自动取厂商正式名称。",
    "supplier": "进货渠道 / 供应商档案，含结算方式、采购负责人、联系方式（对外展示时做脱敏）。",
    "warehouse": "仓库档案。库存、入库单、转储单都以仓库为第一维度。",
    "shelf": "货架档案，隶属某个仓库。库存精确到「仓库 + 货架」这一格。",
    "stock": "实时库存表。一行 = 一个商品在某个仓库某个货架上的可用数量，是所有出入库动作的最终落点。",
    "inbound_order": "入库单。一次到货一张单，带供应商、仓库、入库类型、状态；只有确认入库时才真正写 stock。",
    "inbound_item": "入库单明细，一行一个商品，记录数量、进价、落位货架。",
    "transfer_order": "库内转储单（从 A 仓 A 架挪到 B 仓 B 架），不改变总量、只改分布；审批流：待审核 W → 转储中 A → 已转储 C（或 W → R 已驳回 / A·C → X 已作废）；新建 / 审核不动库存，完成转储时才搬库存并生成台账。",
    "transfer_item": "转储单明细，一行一个商品及转储数量；成本在待审核 / 转储中为预估，完成转储时按源库位实际均价重算。",
    "logistics_price": "物流价格表。一行 = 某物流商某线路的首重价格 + 续重单价，报价接口按商品带盒重量比价。",
    "logistics_price_change": "物流价格的变更单。价格不允许直接改，必须走「提交变更单 → 审批 → 生效」，留完整审计链。",
    "logistics_price_change_item": "变更单明细，一行一个价格项，把「改前值 / 改后值」成对存下来。",
    "logistics_order": "物流单 / 发货运输单，一张单对应一次实际发货，带运单号、承运商、状态流转；v2.39 新增 source_type / source_id / source_no 记录来源单据（S 销售订单 / T 转储预留 / 空或 M 手工单），物流单列表改为混合任务列表：销售待发货行点「发货物流」自动生成运输中物流单，退货待接收行点「确认接收」把回收单推进到待验货。",
    "logistics_order_item": "物流单明细，一行一个商品及件数；product_id 自 v2.39 起可空（销售单快照明细可能来自未建档散货，重量按 0）。",
    "sales_order": "销售订单主档，覆盖所有销售渠道（拼多多、抖音直播、小程序、淘宝、京东、小红书、微信、线下、其它）。金额字段全部由后端按明细重算，不接受前端传入；客户电话列表接口不下发明文（仅返回掩码 customerPhoneMasked），完整号码只在详情接口返回。状态除 P 待发货 / S 已发货 / D 已完成 / X 已取消外，新增 W 待审批 / R 已驳回：任一行成交价低于商品建议零售价即进入 W，主管审批通过才变 P，驳回则 R；审批人 / 时间 / 意见（approve_*）与备注留痕一并落库。",
    "sales_order_item": "销售订单明细，一行一个商品。保存时把商品名称 / SKU / 成交单价与建议零售价（retail_price，按商品档案回查，不信任前端）快照下来，商品之后改名改价也不影响历史单据。",
    "auction_order": "拍卖订单：直播间一口价拍出的拍品，一件一单不设明细，只记交易、不扣库存；可附一张展示图片 image_url；产品状态 product_status 为多选逗号串（MISB 全新未拆 / OPENED 已拆未摆 / DISPLAYED 已摆无盒 / DAMAGED 有损缺件，二手与全新均可选、可空）；二手 / 全新分类存 second_hand；买家电话列表接口打码 customer_phone_masked 口径，完整号码仅详情返回；状态与销售订单同一状态机。",
    "presale_order": "预售订单：新货预告预售，先收定金、货到后收尾款；交期不定、不设时效，表里没有到期 / 失效字段，也没有自动取消逻辑。金额 = 预售价 × 件数，尾款 = 总额 − 定金。客户电话明文落库，列表接口只给掩码、详情返回完整号码。",
    "recycle_order": "二手商品回收单：客户寄回闲置手办、工作室验货后收购打款或退回；可附展示图片 image_url，列表接口客户电话打码 customerPhoneMasked、完整号码仅详情返回。",
    "promo_coupon": "优惠券规则（券模板）：一次创建活动写一条，含券类型（满减券 / 折扣券）、门槛与减免金额或折扣率与最高优惠封顶、有效期（固定起止时间 / 发放后 N 天有效）、创建人与累计发放张数。发出去的券另存 promo_coupon_issue 并快照规则，之后改这里不影响已发出的券。",
    "promo_coupon_issue": "已发放到客户的券，每人每张一行、券码唯一（CP + yyyyMMdd + 至少 6 位流水）。规则与客户资料（姓名 / 电话）全部快照；status 只存 U 未使用 / D 已核销 / V 已作废，「已过期 E」由 status='U' 且 valid_end < NOW() 实时推导（无定时任务）；核销记录订单号 / 订单金额 / 后端计算的优惠金额，作废记录作废人 / 时间 / 原因。",
    "area": "区域档案，早期版本的仓库分区概念。当前 Java 代码里已无任何引用，也不在 schema.sql 中，属于历史遗留。",
}

FK = {
    "acg_heat_log.work_id": "acg_work",
    "attendance_record.user_id": "sys_user",
    "figure_product.manufacturer_id": "manufacturer",
    "figure_product.work_id": "acg_work",
    "inbound_item.inbound_id": "inbound_order",
    "inbound_item.product_id": "figure_product",
    "inbound_item.shelf_id": "shelf",
    "inbound_order.supplier_id": "supplier",
    "inbound_order.transfer_id": "transfer_order",
    "inbound_order.warehouse_id": "warehouse",
    "inbound_order.shelf_id": "shelf",
    "inbound_order.area_id": "area（遗留）",
    "leave_apply.approver_id": "sys_user",
    "leave_apply.user_id": "sys_user",
    "logistics_order_item.logistics_id": "logistics_order",
    "logistics_order_item.product_id": "figure_product",
    "logistics_price_change_item.change_id": "logistics_price_change",
    "logistics_price_change_item.price_id": "logistics_price",
    "logistics_price_change.apply_user_id": "sys_user",
    "logistics_price_change.approve_user_id": "sys_user",
    "overtime_apply.approver_id": "sys_user",
    "overtime_apply.user_id": "sys_user",
    "sales_order_item.order_id": "sales_order",
    "sales_order_item.product_id": "figure_product",
    "auction_order.product_id": "figure_product",
    "auction_order.warehouse_id": "warehouse",
    "auction_order.customer_id": "key_customer",
    "presale_order.product_id": "figure_product",
    "presale_order.warehouse_id": "warehouse",
    "presale_order.customer_id": "key_customer",
    "promo_coupon_issue.coupon_id": "promo_coupon",
    "promo_coupon_issue.customer_id": "key_customer",
    "shelf.area_id": "area（遗留）",
    "shelf.warehouse_id": "warehouse",
    "stock.area_id": "area（遗留）",
    "stock.product_id": "figure_product",
    "stock.shelf_id": "shelf",
    "stock.warehouse_id": "warehouse",
    "supplier.buyer_id": "sys_user",
    "sys_message.receiver_id": "sys_user",
    "sys_message.sender_id": "sys_user",
    "sys_user_change.applicant_id": "sys_user",
    "sys_user_change.approver_id": "sys_user",
    "sys_user_change.target_user_id": "sys_user",
    "transfer_item.product_id": "figure_product",
    "transfer_item.transfer_id": "transfer_order",
    "transfer_order.from_shelf_id": "shelf",
    "transfer_order.from_warehouse_id": "warehouse",
    "transfer_order.to_shelf_id": "shelf",
    "transfer_order.to_warehouse_id": "warehouse",
    "work_todo.user_id": "sys_user",
}

KEY_LABEL = {"PRI": "主键", "UNI": "唯一", "MUL": "索引", "": ""}


def type_hint(t):
    t0 = t.lower()
    if t0.startswith("bigint"):
        return "ID / 整数"
    if t0.startswith(("int", "tinyint", "smallint")):
        return "整数"
    if t0.startswith("decimal"):
        m = re.search(r"decimal\((\d+),(\d+)\)", t0)
        return "金额/小数"
    if t0.startswith("varchar"):
        m = re.search(r"\((\d+)\)", t0)
        return "字符串 %s 字" % m.group(1) if m else "字符串"
    if t0.startswith("char"):
        return "定长字符"
    if t0.startswith(("datetime", "timestamp")):
        return "时间"
    if t0.startswith("date"):
        return "日期"
    if t0.startswith("text"):
        return "长文本"
    return ""


def build_db_section(TABLES, cols, idxs):
    parts, toc = [], []
    total_cols = sum(len(v) for v in cols.values())
    total_idx = sum(len(v) for v in idxs.values())

    parts.append(
        '<p class="lead">全库只有 <b>1</b> 个数据库：<code>figure_erp</code>。其中业务表 <b>%d</b> 张，'
        "合计 <b>%d</b> 个字段、<b>%d</b> 个索引。<br>"
        "所有表都带同一组审计字段：<code>create_time</code>（创建时间）、<code>update_time</code>（更新时间）、"
        "<code>deleted</code>（逻辑删除，0 正常 / 1 已删除）。业务代码从不物理删数据，"
        "查询时框架自动补 <code>deleted = 0</code>，所以「删掉」的记录其实还在表里。</p>"
        % (len(TABLES), total_cols, total_idx)
    )

    group_of = {t: g[0] for g in GROUPS for t in g[2]}
    rows = [["表名", "中文名", "业务域", "字段数", "索引数", "当前行数", "状态"]]
    for t in TABLES:
        g = group_of.get(t["name"], "—")
        rows.append([
            "`%s`" % t["name"], t["comment"], g,
            str(len(cols.get(t["name"], []))), str(len(idxs.get(t["name"], []))),
            t["rows"], "遗留" if g == "历史遗留" else "在用",
        ])
    parts.append(render_table(rows, "overview2"))

    for gname, gdesc, tlist in GROUPS:
        gid = slug("db-" + gname)
        parts.append('<h3 id="%s">%s<span class="cnt">%d 张表</span></h3>' % (gid, esc(gname), len(tlist)))
        parts.append("<p>%s</p>" % esc(gdesc))
        toc.append({"level": 3, "text": gname, "id": gid})

        for tname in tlist:
            tinfo = next((x for x in TABLES if x["name"] == tname), None)
            if not tinfo:
                continue
            tid = slug("tbl-" + tname)
            parts.append('<div class="tcard" id="%s">' % tid)
            parts.append(
                '<div class="thead"><span class="tname">%s</span><span class="tcmt">%s</span>'
                '<span class="tmeta">%d 字段 · 约 %s 行</span></div>'
                % (esc(tname), esc(tinfo["comment"]), len(cols.get(tname, [])), tinfo["rows"])
            )
            parts.append('<p class="tdesc">%s</p>' % esc(TABLE_DESC.get(tname, "")))

            frows = [["字段名", "类型", "含义", "必填", "默认值", "键"]]
            for c in cols.get(tname, []):
                key = KEY_LABEL.get(c["key"], c["key"])
                if c["extra"] == "auto_increment":
                    key = (key + "·自增").strip("·")
                hint = type_hint(c["type"])
                frows.append([
                    "`%s`" % c["name"],
                    "`%s`" % c["type"] + ('<i class="th">%s</i>' % hint if hint else ""),
                    c["comment"] or "—",
                    "是" if c["nullable"] else '<b class="no">否</b>',
                    c["default"] if c["default"] not in ("", "None") else ("NULL" if c["nullable"] else "—"),
                    key,
                ])
            parts.append(render_table(frows))

            ilist = idxs.get(tname, [])
            if ilist:
                bits = []
                for it in ilist:
                    kind = "主键" if it["name"] == "PRIMARY" else ("唯一" if it["unique"] else "普通")
                    bits.append('<code>%s</code>(%s)<em>%s</em>' % (esc(it["name"]), esc(it["cols"]), kind))
                parts.append('<p class="idx"><b>索引：</b>%s</p>' % "　".join(bits))

            rel_out, rel_in = [], []
            for c in cols.get(tname, []):
                k = "%s.%s" % (tname, c["name"])
                if k in FK:
                    rel_out.append("<code>%s</code> → <code>%s</code>" % (c["name"], FK[k]))
            for other, ocols in cols.items():
                for c in ocols:
                    if FK.get("%s.%s" % (other, c["name"])) == tname:
                        rel_in.append("<code>%s.%s</code>" % (other, c["name"]))
            if rel_out or rel_in:
                seg = []
                if rel_out:
                    seg.append("<b>指向：</b>" + "，".join(rel_out))
                if rel_in:
                    more = "　等 %d 处" % len(rel_in) if len(rel_in) > 8 else ""
                    seg.append("<b>被引用：</b>" + "，".join(rel_in[:8]) + more)
                parts.append('<p class="rel">%s</p>' % "　".join(seg))
            parts.append("</div>")
    return "".join(parts), toc


def load_contract():
    with open(CONTRACT, encoding="utf-8") as f:
        lines = f.read().split("\n")
    marks = [(i, l.strip()[3:].strip()) for i, l in enumerate(lines) if re.match(r"^##\s+\d+\.", l)]
    sections = {}
    for k, (i, title) in enumerate(marks):
        end = marks[k + 1][0] if k + 1 < len(marks) else len(lines)
        sections[title.split(".")[0].strip()] = "\n".join(lines[i + 1:end])
    return sections


def parse_overview(body):
    rows, started = [], False
    for line in body.split("\n"):
        s = line.strip()
        if not s.startswith("|"):
            if started and rows:
                break
            continue
        cells = split_row(s)
        if not started:
            started = True
            continue
        if SEP_RE.match(line) or len(cells) < 8:
            continue
        rows.append({
            "id": cells[0], "module": cells[1], "method": cells[2], "path": cells[3],
            "name": cells[4], "perm": cells[5], "in": cells[6], "out": cells[7],
        })
    return rows


# 项目概览「功能模块地图」：把接口总览里的模块标签归并成业务域
API_MODULE_GROUPS = [
    ("系统 / 账号", "员工登录、账号与角色权限、隐私信息变更单", "`sys_user` `sys_user_change`",
     ["系统", "认证", "员工", "员工变更"]),
    ("员工事务", "考勤打卡、请假申请与审批、加班申请与审批", "`attendance_record` `leave_apply` `overtime_apply`",
     ["考勤", "请假", "加班"]),
    ("物流运输", "物流价格、价格变更审批、运费比价、物流单", "`logistics_price` `logistics_price_change` `logistics_order`",
     ["物流"]),
    ("商品与目录", "手办商品档案、ACG 作品、厂商、供应商、大客户", "`figure_product` `acg_work` `manufacturer` `supplier` `key_customer`",
     ["商品", "ACG", "厂商", "供应商", "大客户"]),
    ("仓储与库存", "仓库、货架、手办库存列表、出入库记录、转储", "`warehouse` `shelf` `stock` `inbound_order` `transfer_order`",
     ["仓库", "货架", "出入库", "库存", "转储"]),
    ("办公", "个人消息、待办 / 今日工作计划", "`sys_message` `work_todo`",
     ["消息", "待办"]),
    ("销售订单", "全渠道销售订单录入、改价、低价审批、状态流转、统计", "`sales_order` `sales_order_item`",
     ["订单"]),
    ("回收系统", "二手商品回收列表：建单、确认收货、验货收购 / 退回（含展示图片、电话打码）", "`recycle_order`",
     ["回收"]),
    ("储值卡充值", "储值卡模板、售卡订单、消费 / 退货回退 / 退卡售后与流水", "`prepaid_card_template` `prepaid_card_order` `prepaid_card_flow`",
     ["储值卡充值"]),
    ("拍卖与预售", "直播一口价拍卖单（展示图片 / 产品状态多选 / 电话打码）、新货预售单（定金 + 尾款，交期不定 / 电话打码）", "`auction_order` `presale_order`",
     ["拍卖订单", "预售订单"]),
    ("数据概览", "经营看板实时聚合（在库、入库、待发货、销售额、趋势与分布）", "跨表聚合（无独立表）",
     ["数据概览"]),
    ("优惠管理", "优惠券规则与发放、按客户或客群发券、核销 / 作废、发放与核销统计", "`promo_coupon` `promo_coupon_issue`",
     ["优惠券"]),
]


def count_controllers():
    base = os.path.join(ROOT, "server/src/main/java")
    n = 0
    for _dp, _ds, fs in os.walk(base):
        n += sum(1 for f in fs if f.endswith("Controller.java"))
    return n


CSS = r"""*{box-sizing:border-box}
html{scroll-behavior:auto;scroll-padding-top:20px}
body{margin:0;background:#f6f7f9;color:#1f2430;
  font:15px/1.75 -apple-system,BlinkMacSystemFont,"PingFang SC","Hiragino Sans GB","Microsoft YaHei",sans-serif;
  -webkit-font-smoothing:antialiased}
a{color:#2563eb;text-decoration:none}
a:hover{text-decoration:underline}
code{font-family:"SF Mono",Menlo,Consolas,monospace;font-size:.87em;
  background:#eef1f6;color:#b4266b;padding:1px 5px;border-radius:4px;word-break:break-word}

#sidebar{position:fixed;left:0;top:0;bottom:0;width:292px;background:#fff;
  border-right:1px solid #e6e8ee;display:flex;flex-direction:column;z-index:20}
#main{margin-left:292px;padding:0 48px 120px;max-width:1200px}

.brand{padding:22px 20px 12px;font-weight:700;font-size:17px;letter-spacing:.2px}
.brand small{display:block;font-weight:400;font-size:11.5px;color:#8a91a0;margin-top:4px;letter-spacing:0}
.searchbox{padding:0 14px 10px;position:relative}
.searchbox input{width:100%;padding:8px 11px;border:1px solid #dfe2ea;border-radius:8px;
  font-size:13px;outline:none;background:#fafbfc;font-family:inherit}
.searchbox input:focus{border-color:#2563eb;background:#fff;box-shadow:0 0 0 3px rgba(37,99,235,.08)}
#jumpList{position:absolute;left:14px;width:404px;top:100%;margin-top:-4px;background:#fff;
  border:1px solid #dfe2ea;border-radius:8px;box-shadow:0 10px 28px rgba(15,23,42,.14);
  max-height:330px;overflow-y:auto;z-index:40;display:none}
#jumpList div{padding:7px 12px;font-size:13px;cursor:pointer;display:flex;gap:8px;align-items:baseline}
#jumpList div:hover,#jumpList div.sel{background:#eaf1ff}
#jumpList .iid{font-family:"SF Mono",Menlo,monospace;font-size:11.5px;color:#1d4ed8;font-weight:600;min-width:54px}
#jumpList .iname{flex:1;color:#374151}
#jumpList .ipath{font-size:11px;color:#9aa1af;flex:0 0 auto}

#toc{flex:1;overflow-y:auto;padding:2px 10px 30px}
#toc a{display:block;padding:5px 10px;border-radius:6px;color:#4a5160;font-size:13.5px;
  border-left:2px solid transparent;line-height:1.5}
#toc a:hover{background:#f2f5fa;text-decoration:none}
#toc a.lv2{font-weight:600;color:#1f2430;margin-top:9px}
#toc a.lv3{padding-left:24px;font-size:12.8px;color:#5b6270}
#toc a.active{background:#eaf1ff;color:#1d4ed8;border-left-color:#2563eb}
.sidefoot{padding:10px 16px 16px;border-top:1px solid #eef0f4;font-size:11.5px;color:#9aa1af;line-height:1.6}

.hero{padding:54px 0 30px;border-bottom:1px solid #e6e8ee;margin-bottom:34px}
.hero h1{margin:0 0 10px;font-size:34px;letter-spacing:-.6px}
.hero .sub{color:#6b7280;font-size:15px;margin:0 0 24px;max-width:760px}
.stats{display:flex;gap:12px;flex-wrap:wrap}
.stat{background:#fff;border:1px solid #e6e8ee;border-radius:12px;padding:13px 20px;min-width:112px}
.stat b{display:block;font-size:25px;line-height:1.25;color:#1d4ed8;letter-spacing:-.5px}
.stat span{font-size:12px;color:#8a91a0}

h2{font-size:24px;margin:58px 0 8px;letter-spacing:-.3px}
h2::before{content:"";display:block;width:34px;height:3px;background:#2563eb;border-radius:2px;margin-bottom:14px}
h3{font-size:18px;margin:40px 0 10px;color:#111827}
h3 .cnt{font-size:12px;font-weight:400;color:#8a91a0;background:#eef1f6;padding:2px 8px;border-radius:20px;margin-left:8px;vertical-align:2px}
h4{font-size:15px;margin:26px 0 8px;color:#374151}
p{margin:10px 0}
p.lead{color:#4a5160;background:#fff;border:1px solid #e6e8ee;border-left:3px solid #2563eb;
  border-radius:8px;padding:14px 18px;margin:16px 0 22px;font-size:14.5px;line-height:1.8}
blockquote{margin:14px 0;padding:11px 16px;background:#fffbea;border-left:3px solid #f0b429;
  border-radius:6px;color:#6b5a20;font-size:14px}
blockquote p{margin:0}
hr{border:0;border-top:1px solid #e6e8ee;margin:34px 0}
ul,ol{margin:10px 0;padding-left:26px}
li{margin:4px 0}

.tw{overflow-x:auto;margin:14px 0 20px;border:1px solid #e6e8ee;border-radius:10px;background:#fff}
table{border-collapse:collapse;width:100%;font-size:13.5px}
th{background:#f3f5f9;text-align:left;font-weight:600;color:#374151;padding:9px 13px;
  border-bottom:1px solid #e6e8ee;white-space:nowrap}
td{padding:8px 13px;border-bottom:1px solid #f0f2f6;vertical-align:top}
tbody tr:last-child td{border-bottom:0}
tbody tr:hover td{background:#fafbfd}
td .th{color:#9aa1af;font-style:normal;font-size:11px;display:block;margin-top:1px}
b.no{color:#dc2626}

.tcard{background:#fff;border:1px solid #e6e8ee;border-radius:12px;padding:18px 20px 6px;margin:18px 0 26px}
.thead{display:flex;align-items:baseline;gap:12px;flex-wrap:wrap;padding-bottom:12px;border-bottom:1px solid #f0f2f6}
.tname{font-family:"SF Mono",Menlo,monospace;font-size:15.5px;font-weight:700;color:#1d4ed8}
.tcmt{font-size:14px;color:#374151}
.tmeta{font-size:11.5px;color:#9aa1af;margin-left:auto}
.tdesc{color:#4a5160;font-size:14px;margin:12px 0 4px}
.idx,.rel{font-size:12.5px;color:#6b7280;margin:6px 0 10px;line-height:1.9}
.idx em{font-style:normal;color:#9aa1af;font-size:11.5px;margin-left:3px}
.rel code,.idx code{background:#f4f6fa;color:#374151}

pre.code{background:#1e2430;color:#e6edf3;padding:14px 16px;border-radius:10px;overflow-x:auto;
  font-size:12.5px;line-height:1.65;margin:12px 0 18px}
pre.code code{background:none;color:inherit;padding:0;font-size:inherit;font-family:"SF Mono",Menlo,monospace}

.filters{display:flex;gap:8px;flex-wrap:wrap;margin:16px 0 12px;align-items:center}
.chip{border:1px solid #dfe2ea;background:#fff;border-radius:20px;padding:5px 13px;font-size:12.5px;
  cursor:pointer;color:#4a5160;user-select:none}
.chip:hover{border-color:#b9c2d4}
.chip.on{background:#2563eb;border-color:#2563eb;color:#fff}
.filters input{flex:1;min-width:220px;padding:7px 12px;border:1px solid #dfe2ea;border-radius:8px;
  font-size:13px;outline:none;font-family:inherit}
.filters input:focus{border-color:#2563eb}
.filters .flabel{font-size:12px;color:#9aa1af;margin-right:2px;white-space:nowrap}
.chip.mchip{font-family:"SF Mono",Menlo,monospace;font-size:11.5px;padding:4px 11px}
.chip.mchip.on{background:#1f2937;border-color:#1f2937;color:#fff}
.ovbar{display:flex;align-items:center;justify-content:space-between;gap:12px;flex-wrap:wrap;
  margin:12px 0 2px;font-size:12.5px;color:#6b7280}
.ovbar b{color:#1d4ed8;font-size:14px}
.ovbar .hint{color:#9aa1af}
.ovbar button{border:1px solid #dfe2ea;background:#fff;border-radius:8px;padding:5px 12px;
  font-size:12.5px;color:#4a5160;cursor:pointer;font-family:inherit}
.ovbar button:hover{border-color:#2563eb;color:#2563eb}
table.overview td.empty{text-align:center;color:#9aa1af;padding:26px 12px;font-size:13px}

.method{font-family:"SF Mono",Menlo,monospace;font-size:11px;font-weight:700;padding:2px 7px;
  border-radius:4px;background:#eef1f6;color:#475569;letter-spacing:.3px}
.m-GET{background:#e7f0ff;color:#1d4ed8}
.m-POST{background:#e6f7ee;color:#047857}
.m-PUT{background:#fff4e0;color:#b45309}
.m-DELETE{background:#fdeaea;color:#b91c1c}
table.overview td:first-child{font-family:"SF Mono",Menlo,monospace;font-weight:600;white-space:nowrap}
table.overview td:nth-child(3){white-space:nowrap}
table.overview td:nth-child(4) code{background:none;color:#374151;padding:0}
table.overview tr.hide{display:none}
table.overview2 td:first-child code{background:none;color:#1d4ed8;font-weight:600;padding:0}

.badge{display:inline-block;font-size:11px;padding:1px 7px;border-radius:20px;background:#eef1f6;color:#5b6270;vertical-align:1px}
.badge.warn{background:#fff4e0;color:#b45309}

#top{position:fixed;right:26px;bottom:26px;width:40px;height:40px;border-radius:50%;background:#fff;
  border:1px solid #dfe2ea;box-shadow:0 4px 14px rgba(15,23,42,.12);cursor:pointer;display:none;
  align-items:center;justify-content:center;font-size:16px;color:#4a5160;z-index:30}
#top:hover{color:#2563eb;border-color:#2563eb}

mark{background:#fff2a8;padding:0 1px;border-radius:2px}

@media(max-width:1040px){
  #sidebar{display:none}
  #main{margin-left:0;padding:0 18px 80px}
  .hero{padding-top:30px}
}
@media print{
  #sidebar,#top,.searchbox{display:none}
  #main{margin:0;max-width:none;padding:0}
  .tcard,.tw{break-inside:avoid}
  pre.code{background:#f4f6fa;color:#1f2430;border:1px solid #e6e8ee}
  body{background:#fff}
}

/* 表格内代码整词换行：拉丁词不劈开，超长才断；路径列允许在 / 处断行 */
table td code{word-break:keep-all;overflow-wrap:break-word}
table td .th{white-space:nowrap}
table.overview td:nth-child(4) code{word-break:keep-all;overflow-wrap:break-word}
table.overview td:nth-child(5){min-width:112px}
table.overview2 td:nth-child(2){min-width:150px}
table td:last-child{white-space:nowrap}
"""

PAGE = """<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Figure-ERP 项目技术详情</title>
<style>__CSS__</style>
</head>
<body>
<aside id="sidebar">
  <div class="brand">Figure-ERP<small>手办 ERP · 项目技术详情 __VER__</small></div>
  <div class="searchbox" id="jump">
    <input id="jumpInput" placeholder="搜接口 / 表名，如 PRO-03、库存" autocomplete="off">
    <div id="jumpList"></div>
  </div>
  <nav id="toc">__TOC__</nav>
  <div class="sidefoot">生成于 __NOW__<br>数据来源：MySQL 元数据 + 接口契约 __VER__</div>
</aside>

<div id="main">
  <header class="hero">
    <h1>Figure-ERP 项目技术详情</h1>
    <p class="sub">手办 ERP 全量技术说明书 —— 数据库表结构与字段含义、全部 __NA__ 个接口的入参与出参，按最新接口契约 __VER__ 生成。</p>
    <div class="stats">
      <div class="stat"><b>1</b><span>数据库</span></div>
      <div class="stat"><b>__NT__</b><span>数据表</span></div>
      <div class="stat"><b>__NC__</b><span>字段</span></div>
      <div class="stat"><b>__NI__</b><span>索引</span></div>
      <div class="stat"><b>__NA__</b><span>接口</span></div>
      <div class="stat"><b>__CTRL__</b><span>控制器</span></div>
    </div>
  </header>

  <h2 id="overview">一、项目概览</h2>
  <p class="lead">一句话说明：这是一个「手办商品从进货入库、库内存储、物流报价到多渠道销售、回收与储值卡」全链路自用的 ERP 系统。
  当前在用的主数据是手办商品、仓库货架库存、物流价格表、销售订单（常规 / 拍卖 / 预售）、回收单与储值卡；另有员工事务、个人消息 / 待办与经营数据概览。</p>

  <h3 id="ov-stack">1.1 技术栈与运行方式</h3>
  <div class="tw"><table>
  <thead><tr><th>层</th><th>技术</th><th>说明</th></tr></thead>
  <tbody>
  <tr><td>前端</td><td>Vue 3 + TypeScript + Element Plus + Pinia + ECharts + Vite</td><td>开发端口 5173（被占用会自动顺延 5174/5175），代码在 <code>front/</code></td></tr>
  <tr><td>后端</td><td>Spring Boot 4.1.2 + MyBatis-Plus</td><td>端口 8080，代码在 <code>server/</code>，所有接口前缀 <code>/api</code></td></tr>
  <tr><td>数据库</td><td>MySQL 9.4，库名 <code>figure_erp</code></td><td>建表脚本 <code>server/db/schema.sql</code>，全部表统一逻辑删除</td></tr>
  <tr><td>鉴权</td><td>JWT（Bearer Token）</td><td>有效期 8 小时，登录后放请求头 <code>Authorization</code>；权限按 <code>UserRole</code> 层级 / 角色编码在服务层校验</td></tr>
  <tr><td>接口调试</td><td>Swagger UI</td><td>运行后访问 <code>http://localhost:8080/swagger-ui.html</code></td></tr>
  <tr><td>环境与发布</td><td>三套隔离环境，当前仅启用 dev</td><td>dev 5173·8080·<code>figure_erp</code>（<code>./dev.sh</code>）；test 8088·8081·<code>figure_erp_test</code> 与 prod 8089·8082·<code>figure_erp_prod</code> 已暂时关闭（<code>deploy/env/*.env</code> 中 <code>ENV_ENABLED=0</code>，端口停用，配置 / 库 / 发布产物保留，改回 <code>1</code> 后 <code>./deploy/deploy.sh test|prod</code> 恢复发布）</td></tr>
  </tbody></table></div>
  <p>启动方式：项目根目录执行 <code>./dev.sh</code>（或双击 <code>dev.command</code>），停止执行 <code>./stop.sh</code>；
  日志在 <code>logs/server.log</code> 与 <code>logs/front.log</code>。</p>

  <h3 id="ov-modules">1.2 功能模块地图</h3>
  <div class="tw"><table>
  <thead><tr><th>模块</th><th>负责什么</th><th>核心表</th><th>接口数</th></tr></thead>
  <tbody>
__MODULES__
  </tbody></table></div>

  <h3 id="ov-dataflow">1.3 四条主数据流</h3>
  <p><b>① 进货线：</b>供应商 → <code>inbound_order</code>（入库单）→ 确认入库 → 写 <code>stock</code>（库存增加），落位到 <code>shelf</code> 货架。</p>
  <p><b>② 报价线：</b><code>figure_product</code>（带盒重量）× <code>logistics_price</code>（首重 + 续重）→ 运费报价接口算出各物流商的价格对比；改价必须先走 <code>logistics_price_change</code> 变更单审批。</p>
  <p><b>③ 销售订单线：</b><code>sales_order</code> + <code>sales_order_item</code>（常规销售订单）与 <code>auction_order</code>（拍卖）、<code>presale_order</code>（预售）各自状态流转，可关联大客户 <code>key_customer</code> 与发货仓库 <code>warehouse</code>。商品可设建议零售价，录单自动带出单价、允许改价；任一行成交价低于建议零售价时订单进入 <code>W</code> 待审批，主管审批通过才变 <code>P</code> 待发货、驳回则 <code>R</code> 已驳回。
  <span class="badge warn">注意：当前订单发货不会自动生成物流单、也不会自动扣减库存（联动待接入）</span></p>
  <p><b>④ 客户与资金线：</b><code>key_customer</code>（大客户）→ <code>recycle_order</code>（二手回收收购）／<code>prepaid_card_template</code> → <code>prepaid_card_order</code> → <code>prepaid_card_flow</code>（售卡、消费、退货回退、退卡流水）／<code>promo_coupon</code> → <code>promo_coupon_issue</code>（优惠券发券、核销、作废）；<code>dashboard</code> 跨表实时聚合上述数据供经营看板。</p>

  <h2 id="db">二、数据库设计</h2>
  <h3 id="db-summary">2.1 全库总览</h3>
  __DB__

  <h2 id="spec">三、接口规范</h2>
  <p class="lead">所有接口遵守同一套约定，先看这章再看接口详情会轻松很多：响应永远是 HTTP 200 + <code>code</code> 字段、
  分页固定 <code>pageNum / pageSize</code>、鉴权靠请求头 Token、权限在服务层校验。</p>
  __COMMON__

  <h2 id="apilist">四、接口总览（__NA__ 个）</h2>
  <p class="lead">可以按模块、请求方法或关键字组合筛选；点接口号可跳到第五章对应详情。共 __NA__ 个接口：GET __N_GET__ / POST __N_POST__ / PUT __N_PUT__ / DELETE __N_DELETE__。</p>
  <div class="filters" id="moduleChips"><span class="flabel">模块</span>__CHIPS__</div>
  <div class="filters" id="methodChips"><span class="flabel">方法</span>__MCHIPS__</div>
  <div class="filters"><input id="ovSearch" placeholder="筛选接口：输入 ID（AUC-03）、路径（/api/order）或中文（订单）"></div>
  <div class="ovbar"><span>匹配到 <b id="ovCount">__NA__</b> 个接口 <span class="hint">（筛选即时生效，可组合使用）</span></span><button id="ovReset" type="button">重置筛选</button></div>
  __OVTABLE__

  <h2 id="apidetail">五、接口详情</h2>
  <p class="lead">每个接口都写明：方法与路径、权限要求、入参字段表（含必填与约束）、出参结构、错误码、示例。
  入参里的 <code>XxxQuery</code> / <code>XxxSaveRequest</code> 是后端接收对象的类名，字段表就是它包含的字段。</p>
  __DETAIL__

  <h2 id="appendix">六、附录：变更记录</h2>
  <p class="lead">接口契约的版本演进历史，当前版本 <b>__VER__</b>。</p>
  __APPENDIX__
</div>

<div id="top">↑</div>
<script>
const IDX = __IDX__;
const input = document.getElementById('jumpInput');
const list = document.getElementById('jumpList');
let sel = -1, cur = [];

function render(q){
  q = q.trim().toLowerCase();
  if(!q){ list.style.display='none'; cur=[]; return; }
  cur = IDX.filter(x => (x.id+' '+x.name+' '+x.path+' '+x.module).toLowerCase().includes(q)).slice(0,24);
  if(!cur.length){ list.style.display='none'; return; }
  sel = 0;
  list.innerHTML = cur.map((x,i)=>`<div data-i="${i}" class="${i===0?'sel':''}">
     <span class="iid">${x.id}</span><span class="iname">${x.name}</span><span class="ipath">${x.module}</span></div>`).join('');
  list.style.display='block';
}
function go(i){
  const x = cur[i]; if(!x) return;
  const el = document.getElementById(x.anchor);
  if(el){
    window.scrollTo(0, el.getBoundingClientRect().top + window.scrollY - 16);
    el.style.transition='background .4s'; el.style.background='#fff7cc';
    setTimeout(()=>{el.style.background='';},1500);
  }
  list.style.display='none'; input.blur();
}
input.addEventListener('input', e=>render(e.target.value));
input.addEventListener('keydown', e=>{
  if(!cur.length) return;
  if(e.key==='ArrowDown'){e.preventDefault(); sel=Math.min(sel+1,cur.length-1); paint();}
  else if(e.key==='ArrowUp'){e.preventDefault(); sel=Math.max(sel-1,0); paint();}
  else if(e.key==='Enter'){e.preventDefault(); go(sel);}
  else if(e.key==='Escape'){list.style.display='none';}
});
function paint(){
  [...list.children].forEach((d,i)=>d.classList.toggle('sel', i===sel));
  const el = list.children[sel]; if(el) el.scrollIntoView({block:'nearest'});
}
list.addEventListener('click', e=>{
  const d = e.target.closest('div[data-i]'); if(!d) return;
  go(+d.dataset.i);
});
document.addEventListener('click', e=>{
  if(!document.getElementById('jump').contains(e.target)) list.style.display='none';
});

const chips = document.querySelectorAll('#moduleChips .chip');
const mchips = document.querySelectorAll('#methodChips .chip');
const ovRows = [...document.querySelectorAll('table.overview tbody tr')].filter(tr => tr.id !== 'ovEmpty');
const ovSearch = document.getElementById('ovSearch');
const ovCount = document.getElementById('ovCount');
const ovEmpty = document.getElementById('ovEmpty');
let curModule = '*', curMethod = '*';
function applyFilter(){
  const q = ovSearch.value.trim().toLowerCase();
  let shown = 0;
  ovRows.forEach(tr=>{
    const okM = curModule==='*' || tr.dataset.m===curModule;
    const okMeth = curMethod==='*' || tr.dataset.method===curMethod;
    const okQ = !q || tr.dataset.k.includes(q);
    const ok = okM && okMeth && okQ;
    tr.classList.toggle('hide', !ok);
    if(ok) shown++;
  });
  if (ovCount) ovCount.textContent = shown;
  if (ovEmpty) ovEmpty.classList.toggle('hide', shown > 0);
}
chips.forEach(c=>c.addEventListener('click', ()=>{
  chips.forEach(x=>x.classList.remove('on'));
  c.classList.add('on');
  curModule = c.dataset.m;
  applyFilter();
}));
mchips.forEach(c=>c.addEventListener('click', ()=>{
  mchips.forEach(x=>x.classList.remove('on'));
  c.classList.add('on');
  curMethod = c.dataset.method;
  applyFilter();
}));
ovSearch.addEventListener('input', applyFilter);
const ovReset = document.getElementById('ovReset');
if (ovReset) ovReset.addEventListener('click', ()=>{
  ovSearch.value = '';
  curModule = '*'; curMethod = '*';
  chips.forEach(x=>x.classList.toggle('on', x.dataset.m === '*'));
  mchips.forEach(x=>x.classList.toggle('on', x.dataset.method === '*'));
  applyFilter();
});

const links = [...document.querySelectorAll('#toc a')];
const targets = links.map(a=>document.getElementById(a.getAttribute('href').slice(1))).filter(Boolean);
function onScroll(){
  let idx = 0;
  for(let i=0;i<targets.length;i++){
    if(targets[i].getBoundingClientRect().top <= 120) idx = i;
  }
  links.forEach(a=>a.classList.remove('active'));
  if(links[idx]) links[idx].classList.add('active');
  document.getElementById('top').style.display = window.scrollY>600 ? 'flex' : 'none';
}
window.addEventListener('scroll', onScroll, {passive:true});
document.getElementById('top').onclick = ()=>window.scrollTo({top:0,behavior:'smooth'});
onScroll();
</script>
</body>
</html>
"""


def main():
    TABLES = load_tables()
    cols = load_cols()
    idxs = load_idx()
    sections = load_contract()
    overview = parse_overview(sections["2"])
    with open(CONTRACT, encoding="utf-8") as f:
        _head = f.read(600)
    _ver = re.search(r"文档版本：\*\*(v[\d.]+)\*\*", _head)
    version = _ver.group(1) if _ver else "v2.29"

    db_html, db_toc = build_db_section(TABLES, cols, idxs)
    common_html = md_to_html(sections["1"])

    modules = []
    for r in overview:
        if r["module"] not in modules:
            modules.append(r["module"])
    chips = ['<span class="chip on" data-m="*">全部 %d</span>' % len(overview)]
    for m in modules:
        chips.append('<span class="chip" data-m="%s">%s %d</span>'
                     % (esc(m), esc(m), sum(1 for r in overview if r["module"] == m)))

    method_counts = {m: sum(1 for r in overview if r["method"] == m) for m in ("GET", "POST", "PUT", "DELETE")}
    mchips = ['<span class="chip mchip on" data-method="*">全部 %d</span>' % len(overview)]
    for m in ("GET", "POST", "PUT", "DELETE"):
        mchips.append('<span class="chip mchip" data-method="%s">%s %d</span>' % (m, m, method_counts[m]))

    # 功能模块地图（接口数由总览实时统计，避免写死数字过期）
    covered = {t for g in API_MODULE_GROUPS for t in g[3]}
    mrows = []
    for title, desc, core, tags in API_MODULE_GROUPS:
        cnt = sum(1 for r in overview if r["module"] in tags)
        mrows.append("<tr><td><b>%s</b></td><td>%s</td><td>%s</td><td><b>%d</b></td></tr>"
                     % (esc(title), esc(desc), inline(core), cnt))
    for m in modules:
        if m not in covered:
            cnt = sum(1 for r in overview if r["module"] == m)
            mrows.append("<tr><td><b>%s</b></td><td>—</td><td>—</td><td><b>%d</b></td></tr>" % (esc(m), cnt))
    modules_html = "\n  ".join(mrows)

    orows = []
    for r in overview:
        orows.append(
            '<tr data-m="%s" data-method="%s" data-k="%s"><td><a href="#%s">%s</a></td><td>%s</td>'
            '<td><span class="method m-%s">%s</span></td><td><code>%s</code></td>'
            "<td>%s</td><td>%s</td><td>%s</td><td>%s</td></tr>"
            % (esc(r["module"]), r["method"], esc((r["id"] + r["name"] + r["path"] + r["module"]).lower()),
               "api-" + r["id"].lower(), esc(r["id"]), esc(r["module"]),
               r["method"], r["method"], esc(r["path"]).replace("/", "/<wbr>"), esc(r["name"]),
               inline(r["perm"]), inline(r["in"]), inline(r["out"]))
        )
    orows.append('<tr id="ovEmpty" class="hide"><td colspan="8" class="empty">'
                 "没有匹配的接口，试试换关键词或调整筛选条件</td></tr>")
    ov_table = ('<div class="tw"><table class="overview"><thead><tr>'
                "<th>ID</th><th>模块</th><th>方法</th><th>路径</th><th>名称</th>"
                "<th>权限</th><th>入参</th><th>出参</th></tr></thead><tbody>"
                + "".join(orows) + "</tbody></table></div>")

    detail_chapters = [
        ("3", "共享数据结构", "被多个接口复用的出参结构。接口详情里提到 `UserVO` 这类名字时，字段定义都在这一章。"),
        ("4", "系统接口", "健康检查、数据库连通性检查、系统字典。"),
        ("5", "认证接口", "登录、当前登录用户、退出登录。"),
        ("6", "员工管理接口", "员工账号、考勤、请假、加班、员工信息变更单。"),
        ("7", "物流管理接口", "物流价格、价格变更审批、运费报价、物流单。"),
        ("8", "商品（手办）管理接口", "手办商品档案的增删改查、图片上传、启用停用、建议零售价维护。"),
        ("9", "库存管理接口", "仓库、货架、手办库存列表、出入库记录、转储、库存。"),
        ("10", "目录维护接口", "作品目录、厂商目录、供应商目录、大客户目录、选品分析。"),
        ("11", "个人消息接口", "站内消息列表与已读处理。"),
        ("12", "个人待办接口", "待办与今日工作计划。"),
        ("13", "枚举与常量", "所有状态码、渠道码、角色码的取值对照表。"),
        ("14", "销售订单接口", "全渠道销售订单的增删改查、改价、状态流转、统计与低价单审批（W 待审批 / R 已驳回；客户电话列表打码 / 详情返回完整号码）。"),
        ("15", "回收系统接口", "二手商品回收列表的建单、状态流转与统计（展示图片、客户电话列表打码 / 详情返回完整号码）。"),
        ("16", "储值卡充值接口", "储值卡模板、售卡订单（购买记录、一次延期、作废、售后：消费 / 退货回退 / 退卡）。"),
        ("17", "数据概览接口", "经营数据看板：核心指标 / 运营速览 / 出入库趋势 / 库存分布 / 最新入库与订单。"),
        ("18", "拍卖订单接口", "直播间一口价拍卖单的建单、编辑、状态流转、统计与字典（展示图片、产品状态多选、买家电话列表打码 / 详情返回完整号码）。"),
        ("19", "预售订单接口", "新货预售单的建单、编辑、定金 / 到货 / 尾款流转与统计（客户电话列表打码 / 详情返回完整号码）。"),
        ("20", "优惠券接口", "优惠管理：满减券 / 折扣券的创建与按客户或客群发放、发放与核销记录、核销（后端按规则计算优惠并封顶）、作废、统计与预设客群。"),
    ]

    detail_parts, detail_toc, anchors = [], [], {}
    for i, (num, title, desc) in enumerate(detail_chapters, start=1):
        sid = "ch-%s" % num
        body_html = md_to_html(sections[num])
        # 把章内的 h3 接口标题补上 api-xxx 锚点
        for m in re.finditer(r'<h([34]) id="([^"]+)">(?:<strong>)?([A-Z]+-\d+)', body_html):
            aid = "api-" + m.group(3).lower()
            body_html = body_html.replace('<h%s id="%s">' % (m.group(1), m.group(2)),
                                         '<h%s id="%s">' % (m.group(1), aid), 1)
            anchors[m.group(3)] = aid
        detail_parts.append('<h2 id="%s">5.%d %s</h2>' % (sid, i, esc(title)))
        detail_parts.append('<p class="lead">%s</p>' % inline(desc))
        detail_parts.append(body_html)
        detail_toc.append({"level": 2, "text": "5.%d %s" % (i, title), "id": sid})

    appendix_html = md_to_html(sections["21"])

    toc = [
        {"level": 2, "text": "一、项目概览", "id": "overview"},
        {"level": 3, "text": "1.1 技术栈与运行方式", "id": "ov-stack"},
        {"level": 3, "text": "1.2 功能模块地图", "id": "ov-modules"},
        {"level": 3, "text": "1.3 四条主数据流", "id": "ov-dataflow"},
        {"level": 2, "text": "二、数据库设计", "id": "db"},
        {"level": 3, "text": "2.1 全库总览", "id": "db-summary"},
    ] + db_toc + [
        {"level": 2, "text": "三、接口规范", "id": "spec"},
        {"level": 2, "text": "四、接口总览（%d 个）" % len(overview), "id": "apilist"},
        {"level": 2, "text": "五、接口详情", "id": "apidetail"},
    ] + detail_toc + [
        {"level": 2, "text": "六、附录：变更记录", "id": "appendix"},
    ]
    toc_html = "".join('<a class="lv%d" href="#%s">%s</a>' % (t["level"], t["id"], esc(t["text"])) for t in toc)

    idx_json = json.dumps([
        {"id": r["id"], "name": r["name"], "path": r["path"], "module": r["module"],
         "anchor": anchors.get(r["id"], "api-" + r["id"].lower())}
        for r in overview
    ], ensure_ascii=False)

    page = (PAGE
            .replace("__CSS__", CSS)
            .replace("__TOC__", toc_html)
            .replace("__VER__", version)
            .replace("__NOW__", datetime.now().strftime("%Y-%m-%d %H:%M"))
            .replace("__NT__", str(len(TABLES)))
            .replace("__NC__", str(sum(len(v) for v in cols.values())))
            .replace("__NI__", str(sum(len(v) for v in idxs.values())))
            .replace("__NA__", str(len(overview)))
            .replace("__DB__", db_html)
            .replace("__COMMON__", common_html)
            .replace("__CHIPS__", "".join(chips))
            .replace("__MCHIPS__", "".join(mchips))
            .replace("__MODULES__", modules_html)
            .replace("__CTRL__", str(count_controllers()))
            .replace("__N_GET__", str(method_counts["GET"]))
            .replace("__N_POST__", str(method_counts["POST"]))
            .replace("__N_PUT__", str(method_counts["PUT"]))
            .replace("__N_DELETE__", str(method_counts["DELETE"]))
            .replace("__OVTABLE__", ov_table)
            .replace("__DETAIL__", "".join(detail_parts))
            .replace("__APPENDIX__", appendix_html)
            .replace("__IDX__", idx_json))

    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8") as f:
        f.write(page)
    print("OK", OUT, os.path.getsize(OUT), "bytes")
    print("tables=%d cols=%d api=%d anchors=%d" % (len(TABLES), sum(len(v) for v in cols.values()),
                                                   len(overview), len(anchors)))


if __name__ == "__main__":
    main()
