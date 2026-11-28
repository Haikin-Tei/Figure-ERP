package com.figureerp.module.logistics.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.figureerp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 物流价格变更单（一次价格调整 = 一张单）。
 * <p>
 * 状态流转沿用 {@link com.figureerp.common.constant.ApplyStatus}：
 * P 待审批 → A 已通过 / R 已驳回；P 状态下本人可撤销 → C 已撤销。
 * <p>
 * {@code requiredLevel} 是提交时算好的「需要谁来审」：
 * <ul>
 *   <li>2 —— 申请人层级 ≤ 1（物流专员），物流主管或管理级都可以审；</li>
 *   <li>3 —— 申请人是物流主管或管理级，只有管理级能审，且不能是申请人自己。</li>
 * </ul>
 * 把它落在单子上而不是每次审批时按申请人角色重算，是为了「历史单据的审批口径不随人事变动漂移」：
 * 提交人后来升职了，这张单仍然要求原来那个层级来审。
 * <p>
 * {@code applyRole} / {@code applyUserName} 同样是快照，理由同上。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("logistics_price_change")
public class LogisticsPriceChange extends BaseEntity {

    /** 变更单号：LPC + yyyyMMdd + 4 位序号 */
    private String changeNo;

    /** 变更类型：S 单条新增 / U 单条修改 / D 单条删除 / T 启停 / B 批量设置 */
    private String changeType;

    /** 涉及的物流供应商编码，见 LogisticsSupplier */
    private String supplierCode;

    /** 出发地-省，列表摘要用 */
    private String originProvince;

    /** 出发地-市 */
    private String originCity;

    /** 出发地-区/县 */
    private String originDistrict;

    /** 明细条数 */
    private Integer itemCount;

    /** 摘要，如「顺丰速运 · 上海市 → 全国 34 条」 */
    private String title;

    /** 提交说明 / 变更原因 */
    private String reason;

    /** 状态：P 待审批 / A 已通过 / R 已驳回 / C 已撤销 */
    private String status;

    /** 需要的审批层级：2 物流主管 / 3 管理级 */
    private Integer requiredLevel;

    /** 申请人 sys_user.id */
    private Long applyUserId;

    /** 申请人姓名快照 */
    private String applyUserName;

    /** 申请人角色编码快照 */
    private String applyRole;

    /** 提交时间 */
    private LocalDateTime applyTime;

    /** 审批人 sys_user.id */
    private Long approveUserId;

    /** 审批人姓名快照 */
    private String approveUserName;

    /** 审批时间 */
    private LocalDateTime approveTime;

    /** 审批意见 / 驳回原因 */
    private String approveRemark;
}
