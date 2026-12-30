package cn.iocoder.yudao.module.crm.service.inquiry;

import cn.iocoder.yudao.framework.security.core.service.SecurityFrameworkService;
import cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseFlow.State;
import jakarta.annotation.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;
import static cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseStore.tenant;

/** Work is scoped to the current tenant, assignee and selected data range, independent of list pagination. */
@Component
public class WebsiteWorklist {
    @Resource private JdbcTemplate jdbc;
    @Resource private WebsiteCaseStore store;
    @Resource private WebsiteCaseService cases;
    @Resource private SecurityFrameworkService security;

    public record Task(long id, String reference, String purpose, String owner, String status, Long nextAt,
                       String outcome, boolean awaitingReply, boolean initial, String validUntil,
                       boolean unassigned, boolean ready) {}

    public List<Task> list(Boolean test) {
        boolean manager = cases.canAssign();
        if (!manager && !security.hasPermission("crm:inquiry:handle")) return List.of();
        Long user = getLoginUserId();
        return jdbc.query("""
                SELECT a.id,a.external_inquiry_id,a.inquiry_type,c.state_json,
                     (SELECT e.action FROM crm_website_case_event e WHERE e.tenant_id=a.tenant_id
                        AND e.clue_id=a.id AND e.action IN ('reply','email','quote_emailed','share','buyer_followup')
                        ORDER BY e.version DESC LIMIT 1) AS last_contact
                FROM crm_clue a LEFT JOIN crm_website_case c ON a.tenant_id=c.tenant_id AND c.clue_id=a.id
                WHERE a.tenant_id=? AND a.deleted=0 AND a.inquiry_site='packaging'
                  AND (? IS NULL OR a.test_data=?) AND (? OR a.owner_user_id=?)
                ORDER BY a.id DESC
                """,(r,n)->{
                    boolean ready = r.getString(4)!=null;
                    State s = ready ? store.state(r.getString(4)) : new State();
                    String last = r.getString(5);
                    boolean awaiting = s.isAwaitingReply() || "buyer_followup".equals(last);
                    boolean open = s.getOutcome()==null && !"closed".equals(s.getStatus());
                    return new Task(r.getLong(1),r.getString(2),r.getString(3),s.getOwnerName(),s.getStatus(),
                            s.getNextAt(),s.getOutcome(),awaiting,open && last==null,
                            open && s.getPublishedQuote()!=null && s.getPublishedQuote().equals(s.getActiveQuote())
                                    && s.getConfirmedQuote()==null ? s.getValidUntil():null,s.getOwnerId()==null,ready);
                },tenant(),test,test,manager,user);
    }
}
