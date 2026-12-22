package com.figureerp.module.customer.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 大客户出参。
 * <p>
 * 生日相关字段都由后端算好，前端只负责显示：
 * <ul>
 *   <li>{@code birthdayText}：{@code 08-12}，列表里只显示月日，不暴露年份；</li>
 *   <li>{@code generationText}：年代称呼，如 {@code 85后 / 90后 / 95后 / 00后}（5 年一档），列表只显示这个，不显具体年龄；</li>
 *   <li>{@code age}：今年年龄，没填生日时为 null（仅在详情弹窗显示具体岁数）；</li>
 *   <li>{@code daysToBirthday}：距下一次生日的天数，0 表示<b>今天</b>；</li>
 *   <li>{@code birthdaySoon}：7 天内（含今天）过生日，前端据此标红，提醒备礼。</li>
 * </ul>
 * 隐私脱敏：列表接口（CUS-01）<b>不下发明文手机号、完整生日与具体年龄</b>
 * （{@code phone / birthday / age} 均不回传），只给 {@code phoneMasked}（如 {@code 138****8001}）、
 * {@code birthdayText}（MM-dd）与 {@code generationText}（年代称呼）；完整手机号、完整生日与 {@code age}
 * 只在详情接口（CUS-05）返回，供「查看」弹窗与编辑回填。
 * 成交汇总 {@code orderCount / orderAmount / lastOrderTime} 由一条 GROUP BY 批量算出，
 * 口径剔除已取消与已删除订单。
 * <p>
 * {@code canEdit} / {@code canStop} 由后端算好，前端照着渲染按钮，
 * 避免「按钮能点但接口 403」。
 */
@Data
@Schema(description = "大客户信息")
public class KeyCustomerVO {

    private Long id;

    @Schema(description = "客户姓名 / 称呼")
    private String name;

    @Schema(description = "手机号（仅 CUS-05 详情返回完整号码；CUS-01 列表不下发）")
    private String phone;

    @Schema(description = "打码手机号，如 138****8001（列表与详情均返回）")
    private String phoneMasked;

    @Schema(description = "生日完整日期（仅 CUS-05 详情返回；CUS-01 列表不下发，列表用 birthdayText）")
    private LocalDate birthday;

    @Schema(description = "生日显示值，形如 08-12（列表只显月日，不显年份）")
    private String birthdayText;

    @Schema(description = "年代称呼，如 85后 / 90后 / 95后 / 00后（按出生年份每 5 年一档）；列表展示用，未填生日为 null")
    private String generationText;

    @Schema(description = "按今天算的年龄；仅 CUS-05 详情返回并在弹窗展示具体岁数，列表不下发")
    private Integer age;

    @Schema(description = "距下一次生日的天数，0 = 今天；未填生日为 null")
    private Integer daysToBirthday;

    @Schema(description = "是否 7 天内过生日，用于标红提醒")
    private Boolean birthdaySoon;

    private String province;

    private String city;

    private String district;

    private String address;

    @Schema(description = "完整地址（省市区 + 详细地址）")
    private String fullAddress;

    private String remark;

    private Integer status;

    @Schema(description = "维护中 / 停止维护")
    private String statusText;

    @Schema(description = "有效成交笔数（不含已取消 / 已删除订单）")
    private Integer orderCount;

    @Schema(description = "累计实付金额（元）")
    private BigDecimal orderAmount;

    @Schema(description = "最近一次成交时间")
    private LocalDateTime lastOrderTime;

    @Schema(description = "第一次成交时间")
    private LocalDateTime firstOrderTime;

    @Schema(description = "当前用户能否编辑这条记录")
    private Boolean canEdit;

    @Schema(description = "当前用户能否停止 / 恢复维护")
    private Boolean canStop;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
