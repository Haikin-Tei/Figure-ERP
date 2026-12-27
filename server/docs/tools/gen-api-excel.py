#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
生成《接口契约总表.xlsx》—— 手办管家 / Figure-ERP 后端 223 个接口的总目录 + 字段级入参出参。

数据源：
  1) server/docs/api-contract.md
     —— 接口编号 / 模块 / 名称 / 权限要求 / 总览概要 / 错误码 / 业务规则
  2) 运行中的后端 OpenAPI：GET http://127.0.0.1:8080/v3/api-docs
     —— 方法 / 路径 / 字段级入参、出参、类型、必填、约束、示例、数据模型

用法：
  python3 server/docs/tools/gen-api-excel.py
  python3 server/docs/tools/gen-api-excel.py --api-docs http://127.0.0.1:8080/v3/api-docs \
      --out docs/接口契约总表.xlsx

约定：接口有增删改时，先更新 server/docs/api-contract.md，再重新运行本脚本；不要手动改 xlsx。
"""
from __future__ import annotations

import argparse
import json
import math
import re
import sys
import unicodedata
import urllib.request
from collections import OrderedDict
from datetime import datetime
from pathlib import Path

try:
    from openpyxl import Workbook
    from openpyxl.styles import Alignment, Border, Font, PatternFill, Side
    from openpyxl.utils import get_column_letter, range_boundaries
    from openpyxl.worksheet.hyperlink import Hyperlink
except ImportError:  # pragma: no cover
    sys.exit("缺少依赖 openpyxl，请先执行：python3 -m pip install openpyxl")

ROOT = Path(__file__).resolve().parents[3]
DEFAULT_CONTRACT = ROOT / "server/docs/api-contract.md"
DEFAULT_OUT = ROOT / "docs/接口契约总表.xlsx"
DEFAULT_API_DOCS = "http://127.0.0.1:8080/v3/api-docs"

SHEET_HOME = "封面与说明"
SHEET_MODULES = "模块索引"
SHEET_INDEX = "接口总目录"
SHEET_DETAIL = "接口详情"
SHEET_IN = "入参明细"
SHEET_OUT = "出参明细"
SHEET_MODEL = "数据模型"

METHODS = ("get", "post", "put", "delete", "patch")
LOC_RANK = {"Path": 0, "Query": 1, "Header": 2, "Body": 3, "Cookie": 4}

COMMON_FIELD_DESC = {
    "records": "当前页数据",
    "total": "总条数",
    "page": "当前页码",
    "size": "每页条数",
    "pages": "总页数",
    "code": "业务状态码（200 成功）",
    "message": "提示文案",
    "data": "业务数据",
    "id": "主键 ID",
}

# 契约文档中「接口详情」标题（### / #### 均可）
ID_HEAD_RE = re.compile(r"^#{3,4}\s+([A-Z]+-\d+)\s+(.*)$")
MD_TABLE_SEP_RE = re.compile(r"^\s*\|[\s:|-]+\|\s*$")


class Link(str):
    """单元格文本 + 工作簿内部跳转位置（如 '接口详情'!A12）。"""

    def __new__(cls, text, location):
        obj = super().__new__(cls, text)
        obj.target = location
        return obj


# ---------------------------------------------------------------------------
# 文本 / Markdown 工具
# ---------------------------------------------------------------------------

def plain(s: str) -> str:
    """去掉 Markdown 粗体 / 行内代码标记，保留可读文本。"""
    s = str(s).replace("**", "").replace("__", "")
    s = s.replace("`", "")
    return s.strip()


def dwidth(s: str) -> int:
    """按中文字符 = 2、其它 = 1 估算显示宽度。"""
    w = 0
    for ch in str(s):
        w += 2 if unicodedata.east_asian_width(ch) in ("W", "F") else 1
    return w


def split_row(line: str) -> list[str]:
    s = line.strip()
    if s.startswith("|"):
        s = s[1:]
    if s.endswith("|"):
        s = s[:-1]
    return [c.strip() for c in re.split(r"(?<!\\)\|", s)]


def num_text(v) -> str:
    if isinstance(v, float) and v.is_integer():
        return str(int(v))
    return format(v, ".15g") if isinstance(v, float) else str(v)


def example_text(v) -> str:
    if v is None:
        return ""
    if isinstance(v, bool):
        return "true" if v else "false"
    if isinstance(v, (dict, list)):
        return json.dumps(v, ensure_ascii=False)
    return str(v)


def refname(sch) -> str:
    if isinstance(sch, dict) and isinstance(sch.get("$ref"), str):
        return sch["$ref"].split("/")[-1]
    return ""


def pretty_ref(name: str) -> str:
    """PageResultSalesOrderVO → PageResult<SalesOrderVO>。"""
    if name.startswith("PageResult") and len(name) > len("PageResult"):
        return "PageResult<" + name[len("PageResult"):] + ">"
    return name


# ---------------------------------------------------------------------------
# 1) 解析契约文档
# ---------------------------------------------------------------------------

def parse_tables(body: list[str]) -> list[dict]:
    """抽取块内所有 Markdown 表格，并记录表格上方最近一行说明（heading）。"""
    tables: list[dict] = []
    i = 0
    n = len(body)
    while i < n:
        line = body[i]
        if line.lstrip().startswith("|") and i + 1 < n and MD_TABLE_SEP_RE.match(body[i + 1]):
            header = split_row(line)
            rows: list[list[str]] = []
            j = i + 2
            while j < n and body[j].lstrip().startswith("|"):
                cells = split_row(body[j])
                if any(cells):
                    rows.append(cells)
                j += 1
            k = i - 1
            heading = ""
            while k >= 0:
                s = body[k].strip()
                if s and not s.startswith("|") and not s.startswith("```"):
                    heading = s
                    break
                k -= 1
            tables.append({"header": header, "rows": rows, "heading": heading, "start": i, "end": j})
            i = j
        else:
            i += 1
    return tables


def find_col(header: list[str], *names: str) -> int:
    for idx, h in enumerate(header):
        hh = plain(h).strip()
        for nm in names:
            if hh == nm or hh.startswith(nm):
                return idx
    return -1


def classify_table(header: list[str], heading: str) -> str:
    h = [plain(x).strip() for x in header]
    if any(x.lower() == "code" for x in h) and any("message" in x.lower() for x in h):
        return "err"
    if "字段" in h and "类型" in h:
        hd = plain(heading)
        if "出参" in hd or "返回" in hd:
            return "out"
        if "入参" in hd or "请求" in hd:
            return "in"
        if "必填" in h:
            return "in"
        return "field"
    return "other"


def build_rules(body: list[str], tables: list[dict]) -> str:
    """业务规则 / 说明：块内除字段表、错误码表、代码块与元信息行之外的可读文字。

    「其它表」（字典键、角色 / 可见范围、审批人映射等）按「表头：值 ｜ 表头：值」转成文字保留。
    """
    skip: set[int] = set()
    other_at: dict[int, dict] = {}
    for t in tables:
        cls = classify_table([plain(x).strip() for x in t["header"]], t["heading"])
        if cls == "other":
            other_at[t["start"]] = t
        else:
            skip.update(range(t["start"], t["end"]))
        skip.update(range(t["start"], t["end"]))

    parts: list[str | None] = []
    in_code = False
    for idx, line in enumerate(body):
        s = line.strip()
        if s.startswith("```"):
            in_code = not in_code
            continue
        if in_code:
            continue
        # 其它表：在原位转成「表头：值 ｜ 表头：值」文字行
        t = other_at.get(idx)
        if t is not None:
            hdr = [plain(h).strip() for h in t["header"]]
            for r in t["rows"]:
                cells = [plain(x).strip() for x in r]
                segs = []
                for hi, hv in enumerate(hdr):
                    if hi < len(cells) and cells[hi] and cells[hi] not in ("—", "-"):
                        segs.append(f"{hv}：{cells[hi]}" if hv else cells[hi])
                if segs:
                    parts.append("· " + " ｜ ".join(segs))
            continue
        if idx in skip:
            continue
        if not s:
            parts.append(None)
            continue
        s2 = plain(s)
        if re.match(r"^#{1,6}\s", s2):
            continue
        # 元信息行：`GET /api/xxx` · 权限 · Controller —— 目录里已有
        if re.match(r"^[A-Z]+ /\S+", s2):
            continue
        # 错误码单独一列展示
        if s2.startswith("错误码"):
            continue
        parts.append(s2)
    out: list[str] = []
    for p in parts:
        if p is None:
            if out and out[-1] != "":
                out.append("")
        else:
            out.append(p)
    while out and out[-1] == "":
        out.pop()
    return "\n".join(out).strip()


def parse_doc_block(body: list[str]) -> dict:
    tables = parse_tables(body)
    fields: dict[str, dict] = {}
    out_fields: list[dict] = []
    in_fields: list[dict] = []
    err_rows: list[str] = []
    err_inline: list[str] = []
    controller = ""

    m = re.search(r"`([A-Za-z]\w*Controller#\w+)`", "\n".join(body))
    if m:
        controller = m.group(1)

    for t in tables:
        header = [plain(x).strip() for x in t["header"]]
        cls = classify_table(header, t["heading"])
        if cls == "err":
            ci = find_col(header, "code")
            mi = find_col(header, "message")
            si = find_col(header, "场景", "说明")
            for r in t["rows"]:
                code = plain(r[ci]) if 0 <= ci < len(r) else ""
                msg = plain(r[mi]) if 0 <= mi < len(r) else ""
                scene = plain(r[si]) if 0 <= si < len(r) else ""
                if not code and not msg:
                    continue
                line = code
                if msg:
                    line = f"{line} ｜ {msg}" if line else msg
                if scene and scene not in ("—", "-"):
                    line = f"{line} ｜ {scene}" if line else scene
                err_rows.append(line)
        elif cls in ("in", "out", "field"):
            fi = find_col(header, "字段")
            if fi < 0:
                fi = 0
            ti = find_col(header, "类型")
            ri = find_col(header, "必填")
            di = find_col(header, "默认")
            ci2 = find_col(header, "约束")
            si2 = find_col(header, "说明")
            doc_list = out_fields if cls == "out" else in_fields if cls == "in" else None
            seen_doc: set[str] = set()
            for r in t["rows"]:
                if fi >= len(r):
                    continue
                name = plain(r[fi]).strip()
                if not name or name in ("—", "-"):
                    continue
                if doc_list is not None and name not in seen_doc:
                    seen_doc.add(name)
                    doc_list.append({
                        "name": name,
                        "type": (plain(r[ti]) if 0 <= ti < len(r) else "").strip(),
                        "desc": (plain(r[si2]) if 0 <= si2 < len(r) else "").strip(),
                    })
                info = fields.setdefault(name, {"req": "", "default": "", "cons": "", "desc": ""})
                if 0 <= ri < len(r):
                    info["req"] = info["req"] or plain(r[ri])
                if 0 <= di < len(r):
                    v = plain(r[di])
                    info["default"] = info["default"] or ("" if v in ("—", "-") else v)
                if 0 <= ci2 < len(r):
                    v = plain(r[ci2])
                    info["cons"] = info["cons"] or ("" if v in ("—", "-") else v)
                if 0 <= si2 < len(r):
                    info["desc"] = info["desc"] or plain(r[si2])

    in_code = False
    for line in body:
        s = line.strip()
        if s.startswith("```"):
            in_code = not in_code
            continue
        if in_code or s.startswith("|"):
            continue
        s2 = plain(s)
        if s2.startswith("错误码"):
            rest = s2[len("错误码"):].lstrip("：: ").strip()
            if rest:
                err_inline.append(rest)

    errors = err_rows + err_inline
    return {
        "fields": fields,
        "out_fields": out_fields,
        "in_fields": in_fields,
        "errors": errors,
        "rules": build_rules(body, tables),
        "controller": controller,
    }


def parse_contract(path: Path) -> dict:
    text = path.read_text(encoding="utf-8")
    lines = text.split("\n")
    mv = re.search(r"文档版本：\s*\*\*(v[\d.]+)\*\*", text)
    mu = re.search(r"最后更新：\s*(\d{4}-\d{2}-\d{2})", text)

    # 接口总览表
    s = next((i for i, l in enumerate(lines) if l.startswith("## 2. 接口总览")), -1)
    if s < 0:
        raise SystemExit("契约文档缺少「## 2. 接口总览」章节")
    e = next((i for i, l in enumerate(lines) if i > s and l.startswith("## 3.")), len(lines))
    overview: list[dict] = []
    for line in lines[s:e]:
        if re.match(r"^\|\s*[A-Z]+-\d+\s*\|", line):
            c = split_row(line)
            if len(c) < 8:
                continue
            overview.append({
                "id": c[0],
                "module": c[1],
                "method": c[2].upper(),
                "path": c[3].strip("`").strip(),
                "name": c[4],
                "permission": c[5],
                "in_overview": plain(c[6]) or "—",
                "out_overview": plain(c[7]) or "—",
            })

    # 逐个接口详情块
    docs: dict[str, dict] = {}
    for i, line in enumerate(lines):
        m = ID_HEAD_RE.match(line)
        if not m:
            continue
        iid = m.group(1)
        j = i + 1
        while j < len(lines) and not re.match(r"^#{2,4}\s+", lines[j]):
            j += 1
        docs[iid] = parse_doc_block(lines[i + 1:j])

    return {
        "version": mv.group(1) if mv else "?",
        "updated": mu.group(1) if mu else "",
        "overview": overview,
        "docs": docs,
    }


# ---------------------------------------------------------------------------
# 2) OpenAPI：类型 / 约束 / 字段展开
# ---------------------------------------------------------------------------

def type_text(sch, schemas: dict) -> str:
    if not isinstance(sch, dict) or not sch:
        return "Object"
    ref = refname(sch)
    if ref:
        return pretty_ref(ref)
    t = sch.get("type")
    if t == "array":
        return f"List<{type_text(sch.get('items') or {}, schemas)}>"
    if t == "object":
        ap = sch.get("additionalProperties")
        if ap is None:
            return "Object"
        if ap == {} or ap is True:
            return "Map<String, Object>"
        if isinstance(ap, dict):
            return f"Map<String, {type_text(ap, schemas)}>"
        return "Map<String, Object>"
    if t == "integer":
        return "Long" if sch.get("format") == "int64" else "Integer"
    if t == "number":
        fmt = sch.get("format")
        if fmt in ("double", "float"):
            return "Double"
        return "BigDecimal"
    if t == "string":
        fmt = sch.get("format")
        return {
            "date-time": "LocalDateTime",
            "date": "LocalDate",
            "time": "LocalTime",
            "binary": "File",
        }.get(fmt, "String")
    if t == "boolean":
        return "Boolean"
    return "Object"


def oa_constraint(prop) -> str:
    if not isinstance(prop, dict):
        return ""
    parts: list[str] = []
    if isinstance(prop.get("minimum"), (int, float)) and not isinstance(prop.get("minimum"), bool):
        parts.append("≥ " + num_text(prop["minimum"]))
    if isinstance(prop.get("maximum"), (int, float)) and not isinstance(prop.get("maximum"), bool):
        parts.append("≤ " + num_text(prop["maximum"]))
    if prop.get("minLength"):
        parts.append(f"长度 ≥ {num_text(prop['minLength'])}")
    if prop.get("maxLength"):
        parts.append(f"长度 ≤ {num_text(prop['maxLength'])}")
    if prop.get("pattern"):
        parts.append(f"格式 {prop['pattern']}")
    if prop.get("enum"):
        parts.append("可选值 " + " / ".join(str(x) for x in prop["enum"]))
    return "；".join(parts)


def doc_field(doc: dict, path: str, name: str) -> dict:
    f = doc.get("fields") or {}
    return f.get(path) or f.get(name) or {}


def make_input_row(prop, loc: str, name: str, path: str, required: bool,
                   model: str, doc: dict, schemas: dict, conflicts: list[str]) -> dict:
    d = doc_field(doc, path, name)
    desc = (((prop or {}).get("description") or "").strip()
            or d.get("desc", "") or COMMON_FIELD_DESC.get(name, ""))
    cons = oa_constraint(prop) or d.get("cons", "")
    dreq = d.get("req", "")
    if dreq == "是" and not required:
        conflicts.append(f"{path}（契约：必填；OpenAPI：选填）")
    elif dreq == "否" and required:
        conflicts.append(f"{path}（契约：选填；OpenAPI：必填）")
    return {
        "loc": loc,
        "name": name,
        "path": path,
        "type": type_text(prop, schemas),
        "required": bool(required),
        "constraint": cons,
        "default": d.get("default", ""),
        "desc": desc,
        "example": example_text((prop or {}).get("example")),
        "model": model,
    }


def build_inputs(op: dict, schemas: dict, doc: dict, conflicts: list[str]) -> tuple[list[dict], str]:
    rows: list[dict] = []
    kinds: list[tuple[int, str]] = []
    standalone: "OrderedDict[str, list[str]]" = OrderedDict()

    def walk_object(obj: dict, prefix: str, loc: str, model: str, seen: set[str]) -> None:
        req = set(obj.get("required") or [])
        for fn, fv in (obj.get("properties") or {}).items():
            path = prefix + fn
            rows.append(make_input_row(fv, loc, fn, path, fn in req, model, doc, schemas, conflicts))
            if not isinstance(fv, dict):
                continue
            ref = refname(fv)
            if ref and ref in schemas and ref not in seen:
                target = schemas[ref]
                if target.get("properties"):
                    seen.add(ref)
                    walk_object(target, path + ".", loc, ref, seen)
                    seen.discard(ref)
                continue
            tp = fv.get("type")
            if tp == "array":
                items = fv.get("items") or {}
                iref = refname(items)
                if iref and iref in schemas and iref not in seen:
                    target = schemas[iref]
                    if target.get("properties"):
                        seen.add(iref)
                        walk_object(target, path + "[]." , loc, iref, seen)
                        seen.discard(iref)
                elif isinstance(items, dict) and items.get("properties"):
                    walk_object(items, path + "[].", loc, model, seen)
            elif tp == "object" and (fv.get("properties") or {}):
                walk_object(fv, path + ".", loc, model, seen)

    # 1) query / path / header 参数
    for p in op.get("parameters") or []:
        sch = p.get("schema") or {}
        ref = refname(sch)
        raw_in = str(p.get("in", "query")).lower()
        loc = {"query": "Query", "path": "Path", "header": "Header", "cookie": "Cookie"}.get(raw_in, raw_in.title())
        if ref and ref in schemas:
            kinds.append((LOC_RANK.get(loc, 9), f"{loc} · {ref}"))
            walk_object(schemas[ref], "", loc, ref, {ref})
        else:
            nm = p.get("name", "")
            standalone.setdefault(loc, []).append(nm)
            rows.append(make_input_row(sch, loc, nm, nm, bool(p.get("required")), "—", doc, schemas, conflicts))

    for loc, names in standalone.items():
        kinds.append((LOC_RANK.get(loc, 9), f"{loc} · " + " / ".join(names)))

    # 2) requestBody
    rb = op.get("requestBody") or {}
    content = rb.get("content") or {}
    if content:
        media = "application/json" if "application/json" in content else next(iter(content))
        sch = (content[media] or {}).get("schema") or {}
        ref = refname(sch)
        if ref and ref in schemas:
            suffix = "" if media == "application/json" else f"（{media}）"
            kinds.append((LOC_RANK["Body"], f"Body · {ref}{suffix}"))
            walk_object(schemas[ref], "", "Body", ref, {ref})
        elif isinstance(sch, dict) and sch.get("properties"):
            names = list(sch["properties"].keys())
            kinds.append((LOC_RANK["Body"], "Body · " + " / ".join(names) + f"（{media}）"))
            walk_object(sch, "", "Body", media, set())
        elif isinstance(sch, dict) and sch.get("type") == "array":
            items = sch.get("items") or {}
            t = f"List<{type_text(items, schemas)}>"
            kinds.append((LOC_RANK["Body"], f"Body · {t}（{media}）"))
            iref = refname(items)
            if iref and iref in schemas:
                walk_object(schemas[iref], "[]." , "Body", iref, {iref})
        else:
            kinds.append((LOC_RANK["Body"], f"Body（{media}）"))

    kinds.sort(key=lambda x: x[0])
    summary = "\n".join(t for _, t in kinds)
    return rows, summary


def build_outputs(op: dict, schemas: dict, doc: dict) -> tuple[list[dict], str, str]:
    """返回 (展开后的出参字段行, 响应 Schema 名, data 类型)。"""
    resp = (((op.get("responses") or {}).get("200") or {}).get("content") or {}).get("*/*") or {}
    res_name = refname(resp.get("schema")) or ""
    result_schema = schemas.get(res_name) or {}
    data = (result_schema.get("properties") or {}).get("data")
    if not data or data == {}:
        return [], res_name, "—"

    rows: list[dict] = []

    def add_node(path: str, typ: str, depth: int, desc: str, ex, model: str) -> None:
        leaf = path.split(".")[-1].replace("[]", "")
        d = doc_field(doc, path, leaf)
        text = (desc or "").strip() or d.get("desc", "") or COMMON_FIELD_DESC.get(leaf, "")
        rows.append({
            "path": path,
            "name": leaf,
            "type": typ,
            "desc": text,
            "example": ex,
            "depth": depth,
            "model": model,
        })

    def emit(sch, path: str, depth: int, stack: list[str]) -> None:
        if not isinstance(sch, dict):
            add_node(path, "Object", depth, "", "", res_name)
            return
        desc = (sch.get("description") or "").strip()
        ex = example_text(sch.get("example"))

        ref = refname(sch)
        if ref:
            target = schemas.get(ref) or {}
            tdesc = desc or (target.get("description") or "").strip()
            add_node(path, pretty_ref(ref), depth, tdesc, ex, res_name)
            props = target.get("properties") or {}
            if props and ref not in stack:
                stack.append(ref)
                for fn, fv in props.items():
                    emit(fv, path + "." + fn, depth + 1, stack)
                stack.pop()
            return

        tp = sch.get("type")
        if tp == "array":
            items = sch.get("items") or {}
            iref = refname(items)
            itarget = schemas.get(iref) if iref else items
            item_obj = bool(iref) or (isinstance(items, dict) and items.get("type") == "object")
            if item_obj:
                p2 = path + "[]"
                idesc = desc or ((itarget.get("description") or "") if isinstance(itarget, dict) else "")
                add_node(p2, "List<" + type_text(items, schemas) + ">", depth, idesc, ex, res_name)
                if isinstance(itarget, dict):
                    iprops = itarget.get("properties") or {}
                    if iprops and (not iref or iref not in stack):
                        if iref:
                            stack.append(iref)
                        for fn, fv in iprops.items():
                            emit(fv, p2 + "." + fn, depth + 1, stack)
                        if iref:
                            stack.pop()
            else:
                add_node(path, "List<" + type_text(items, schemas) + ">", depth, desc, ex, res_name)
            return

        if tp == "object":
            add_node(path, type_text(sch, schemas), depth, desc, ex, res_name)
            for fn, fv in (sch.get("properties") or {}).items():
                emit(fv, path + "." + fn, depth + 1, stack)
            return

        add_node(path, type_text(sch, schemas), depth, desc, ex, res_name)

    emit(data, "data", 0, [])

    # Map 型出参：OpenAPI 里没有键结构，若契约文档的「出参」字段表列了键名，补成 data.<key> 行
    if (len(rows) == 1 and rows[0]["path"] == "data"
            and rows[0]["type"].startswith("Map<") and doc.get("out_fields")):
        names = {r["name"] for r in rows}
        for f in doc["out_fields"]:
            fn = f.get("name") or ""
            if not fn or fn in names:
                continue
            names.add(fn)
            rows.append({
                "path": f"data.{fn}",
                "name": fn,
                "type": f.get("type") or "Object",
                "desc": f.get("desc") or "",
                "example": "",
                "depth": 1,
                "model": res_name,
            })

    top_type = rows[0]["type"] if rows else "—"
    return rows, res_name, top_type


# ---------------------------------------------------------------------------
# 3) 组装接口清单
# ---------------------------------------------------------------------------

def build_interfaces(contract: dict, oa: dict) -> tuple[list[dict], dict]:
    schemas = (oa.get("components") or {}).get("schemas") or {}
    ops: dict[tuple[str, str], dict] = {}
    for path, item in (oa.get("paths") or {}).items():
        for m, op in item.items():
            if m.lower() in METHODS:
                ops[(m.upper(), path)] = op
    tag_desc = {t.get("name"): t.get("description", "") for t in (oa.get("tags") or [])}

    interfaces: list[dict] = []
    missing_oa: list[str] = []
    conflicts: list[str] = []

    for row in contract["overview"]:
        key = (row["method"], row["path"])
        op = ops.get(key)
        doc = contract["docs"].get(row["id"]) or {"fields": {}, "out_fields": [], "errors": [], "rules": "", "controller": ""}
        if op is None:
            missing_oa.append(row["id"])
            inputs, in_summary, outputs, res_model = [], "", [], ""
            openapi_desc, openapi_summary, tag = "", "", ""
        else:
            inputs, in_summary = build_inputs(op, schemas, doc, conflicts)
            outputs, res_model, _ = build_outputs(op, schemas, doc)
            openapi_desc = (op.get("description") or "").strip()
            openapi_summary = (op.get("summary") or "").strip()
            tag = (op.get("tags") or [""])[0]

        interfaces.append({
            **row,
            "tag": tag,
            "tag_desc": tag_desc.get(tag, ""),
            "openapi_desc": openapi_desc,
            "openapi_summary": openapi_summary,
            "controller": doc.get("controller", ""),
            "inputs": inputs,
            "in_summary": in_summary,
            "outputs": outputs,
            "res_model": res_model,
            "errors_text": "\n".join(doc.get("errors") or []),
            "rules": doc.get("rules", ""),
        })

    real_models = [n for n in schemas if not n.startswith("Result") and not n.startswith("PageResult")]
    docs = contract["docs"]
    stats = {
        "interfaces": len(interfaces),
        "modules": len(OrderedDict((i["module"], 1) for i in interfaces)),
        "tags": len({i["tag"] for i in interfaces if i["tag"]}),
        "schemas": len(schemas),
        "real_models": len(real_models),
        "in_rows": sum(len(i["inputs"]) for i in interfaces),
        "out_rows": sum(len(i["outputs"]) for i in interfaces),
        "errors": sum(len(d.get("errors") or []) for d in docs.values()),
        "interfaces_with_errors": sum(1 for i in interfaces if i["errors_text"]),
        "interfaces_with_rules": sum(1 for i in interfaces if i["rules"]),
        "interfaces_with_desc": sum(1 for i in interfaces if i["openapi_desc"]),
        "conflicts": conflicts,
        "missing_oa": missing_oa,
        "version": contract["version"],
        "updated": contract["updated"],
        "schemas_raw": schemas,
        "real_models_list": real_models,
    }
    return interfaces, stats


# ---------------------------------------------------------------------------
# 4) Excel 样式与通用写入
# ---------------------------------------------------------------------------

FONT = "微软雅黑"
NAVY = "1F3864"
NAVY_LIGHT = "2F5597"
INK = "1F2937"
MUTED = "5B6B82"
BORDER_CLR = "D9E1EA"
ZEBRA = "F6F8FB"
KPI_BG = "EEF3FA"
LINK_CLR = "1D5FBF"

THIN = Side(style="thin", color=BORDER_CLR)
BORDER = Border(left=THIN, right=THIN, top=THIN, bottom=THIN)
HEADER_FILL = PatternFill("solid", fgColor=NAVY)
HEADER_FONT = Font(name=FONT, size=10.5, bold=True, color="FFFFFF")
BODY_FONT = Font(name=FONT, size=10, color=INK)
ZEBRA_FILL = PatternFill("solid", fgColor=ZEBRA)
LINK_FONT = Font(name=FONT, size=10, color=LINK_CLR, underline="single")
BOLD_FONT = Font(name=FONT, size=10, bold=True, color=INK)

METHOD_STYLE = {
    "GET": ("1D4ED8", "E8F0FE"),
    "POST": ("15803D", "E7F6EC"),
    "PUT": ("B45309", "FDF1E3"),
    "DELETE": ("B91C1C", "FDECEC"),
    "PATCH": ("6D28D9", "F1EBFD"),
}

ALIGN_WRAP = Alignment(wrap_text=True, vertical="top", horizontal="left")
ALIGN_CENTER = Alignment(wrap_text=True, vertical="center", horizontal="center")
ALIGN_LEFT = Alignment(vertical="center", horizontal="left")
ALIGN_RIGHT = Alignment(vertical="center", horizontal="right")
ALIGN_HEADER = Alignment(wrap_text=True, vertical="center", horizontal="center")


def est_lines(text, width: float) -> int:
    if text is None:
        return 1
    s = str(text)
    if not s:
        return 1
    cap = max(6.0, width * 1.02 - 1.2)
    total = 0
    for para in s.split("\n"):
        total += max(1, math.ceil(dwidth(para) / cap))
    return total


def fit_height(values: list, widths: list[float], wrap_cols, line_h: float = 13.2) -> float:
    lines = 1
    for ci in wrap_cols:
        if ci < len(values):
            lines = max(lines, est_lines(values[ci], widths[ci]))
    return min(409.0, max(20.0, lines * line_h + 5))


def render_table(ws, headers: list[str], rows: list[list], widths: list[float], *,
                 wrap_cols=(), center_cols=(), shrink_cols=(), method_col: int | None = None,
                 fixed_height: float | None = None, freeze: str | None = None,
                 autofilter: bool = True, total_row: list | None = None,
                 tab_color: str | None = None, print_landscape: bool = True) -> None:
    """写一张带表头、筛选、冻结、边框、斑马纹与行高估算的数据表（表头在第 1 行）。"""
    ncol = len(headers)
    if tab_color:
        ws.sheet_properties.tabColor = tab_color
    ws.sheet_view.showGridLines = False
    if print_landscape:
        ws.page_setup.orientation = "landscape"
        ws.sheet_properties.pageSetUpPr.fitToPage = True
        ws.page_setup.fitToWidth = 1
        ws.page_setup.fitToHeight = 0
        ws.print_title_rows = "1:1"

    for ci, w in enumerate(widths):
        ws.column_dimensions[get_column_letter(ci + 1)].width = w

    # 表头
    for ci, h in enumerate(headers):
        c = ws.cell(row=1, column=ci + 1, value=h)
        c.font = HEADER_FONT
        c.fill = HEADER_FILL
        c.alignment = ALIGN_HEADER
        c.border = BORDER
    ws.row_dimensions[1].height = 30
    if freeze:
        ws.freeze_panes = freeze

    wrap_set = set(wrap_cols)
    center_set = set(center_cols)
    shrink_set = set(shrink_cols)
    align_shrink = Alignment(vertical="center", horizontal="left", shrink_to_fit=True)

    for ri, row in enumerate(rows, start=2):
        zebra = (ri % 2 == 0)
        vals = [("" if v is None else v) for v in row]
        for ci in range(ncol):
            v = vals[ci] if ci < len(vals) else ""
            c = ws.cell(row=ri, column=ci + 1)
            if isinstance(v, Link):
                c.value = str(v)
                c.hyperlink = Hyperlink(ref=c.coordinate, location=v.target, display=str(v))
                c.font = LINK_FONT
                c.alignment = ALIGN_CENTER if ci in center_set else ALIGN_LEFT
            elif isinstance(v, (int, float)) and not isinstance(v, bool):
                c.value = v
                c.font = BODY_FONT
                c.alignment = ALIGN_RIGHT if ci not in center_set else ALIGN_CENTER
            else:
                text = str(v)
                if len(text) > 32000:
                    text = text[:32000] + "…"
                c.value = text
                c.font = BODY_FONT
                if ci in center_set:
                    c.alignment = ALIGN_CENTER
                elif ci in wrap_set:
                    c.alignment = ALIGN_WRAP
                elif ci in shrink_set:
                    c.alignment = align_shrink
                else:
                    c.alignment = ALIGN_LEFT
            if zebra and not isinstance(v, Link):
                c.fill = ZEBRA_FILL
            c.border = BORDER
            if method_col is not None and ci == method_col:
                mv = str(v).upper()
                if mv in METHOD_STYLE:
                    fg, bg = METHOD_STYLE[mv]
                    c.font = Font(name=FONT, size=9.5, bold=True, color=fg)
                    c.fill = PatternFill("solid", fgColor=bg)
                    c.alignment = Alignment(horizontal="center", vertical="center")
        if fixed_height is not None:
            ws.row_dimensions[ri].height = fixed_height
        else:
            ws.row_dimensions[ri].height = fit_height([str(x) if x is not None else "" for x in vals], widths, wrap_set)

    last_data_row = 1 + len(rows)
    if total_row is not None:
        tr = last_data_row + 1
        for ci in range(ncol):
            v = total_row[ci] if ci < len(total_row) else ""
            c = ws.cell(row=tr, column=ci + 1, value=v)
            c.font = Font(name=FONT, size=10, bold=True, color=NAVY)
            c.fill = PatternFill("solid", fgColor="DCE6F2")
            c.alignment = ALIGN_CENTER if ci in center_set else ALIGN_LEFT
            c.border = BORDER
        ws.row_dimensions[tr].height = 24
        last_data_row = tr

    if autofilter and rows:
        ws.auto_filter.ref = f"A1:{get_column_letter(ncol)}{1 + len(rows)}"


# ---------------------------------------------------------------------------
# 5) 各工作表
# ---------------------------------------------------------------------------

def style_range(ws, rng: str, *, fill=None, font=None, align=None, border=None) -> None:
    minc, minr, maxc, maxr = range_boundaries(rng)
    for r in range(minr, maxr + 1):
        for c in range(minc, maxc + 1):
            cell = ws.cell(row=r, column=c)
            if fill is not None:
                cell.fill = fill
            if font is not None:
                cell.font = font
            if align is not None:
                cell.alignment = align
            if border is not None:
                cell.border = border


def build_home_sheet(wb: Workbook, interfaces: list[dict], stats: dict, generated_at: str,
                     api_url: str, oa_info: dict) -> None:
    ws = wb.active
    ws.title = SHEET_HOME
    ws.sheet_properties.tabColor = NAVY
    ws.sheet_view.showGridLines = False
    ws.page_setup.orientation = "portrait"
    ws.sheet_properties.pageSetUpPr.fitToPage = True
    ws.page_setup.fitToWidth = 1
    ws.page_setup.fitToHeight = 0

    col_widths = {"A": 3, "B": 21, "C": 18, "D": 18, "E": 18, "F": 18, "G": 18, "H": 24}
    for col, w in col_widths.items():
        ws.column_dimensions[col].width = w

    def merged(rng: str, value=None, *, fill=None, font=None, align=None, height=None, border=None):
        ws.merge_cells(rng)
        first = ws[rng.split(":")[0]]
        if value is not None:
            first.value = value
        style_range(ws, rng, fill=fill, font=font, align=align, border=border)
        if height:
            minr = int(re.search(r"\d+", rng.split(":")[0]).group())
            ws.row_dimensions[minr].height = height
        return first

    # ---- 标题横幅 ----
    merged("B2:H2", "Figure-ERP 接口契约总表",
           fill=PatternFill("solid", fgColor=NAVY),
           font=Font(name=FONT, size=22, bold=True, color="FFFFFF"),
           align=Alignment(vertical="center", horizontal="left", indent=1), height=42)
    merged("B3:H3", "手办管家后台 · REST API 总目录 · 字段级入参 / 出参明细",
           fill=PatternFill("solid", fgColor=NAVY),
           font=Font(name=FONT, size=11.5, color="D9E2F3"),
           align=Alignment(vertical="center", horizontal="left", indent=1), height=24)
    api_short = "后端 OpenAPI /v3/api-docs" if api_url.startswith("http") else Path(api_url).name
    info = (f"契约版本 {stats['version']}　｜　契约最后更新 {stats['updated']}　｜　生成于 {generated_at}　｜　"
            f"数据源：server/docs/api-contract.md + {api_short}")
    merged("B4:H4", info,
           fill=PatternFill("solid", fgColor=NAVY_LIGHT),
           font=Font(name=FONT, size=9.5, color="D9E2F3"),
           align=Alignment(vertical="center", horizontal="left", indent=1), height=22)
    ws.row_dimensions[5].height = 6

    # ---- KPI 卡片 ----
    kpis = [
        ("B", "C", str(stats["interfaces"]), "后端接口"),
        ("D", "E", str(stats["modules"]), "业务模块"),
        ("F", "H", str(stats["real_models"]), "数据模型（不含 Result 包装）"),
        ("B", "C", str(stats["in_rows"]), "入参字段明细行"),
        ("D", "E", str(stats["out_rows"]), "出参字段明细行"),
        ("F", "H", str(stats["errors"]), "错误码条目"),
    ]
    for i, (c1, c2, num, label) in enumerate(kpis):
        r = 7 if i < 3 else 10
        rng_num = f"{c1}{r}:{c2}{r}"
        rng_lab = f"{c1}{r + 1}:{c2}{r + 1}"
        merged(rng_num, num,
               fill=PatternFill("solid", fgColor=KPI_BG),
               font=Font(name=FONT, size=20, bold=True, color=NAVY),
               align=Alignment(horizontal="center", vertical="center"), height=34,
               border=Border(left=THIN, right=THIN, top=THIN, bottom=Side(style=None)))
        merged(rng_lab, label,
               fill=PatternFill("solid", fgColor=KPI_BG),
               font=Font(name=FONT, size=9, color=MUTED),
               align=Alignment(horizontal="center", vertical="center"), height=18,
               border=Border(left=THIN, right=THIN, top=Side(style=None), bottom=THIN))
    ws.row_dimensions[12].height = 8

    # ---- 工作表导航 ----
    merged("B13:H13", "工作表导航",
           font=Font(name=FONT, size=12.5, bold=True, color=NAVY),
           align=Alignment(vertical="center", horizontal="left"), height=26,
           border=Border(bottom=Side(style="medium", color=NAVY)))
    navs = [
        (SHEET_MODULES, "27 个业务模块的用途、接口数与接口清单（按业务归类）", f"{stats['modules']} 行",
         "按业务 / 页面找接口：点「查看 →」跳总目录里该模块第一行"),
        (SHEET_INDEX, "全部接口一览：编号 / 模块 / 名称 / 方法 / 路径 / 权限 / 入参概要 / 出参类型", f"{stats['interfaces']} 行",
         "主目录：支持按模块、方法、接口编号、名称筛选；点「查看 →」进接口详情"),
        (SHEET_DETAIL, "每个接口一行：说明、业务规则、错误码、入参 / 出参字段明细文本", f"{stats['interfaces']} 行",
         "完整读一个接口；字段数可直接点进《入参明细》/《出参明细》对应位置"),
        (SHEET_IN, "每个入参字段一行：位置 / 路径 / 类型 / 必填 / 约束 / 默认值 / 说明 / 示例", f"{stats['in_rows']} 行",
         "逐字段核对传什么：按接口编号筛选，或按位置（Path / Query / Body）筛选"),
        (SHEET_OUT, "每个出参字段一行（嵌套与数组已展开）：JSON 路径 / 类型 / 说明 / 示例 / 层级", f"{stats['out_rows']} 行",
         "逐字段核对返回什么：按接口编号筛选；层级 0 是 data 本体"),
        (SHEET_MODEL, "DTO / VO / Query 模型的全部字段（已剔除 Result / PageResult 包装）", f"{stats['real_models']} 个模型",
         "查某个模型（如 SalesOrderVO）有哪些字段：在「模型名」列筛选"),
    ]
    # 表头：B 工作表 ｜ C:D 里面有什么 ｜ E 规模 ｜ F:G 什么时候看 / 怎么用 ｜ H 打开
    hr = 14
    for col, h in {"B": "工作表", "C": "里面有什么", "E": "规模",
                   "F": "什么时候看 / 怎么用", "H": "打开"}.items():
        c = ws[f"{col}{hr}"]
        c.value = h
        c.font = HEADER_FONT
        c.fill = HEADER_FILL
        c.alignment = ALIGN_HEADER
        c.border = BORDER
    ws.merge_cells(f"C{hr}:D{hr}")
    ws.merge_cells(f"F{hr}:G{hr}")
    style_range(ws, f"C{hr}:D{hr}", fill=HEADER_FILL, border=BORDER, align=ALIGN_HEADER)
    style_range(ws, f"F{hr}:G{hr}", fill=HEADER_FILL, border=BORDER, align=ALIGN_HEADER)
    ws.row_dimensions[hr].height = 24

    for i, (name, what, size, how) in enumerate(navs):
        r = hr + 1 + i
        ws.cell(row=r, column=2, value=name).font = BOLD_FONT
        ws.cell(row=r, column=3, value=what).font = BODY_FONT
        ws.cell(row=r, column=5, value=size).font = BODY_FONT
        ws.cell(row=r, column=6, value=how).font = BODY_FONT
        link = ws.cell(row=r, column=8, value="打开 →")
        link.hyperlink = Hyperlink(ref=link.coordinate, location=f"'{name}'!A1", display="打开 →")
        link.font = LINK_FONT
        link.alignment = ALIGN_CENTER
        for col in range(2, 9):
            cc = ws.cell(row=r, column=col)
            cc.border = BORDER
            if col in (2, 3, 4, 6, 7):
                cc.alignment = Alignment(wrap_text=True, vertical="center", horizontal="left")
            elif col == 5:
                cc.alignment = Alignment(vertical="center", horizontal="center")
        ws.merge_cells(start_row=r, start_column=3, end_row=r, end_column=4)
        ws.merge_cells(start_row=r, start_column=6, end_row=r, end_column=7)
        ws.row_dimensions[r].height = max(26, fit_height([what, how], [36, 36], {0, 1}))

    r_cursor = hr + len(navs) + 2

    # ---- 怎么查 ----
    merged(f"B{r_cursor}:H{r_cursor}", "怎么查（推荐路径）",
           font=Font(name=FONT, size=12.5, bold=True, color=NAVY),
           align=Alignment(vertical="center", horizontal="left"), height=26,
           border=Border(bottom=Side(style="medium", color=NAVY)))
    tips = [
        "① 按业务找：先看《模块索引》→ 在「模块」里找业务 → 点该行「查看 →」，直接落到《接口总目录》该模块的第一行。",
        "② 按编号找：拿到编号（如 CPN-07 核销优惠券）→ 在《接口总目录》用「接口编号」列筛选 → 点「查看 →」进入《接口详情》。",
        "③ 核对字段：在《接口详情》点「入参字段 / 出参字段」的数字，跳到《入参明细》/《出参明细》对应接口的第一行；明细表支持按接口编号、位置、是否必填筛选。",
        "④ 看模型：想查某个 VO / DTO 的全部字段 → 到《数据模型》用「模型名」筛选（如 CouponIssueVO）；或直接看《出参明细》里已展开的路径。",
    ]
    rr = r_cursor + 1
    for t in tips:
        merged(f"B{rr}:H{rr}", t, font=Font(name=FONT, size=10, color=INK),
               align=Alignment(wrap_text=True, vertical="center", horizontal="left"))
        ws.row_dimensions[rr].height = max(22, fit_height([t], [135], {0}))
        rr += 1
    rr += 1

    # ---- 图例 ----
    merged(f"B{rr}:H{rr}", "图例与读表约定",
           font=Font(name=FONT, size=12.5, bold=True, color=NAVY),
           align=Alignment(vertical="center", horizontal="left"), height=26,
           border=Border(bottom=Side(style="medium", color=NAVY)))
    rr += 1
    method_legend = [
        ("GET", "查询 / 读取，不改变数据（所有列表、详情、统计、字典）"),
        ("POST", "新建 / 提交 / 动作（登录、建单、提交审批、上传等）"),
        ("PUT", "修改 / 状态流转 / 审批 / 核销 / 作废"),
        ("DELETE", "删除（业务表均为逻辑删除 deleted=1，仍可取回数据）"),
    ]
    for mth, desc in method_legend:
        fg, bg = METHOD_STYLE[mth]
        c = ws.cell(row=rr, column=2, value=mth)
        c.font = Font(name=FONT, size=9.5, bold=True, color=fg)
        c.fill = PatternFill("solid", fgColor=bg)
        c.alignment = Alignment(horizontal="center", vertical="center")
        c.border = BORDER
        merged(f"C{rr}:H{rr}", desc, font=Font(name=FONT, size=10, color=INK),
               align=Alignment(vertical="center", horizontal="left"), height=20)
        rr += 1
    rr += 1

    legend = [
        "统一响应 Result<T>：所有接口 HTTP 恒为 200，业务结果看响应体的 code。200 成功；400 请求参数错误；401 未登录 / 登录已过期；403 没有权限；404 路径不存在；1000 业务处理失败；1001 数据不存在；1002 数据已存在；1003 参数校验失败（多条错误用「；」连接）。data 为 null 时该字段整个省略。",
        "字段路径写法：data.records[].customerName 里的 [] 表示数组元素。data.records[] 自身是一行，类型 List<UserVO>；它下面的 data.records[].id 是每个元素的字段。层级 0 是 data 本体，层级 1 是 data 的直接字段。出参类型为「—」的接口（只返回成功、没有 data）在《出参明细》里不占行，目录里出参字段数记 0；入参同理，无入参的接口在《入参明细》里不占行。",
        "入参位置：Path = 路径占位（如 /api/promo/coupons/{id} 里的 id，必填）；Query = URL 查询参数（Query 对象已展开为一个个字段）；Body = JSON 请求体（3 个上传接口为 multipart/form-data 的 file 字段）。",
        "必填 / 约束 / 说明口径：类型、必填、约束来自后端 OpenAPI（校验注解的真实结果）；约束优先取 OpenAPI，缺失时用契约文档「约束」列补齐；默认值取自契约文档「默认」列；字段说明优先 OpenAPI 中文描述，缺失时用契约文档字段说明补齐。",
        f"数据来源与一致性：编号 / 模块 / 名称 / 权限要求 / 入参出参概要 / 错误码 / 业务规则取自 server/docs/api-contract.md（{stats['version']}，最后更新 {stats['updated']}）；方法 / 路径 / 字段级类型与结构取自 dev 后端 GET /v3/api-docs（OpenAPI {oa_info.get('openapi', '3.1')}，{((oa_info.get('info') or {}).get('title') or '手办管家 API')}）。按「方法 + 路径」核对：{stats['interfaces'] - len(stats['missing_oa'])} / {stats['interfaces']} 个接口一一匹配。",
        f"口径差异提示：契约文档与 OpenAPI 的入参「必填」标注共有 {len(stats['conflicts'])} 处不同（本表「必填」按 OpenAPI 展示）：" +
        ("；".join(stats["conflicts"]) if stats["conflicts"] else "无") + "。",
        f"覆盖情况：{stats['interfaces_with_desc']} 个接口有 OpenAPI 接口说明；{stats['interfaces_with_rules']} 个接口在契约里有业务规则文字；{stats['interfaces_with_errors']} 个接口在契约里列了错误码（共 {stats['errors']} 条）。没写的列显示「—」，代表契约文档未单列，不代表接口没有校验。",
        "维护方式：接口有增删改（新增 @XxxMapping、改 DTO/VO 字段、改校验注解、改权限）时，先按契约文档维护规则更新 server/docs/api-contract.md，再在后端运行时重新执行：python3 server/docs/tools/gen-api-excel.py。请勿手动修改本 xlsx，否则下次生成会被覆盖。",
    ]
    for t in legend:
        tin = t.replace("**", "")
        merged(f"B{rr}:H{rr}", tin, font=Font(name=FONT, size=10, color=INK),
               align=Alignment(wrap_text=True, vertical="top", horizontal="left"))
        ws.row_dimensions[rr].height = max(20, fit_height([tin], [sum(col_widths[c] for c in "BCDEFGH")], {0}))
        rr += 1

    rr += 1
    merged(f"B{rr}:H{rr}",
           f"生成脚本：server/docs/tools/gen-api-excel.py　｜　生成时间：{generated_at}　｜　契约文档：server/docs/api-contract.md（{stats['version']}）",
           font=Font(name=FONT, size=9, color=MUTED),
           align=Alignment(vertical="center", horizontal="left"), height=20)
    ws.sheet_view.zoomScale = 100


def build_module_sheet(wb: Workbook, interfaces: list[dict]) -> None:
    ws = wb.create_sheet(SHEET_MODULES)
    # 各模块在「接口总目录」中的起始行（表头占第 1 行，数据从第 2 行开始）
    first_row_of: dict[str, int] = {}
    r = 2
    for it in interfaces:
        if it["module"] not in first_row_of:
            first_row_of[it["module"]] = r
        r += 1

    groups: "OrderedDict[str, list[dict]]" = OrderedDict()
    for it in interfaces:
        groups.setdefault(it["module"], []).append(it)

    headers = ["序号", "模块", "接口数", "接口编号范围", "OpenAPI 分组与用途（Tag）", "包含接口（编号 · 名称）", "查看"]
    widths = [6, 14, 8, 20, 48, 68, 10]
    rows: list[list] = []
    for idx, (mod, items) in enumerate(groups.items(), start=1):
        tags = list(OrderedDict((it["tag"], it["tag_desc"]) for it in items if it["tag"]).items())
        tag_text = "\n".join(f"{t}：{d}" if d else t for t, d in tags)
        names = "\n".join(f"{it['id']} · {it['name']}" for it in items)
        rng = f"{items[0]['id']} ~ {items[-1]['id']}" if len(items) > 1 else items[0]["id"]
        rows.append([
            idx, mod, len(items), rng, tag_text, names,
            Link("查看 →", f"'{SHEET_INDEX}'!A{first_row_of[mod]}"),
        ])
    total = ["", f"合计 {len(groups)} 个模块", len(interfaces), "", "", "", ""]
    render_table(ws, headers, rows, widths,
                 wrap_cols={4, 5}, center_cols={0, 2, 6}, freeze="C2",
                 total_row=total, tab_color="2F5597")
    ws.auto_filter.ref = f"A1:G{1 + len(rows)}"


def build_index_sheet(wb: Workbook, interfaces: list[dict]) -> None:
    ws = wb.create_sheet(SHEET_INDEX)
    headers = ["序号", "接口编号", "模块", "接口名称", "方法", "接口路径", "权限要求",
               "入参概要", "出参类型", "入参字段", "出参字段", "详情"]
    widths = [4, 9, 10, 26, 6, 42, 22, 28, 27, 7, 7, 8]
    rows: list[list] = []
    for i, it in enumerate(interfaces, start=1):
        rows.append([
            i, it["id"], it["module"], it["name"], it["method"], it["path"], it["permission"],
            it["in_overview"] or "—", it["out_overview"] or "—",
            len(it["inputs"]), len(it["outputs"]),
            Link("查看 →", f"'{SHEET_DETAIL}'!A{1 + i}"),
        ])
    render_table(ws, headers, rows, widths, wrap_cols={3, 6, 7, 8}, center_cols={0, 1, 2, 4, 9, 10, 11},
                 method_col=4, fixed_height=None, freeze="D2", tab_color="1F6F5C")


def build_detail_sheet(wb: Workbook, interfaces: list[dict], in_row_of: dict[str, int], out_row_of: dict[str, int]) -> None:
    ws = wb.create_sheet(SHEET_DETAIL)
    headers = ["接口编号", "接口名称", "方法", "接口路径", "模块", "权限要求", "入参概览", "出参类型",
               "接口说明", "业务规则与补充", "错误码", "入参字段", "出参字段"]
    widths = [9, 22, 7, 38, 10, 20, 26, 24, 42, 58, 48, 9, 9]

    rows: list[list] = []
    for it in interfaces:
        n_in, n_out = len(it["inputs"]), len(it["outputs"])
        in_cell = (Link(f"{n_in} 个 →", f"'{SHEET_IN}'!A{in_row_of[it['id']]}") if n_in else 0)
        out_cell = (Link(f"{n_out} 个 →", f"'{SHEET_OUT}'!A{out_row_of[it['id']]}") if n_out else "—")
        rows.append([
            it["id"], it["name"], it["method"], it["path"], it["module"], it["permission"],
            it["in_summary"] or "—", it["out_overview"] or "—",
            it["openapi_desc"] or "—", it["rules"] or "—", it["errors_text"] or "—",
            in_cell, out_cell,
        ])
    render_table(ws, headers, rows, widths,
                 wrap_cols={3, 5, 6, 8, 9, 10}, center_cols={0, 2, 4, 7, 11, 12},
                 shrink_cols={1, 7}, method_col=2, freeze="C2", tab_color="2E75B6")


def build_input_sheet(wb: Workbook, interfaces: list[dict]) -> None:
    ws = wb.create_sheet(SHEET_IN)
    headers = ["接口编号", "接口名称", "方法", "接口路径", "位置", "字段名", "字段路径",
               "类型", "必填", "约束", "默认值", "说明", "示例", "来源模型"]
    widths = [9, 20, 7, 36, 6, 18, 22, 20, 6, 22, 9, 42, 16, 27]
    rows: list[list] = []
    for it in interfaces:
        for f in it["inputs"]:
            rows.append([
                it["id"], it["name"], it["method"], it["path"], f["loc"], f["name"], f["path"],
                f["type"], "是" if f["required"] else "否", f["constraint"] or "—",
                f["default"] or "—", f["desc"] or "—", f["example"] or "—", f["model"] or "—",
            ])
    render_table(ws, headers, rows, widths,
                 wrap_cols={3, 6, 7, 9, 11, 12}, center_cols={0, 2, 4, 8},
                 shrink_cols={1}, method_col=2, fixed_height=None, freeze="B2", tab_color="2E75B6")


def build_output_sheet(wb: Workbook, interfaces: list[dict]) -> None:
    ws = wb.create_sheet(SHEET_OUT)
    headers = ["接口编号", "接口名称", "方法", "接口路径", "字段路径", "字段名", "类型",
               "说明", "示例", "层级", "响应模型"]
    widths = [9, 20, 7, 36, 40, 18, 24, 48, 15, 6, 32]
    rows: list[list] = []
    for it in interfaces:
        # 出参类型为「—」的接口（只返回成功 / 无 data）在出参明细中不占行，目录里出参字段数记为 0
        for f in it["outputs"]:
            rows.append([
                it["id"], it["name"], it["method"], it["path"], f["path"], f["name"], f["type"],
                f["desc"] or "—", f["example"] or "—", f["depth"], f["model"] or "—",
            ])
    render_table(ws, headers, rows, widths,
                 wrap_cols={3, 4, 7, 8}, center_cols={0, 2, 5, 9},
                 shrink_cols={1, 10}, method_col=2, fixed_height=None, freeze="B2", tab_color="2E75B6")


def build_model_sheet(wb: Workbook, stats: dict) -> None:
    ws = wb.create_sheet(SHEET_MODEL)
    schemas = stats["schemas_raw"]
    names = stats["real_models_list"]

    def kind_of(n: str) -> str:
        if n.endswith("Request"):
            return "请求体"
        if n.endswith("Query"):
            return "查询对象"
        if n.endswith("VO"):
            return "响应视图"
        return "内嵌 / 其它"

    kind_rank = {"请求体": 0, "查询对象": 1, "响应视图": 2, "内嵌 / 其它": 3}
    names = sorted(names, key=lambda n: (kind_rank[kind_of(n)], n))

    headers = ["模型名", "分组", "字段名", "类型", "必填", "约束", "说明", "示例", "模型说明"]
    widths = [28, 12, 20, 24, 6, 22, 48, 15, 32]
    rows: list[list] = []
    for n in names:
        s = schemas.get(n) or {}
        req = set(s.get("required") or [])
        mdesc = (s.get("description") or "").strip() or "—"
        props = s.get("properties") or {}
        if not props:
            rows.append([n, kind_of(n), "—", "Object", "—", "—", "—", "—", mdesc])
            continue
        for fn, fv in props.items():
            rows.append([
                n, kind_of(n), fn, type_text(fv, schemas),
                "是" if fn in req else "否", oa_constraint(fv) or "—",
                ((fv.get("description") or "").strip() if isinstance(fv, dict) else "") or "—",
                example_text(fv.get("example")) or "—" if isinstance(fv, dict) else "—",
                mdesc,
            ])
    render_table(ws, headers, rows, widths,
                 wrap_cols={3, 5, 6, 8}, center_cols={1, 4},
                 shrink_cols={0}, freeze="B2", tab_color="6B4FA0")


# ---------------------------------------------------------------------------
# 6) main
# ---------------------------------------------------------------------------

def fetch_openapi(url: str) -> dict:
    req = urllib.request.Request(url, headers={"Accept": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            data = json.loads(resp.read().decode("utf-8"))
    except Exception as exc:  # noqa: BLE001
        raise SystemExit(
            f"无法获取 OpenAPI（{url}）：{exc}\n"
            "请确认 dev 后端已在 8080 运行（cd server && ./mvnw -o -DskipTests spring-boot:run），"
            "或用 --api-docs 指向已导出的 JSON 文件。"
        ) from exc
    if "paths" not in data:
        raise SystemExit(f"返回内容不是 OpenAPI 文档：{url}")
    return data


def load_openapi(source: str) -> dict:
    if re.match(r"^https?://", source):
        return fetch_openapi(source)
    p = Path(source)
    if not p.exists():
        raise SystemExit(f"OpenAPI 文件不存在：{source}")
    return json.loads(p.read_text(encoding="utf-8"))


def main() -> None:
    ap = argparse.ArgumentParser(description="生成《接口契约总表.xlsx》")
    ap.add_argument("--contract", default=str(DEFAULT_CONTRACT), help="接口契约 Markdown 路径")
    ap.add_argument("--api-docs", default=DEFAULT_API_DOCS, help="OpenAPI 地址或已导出的 JSON 文件路径")
    ap.add_argument("--out", default=str(DEFAULT_OUT), help="输出 xlsx 路径")
    args = ap.parse_args()

    contract = parse_contract(Path(args.contract))
    oa = load_openapi(args.api_docs)
    interfaces, stats = build_interfaces(contract, oa)

    if stats["missing_oa"]:
        print(f"[warn] 契约有 {len(stats['missing_oa'])} 个接口在 OpenAPI 中找不到：{', '.join(stats['missing_oa'])}")

    # 明细表行位置（用于详情页 / 总目录跳转）
    in_row_of: dict[str, int] = {}
    out_row_of: dict[str, int] = {}
    r_in, r_out = 2, 2
    for it in interfaces:
        if it["inputs"]:
            in_row_of[it["id"]] = r_in
            r_in += len(it["inputs"])
        if it["outputs"]:
            out_row_of[it["id"]] = r_out
            r_out += len(it["outputs"])

    generated_at = datetime.now().strftime("%Y-%m-%d %H:%M")
    wb = Workbook()
    build_home_sheet(wb, interfaces, stats, generated_at, args.api_docs, oa)
    build_module_sheet(wb, interfaces)
    build_index_sheet(wb, interfaces)
    build_detail_sheet(wb, interfaces, in_row_of, out_row_of)
    build_input_sheet(wb, interfaces)
    build_output_sheet(wb, interfaces)
    build_model_sheet(wb, stats)

    out_path = Path(args.out)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    wb.save(out_path)

    size_kb = out_path.stat().st_size / 1024
    print(f"已生成：{out_path}（{size_kb:.0f} KB）")
    print(f"  接口 {stats['interfaces']} 个 · 模块 {stats['modules']} 个 · 数据模型 {stats['real_models']} 个")
    print(f"  入参明细 {stats['in_rows']} 行 · 出参明细 {stats['out_rows']} 行 · 错误码 {stats['errors']} 条")
    print(f"  OpenAPI 匹配 {stats['interfaces'] - len(stats['missing_oa'])}/{stats['interfaces']} · "
          f"必填口径差异 {len(stats['conflicts'])} 处")


if __name__ == "__main__":
    main()
