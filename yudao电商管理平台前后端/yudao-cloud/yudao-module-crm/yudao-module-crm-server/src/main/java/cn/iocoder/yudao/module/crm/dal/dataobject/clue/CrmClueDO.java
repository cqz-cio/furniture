package cn.iocoder.yudao.module.crm.dal.dataobject.clue;

import cn.iocoder.yudao.framework.mybatis.core.dataobject.BaseDO;
import cn.iocoder.yudao.module.crm.dal.dataobject.contact.CrmContactDO;
import cn.iocoder.yudao.module.crm.dal.dataobject.customer.CrmCustomerDO;
import cn.iocoder.yudao.module.crm.enums.DictTypeConstants;
import com.baomidou.mybatisplus.annotation.KeySequence;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.*;

import java.time.LocalDateTime;

/**
 * CRM 线索 DO
 *
 * @author Wanwan
 */
@TableName("crm_clue")
@KeySequence("crm_clue_seq") // 用于 Oracle、PostgreSQL、Kingbase、DB2、H2 数据库的主键自增。如果是 MySQL 等数据库，可不写。
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CrmClueDO extends BaseDO {

    /**
     * 编号，主键自增
     */
    @TableId
    private Long id;
    /** Tenant ownership, also checked explicitly for website-wide triage. */
    private Long tenantId;
    /**
     * 线索名称
     */
    private String name;

    /**
     * 跟进状态
     */
    private Boolean followUpStatus;
    /**
     * 最后跟进时间
     */
    private LocalDateTime contactLastTime;
    /**
     * 最后跟进内容
     */
    private String contactLastContent;
    /**
     * 下次联系时间
     */
    private LocalDateTime contactNextTime;

    /**
     * 负责人的用户编号
     *
     * 关联 AdminUserDO 的 id 字段
     */
    private Long ownerUserId;

    /**
     * 转化状态
     *
     * true 表示已转换，会更新 {@link #customerId} 字段
     */
    private Boolean transformStatus;
    /**
     * 客户编号
     *
     * 关联 {@link CrmCustomerDO#getId()}
     */
    private Long customerId;
    /**
     * 转换后的联系人编号
     *
     * 关联 {@link CrmContactDO#getId()}
     */
    private Long contactId;

    /**
     * 官网生成的询盘幂等编号
     */
    private String externalInquiryId;
    /**
     * 网页表单中的联系人姓名
     */
    private String contactName;
    /**
     * 网页表单中的公司名称
     */
    private String companyName;
    /**
     * 国家或地区电话区号
     */
    private String countryCode;
    /**
     * 询盘主题
     */
    private String inquirySubject;
    /**
     * 询盘原始内容
     */
    private String inquiryMessage;
    /**
     * 询盘产品兴趣类别
     */
    private String category;
    /**
     * 询盘类型（quote / samples / custom）
     */
    private String inquiryType;
    /** 经鉴权的双向接入站点。空值沿用原业务流程。 */
    private String inquirySite;
    /**
     * 提交页面
     */
    private String sourcePage;
    /**
     * 浏览器语言
     */
    private String locale;
    /**
     * UTM 来源
     */
    private String utmSource;
    /**
     * UTM 媒介
     */
    private String utmMedium;
    /**
     * UTM 活动
     */
    private String utmCampaign;
    /**
     * 网页提交时间
     */
    private LocalDateTime submittedAt;
    /**
     * 询盘处理状态
     *
     * @see cn.iocoder.yudao.module.crm.enums.clue.CrmInquiryProcessStatusEnum
     */
    private Integer processStatus;
    /**
     * 处理完成或标记无效的时间
     */
    private LocalDateTime processedAt;
    /**
     * 是否为测试、QA 或 E2E 询盘。测试数据默认不进入经营首页和报表。
     */
    private Boolean testData;
    /**
     * 询盘优先级。
     *
     * @see cn.iocoder.yudao.module.crm.enums.clue.CrmInquiryPriorityEnum
     */
    private Integer priority;
    /**
     * 销售阶段。
     *
     * @see cn.iocoder.yudao.module.crm.enums.clue.CrmInquirySalesStageEnum
     */
    private Integer salesStage;
    /**
     * 首次开始处理时间，用于响应 SLA。
     */
    private LocalDateTime firstResponseAt;

    /**
     * 手机号
     */
    private String mobile;
    /**
     * 电话
     */
    private String telephone;
    /**
     * QQ
     */
    private String qq;
    /**
     * wechat
     */
    private String wechat;
    /**
     * email
     */
    private String email;
    /**
     * 所在地
     *
     * 关联 {@link cn.iocoder.yudao.framework.ip.core.Area#getId()} 字段
     */
    private Integer areaId;
    /**
     * 详细地址
     */
    private String detailAddress;
    /**
     * 所属行业
     *
     * 对应字典 {@link DictTypeConstants#CRM_CUSTOMER_INDUSTRY}
     */
    private Integer industryId;
    /**
     * 客户等级
     *
     * 对应字典 {@link DictTypeConstants#CRM_CUSTOMER_LEVEL}
     */
    private Integer level;
    /**
     * 客户来源
     *
     * 对应字典 {@link DictTypeConstants#CRM_CUSTOMER_SOURCE}
     */
    private Integer source;
    /**
     * 备注
     */
    private String remark;

}
