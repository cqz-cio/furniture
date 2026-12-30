package cn.iocoder.yudao.module.crm.service.inquiry;

import cn.iocoder.yudao.module.crm.dal.dataobject.contact.CrmContactDO;
import cn.iocoder.yudao.module.crm.dal.mysql.contact.CrmContactMapper;
import cn.iocoder.yudao.module.crm.enums.common.CrmBizTypeEnum;
import cn.iocoder.yudao.module.crm.enums.permission.CrmPermissionLevelEnum;
import cn.iocoder.yudao.module.crm.service.customer.CrmCustomerService;
import cn.iocoder.yudao.module.crm.service.customer.bo.CrmCustomerCreateReqBO;
import cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseFlow.Command;
import cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseStore.Case;
import cn.iocoder.yudao.module.crm.service.permission.CrmPermissionService;
import cn.iocoder.yudao.module.crm.service.permission.bo.CrmPermissionCreateReqBO;
import jakarta.annotation.Resource;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import static cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseFlow.*;
import static cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseStore.tenant;

/** A website enquiry may identify a customer long before a deal. Never change its original snapshot. */
@Component
public class WebsiteCustomers {
    @Resource private JdbcTemplate jdbc;
    @Resource @Lazy private CrmCustomerService customers;
    @Resource private CrmContactMapper contacts;
    @Resource private CrmPermissionService permissions;

    private record Source(String company, String name, String email, Integer source, boolean test) {}
    public record Choice(long id, String name, boolean matchingEmail) {}
    public record History(long id, String reference, String purpose, int stage, String result) {}
    public record Profile(String company, String contactName, String email, boolean linked, boolean available,
                          List<Choice> choices, List<History> history) {}

    private Source source(Case data) {
        return jdbc.queryForObject("""
                SELECT company_name,contact_name,email,source,test_data FROM crm_clue
                WHERE tenant_id=? AND id=? AND deleted=0
                """,(r,n) -> new Source(r.getString(1),r.getString(2),r.getString(3).strip().toLowerCase(Locale.ROOT),
                r.getObject(4,Integer.class),r.getBoolean(5)),tenant(),data.clue().id());
    }

    Profile profile(Case data, boolean manager, boolean mayLink) {
        Source input = source(data);
        State s = data.state();
        if (s.getCustomerId()==null) {
            List<Choice> choices = mayLink ? jdbc.query("""
                    SELECT c.id,c.name, (LOWER(c.email)=? OR EXISTS (
                        SELECT 1 FROM crm_contact p WHERE p.tenant_id=c.tenant_id AND p.customer_id=c.id
                        AND p.deleted=0 AND LOWER(p.email)=?)) matched
                    FROM crm_customer c WHERE c.tenant_id=? AND c.owner_user_id=? AND c.deleted=0
                    ORDER BY matched DESC, (c.name=?) DESC, c.id DESC LIMIT 100
                    """, (r,n)->new Choice(r.getLong(1),r.getString(2),r.getBoolean(3)),
                    input.email,input.email,tenant(),s.getOwnerId(),input.company) : List.of();
            return new Profile(input.company,input.name,input.email,false,true,choices,List.of());
        }
        long owner = data.clue().owner();
        List<String[]> rows = jdbc.query("""
                SELECT c.name,p.name FROM crm_customer c JOIN crm_contact p
                  ON c.tenant_id=p.tenant_id AND p.customer_id=c.id
                WHERE c.tenant_id=? AND c.id=? AND p.id=? AND c.deleted=0 AND p.deleted=0
                  AND (? OR (c.owner_user_id=? AND p.owner_user_id=?))
                """, (r,n)->new String[]{r.getString(1),r.getString(2)},
                tenant(),s.getCustomerId(),s.getContactId(),manager,owner,owner);
        if (rows.isEmpty()) return new Profile(input.company,input.name,input.email,true,false,List.of(),List.of());
        List<History> history = jdbc.query("""
                SELECT a.id,a.external_inquiry_id,a.inquiry_type,a.sales_stage,o.result
                FROM crm_clue a JOIN crm_website_case w ON w.tenant_id=a.tenant_id AND w.clue_id=a.id
                LEFT JOIN crm_website_outcome o ON o.tenant_id=a.tenant_id AND o.clue_id=a.id
                WHERE a.tenant_id=? AND a.customer_id=? AND a.inquiry_site=? AND a.deleted=0
                  AND a.test_data=? AND (? OR a.owner_user_id=?) ORDER BY a.id DESC LIMIT 30
                """,(r,n)->new History(r.getLong(1),r.getString(2),r.getString(3),r.getInt(4),r.getString(5)),
                tenant(),s.getCustomerId(),data.clue().site(),input.test,manager,owner);
        return new Profile(rows.get(0)[0],rows.get(0)[1],input.email,true,true,List.of(),history);
    }

    private static String clean(String value, String label) {
        String v = required(value,label).replaceAll("(?U)\\s+", " ");
        require(v.length()<=200 && v.chars().noneMatch(Character::isISOControl),"请核对"+label);
        return v;
    }

    // Called in the transaction holding the enquiry lock. A second enquiry for the same name must reselect it.
    void link(Case data, Command cmd, Map<String,Object> event) {
        long owner = data.clue().owner();
        Source in = source(data);
        String person = clean(cmd.getContactName(),"联系人姓名");
        Long customer = cmd.getCustomerId();
        String remark = "网站询盘 " + data.clue().reference();
        if (customer==null) {
            String company = clean(cmd.getCompany(),"客户名称");
            jdbc.update("""
                    INSERT INTO crm_website_customer_lock (tenant_id,company) VALUES(?,?)
                    ON DUPLICATE KEY UPDATE company=company
                    """,tenant(),company);
            require(jdbc.queryForList("""
                    SELECT id FROM crm_customer WHERE tenant_id=? AND deleted=0 AND name=? LIMIT 1 FOR UPDATE
                    """,Long.class,tenant(),company).isEmpty(), "已存在同名客户，请刷新并选择已有档案或请主管核对归属");
            CrmCustomerCreateReqBO create = new CrmCustomerCreateReqBO();
            create.setName(company);
            create.setSource(in.source);
            create.setTelephone("");
            create.setEmail(in.email);
            create.setRemark(remark);
            create.setDealStatus(false);
            create.setLockStatus(false);
            create.setFollowUpStatus(false);
            customer = customers.createCustomer(create,owner);
            event.put("newCustomer",true);
        } else {
            require(!jdbc.queryForList("""
                    SELECT id FROM crm_customer WHERE tenant_id=? AND id=? AND owner_user_id=? AND deleted=0 FOR UPDATE
                    """,Long.class,tenant(),customer,owner).isEmpty(),"请选择本人负责的客户");
        }
        List<Long> matches = jdbc.query("""
                SELECT id,owner_user_id,name FROM crm_contact WHERE tenant_id=? AND customer_id=?
                  AND LOWER(email)=? AND deleted=0 LIMIT 2 FOR UPDATE
                """,(r,n)-> {
                    require(r.getLong(2)==owner, "请主管核对联系人归属");
                    require(r.getString(3).strip().equalsIgnoreCase(person), "该邮箱已有不同姓名的联系人，请核实后再关联");
                    return r.getLong(1);
                },tenant(),customer,in.email);
        require(matches.size()<=1,"同一邮箱匹配到多个联系人，请主管核实");
        long contact;
        if (matches.isEmpty()) {
            boolean first = jdbc.queryForList("""
                    SELECT id FROM crm_contact WHERE tenant_id=? AND customer_id=? AND deleted=0 LIMIT 1 FOR UPDATE
                    """,Long.class,tenant(),customer).isEmpty();
            CrmContactDO add = new CrmContactDO().setCustomerId(customer).setName(person).setOwnerUserId(owner)
                    .setEmail(in.email).setTelephone("").setMaster(first).setRemark(remark);
            contacts.insert(add);
            contact = add.getId();
            permissions.createPermission(new CrmPermissionCreateReqBO().setBizType(CrmBizTypeEnum.CRM_CONTACT.getType())
                    .setBizId(contact).setUserId(owner).setLevel(CrmPermissionLevelEnum.OWNER.getLevel()));
            event.put("newContact",true);
        } else contact = matches.get(0);
        require(jdbc.update("""
                UPDATE crm_clue SET transform_status=1,customer_id=?,contact_id=?
                WHERE id=? AND tenant_id=? AND owner_user_id=? AND deleted=0 AND transform_status=0
                """,customer,contact,data.clue().id(),tenant(),owner)==1,"客户关联状态已经变化");
        data.state().setCustomerId(customer).setContactId(contact);
        event.put("customerId",customer);
        event.put("contactId",contact);
    }

    void markDeal(Case data) {
        State s = data.state();
        require(!jdbc.queryForList("""
                SELECT c.id FROM crm_customer c JOIN crm_contact p ON c.id=p.customer_id AND c.tenant_id=p.tenant_id
                WHERE c.tenant_id=? AND c.id=? AND p.id=? AND c.deleted=0 AND p.deleted=0 FOR UPDATE
                """,Long.class,tenant(),s.getCustomerId(),s.getContactId()).isEmpty(),"请核实客户及联系人档案");
        jdbc.update("UPDATE crm_customer SET deal_status=1 WHERE tenant_id=? AND id=? AND deleted=0",
                tenant(),s.getCustomerId());
    }
}
