package cn.iocoder.yudao.module.crm.service.inquiry;

import cn.iocoder.yudao.module.crm.api.inquiry.PackagingChannel;
import cn.iocoder.yudao.framework.tenant.core.util.TenantUtils;
import cn.iocoder.yudao.module.system.api.notify.NotifyMessageSendApi;
import cn.iocoder.yudao.module.system.api.notify.dto.NotifySendSingleToUserReqDTO;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import jakarta.mail.Message;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

import static cn.iocoder.yudao.module.crm.service.inquiry.WebsiteReminderRules.*;

/** The old lab and dedicated RFQ inbox are mutually exclusive. Only the lab has a test SMTP transport. */
@Component
@Slf4j
public class WebsiteReminders {
    @org.springframework.beans.factory.annotation.Value("${yudao.packaging-operations.channel:lab}")
    private String packagingMode = "lab";
    @Resource private JdbcTemplate jdbc;
    @Value("${yudao.packaging-catalog.publication-enabled:false}") private boolean publication;
    @Resource private WebsiteCaseStore store;
    @Resource private NotifyMessageSendApi notices;
    @Resource private TransactionTemplate tx;
    @Value("${yudao.website-inquiry.sites.packaging.tenant-id:0}") private long tenant;
    @Value("${yudao.website-inquiry.lab-notices.enabled:false}") private boolean labEnabled;
    @Value("${yudao.website-inquiry.lab-notices.since:0}") private long since;
    @Value("${yudao.packaging-operations.notices-since:0}") private long releaseSince;
    @Value("${yudao.packaging-operations.tenant-code:}") private String releaseCode;
    private PackagingChannel channel;
    @Value("${yudao.website-inquiry.lab-notices.assign-seconds:1800}") private int assign;
    @Value("${yudao.website-inquiry.lab-notices.reply-seconds:14400}") private int reply;
    @Value("${yudao.website-inquiry.lab-notices.chase-seconds:3600}") private int chase;
    @Value("${yudao.website-inquiry.lab-notices.expiring-days:3}") private int days;

    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "packaging-notices");
        t.setDaemon(true);
        return t;
    });

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        if (!labEnabled && releaseSince == 0) return;
        channel = PackagingChannel.of(packagingMode,tenant,publication);
        if (labEnabled != (channel == PackagingChannel.LAB) || (labEnabled && releaseSince != 0)
                || assign < 1 || reply < 1 || chase < 1 || days < 0) {
            throw new IllegalStateException("Inconsistent packaging reminder channel");
        }
        if (!labEnabled) {
            if (releaseSince < 1000000000000L || !releaseCode.matches("[a-zA-Z0-9_-]{3,32}") || !correctTenant()) {
                throw new IllegalStateException("Missing RFQ reminder boundary");
            }
            since = releaseSince;
        } else if ((publication ? tenant <= 164 : tenant != 164) || since <= 0
                || !(publication ? "packaging_stage8_lab" : "packaging_inquiry_lab").equals(jdbc.queryForObject("SELECT DATABASE()", String.class))
                || !correctTenant()) throw new IllegalStateException("Not the isolated notification lab");
        executor.scheduleWithFixedDelay(() -> {
            try {
                TenantUtils.execute(tenant, this::scan);
            } catch (Exception e) {
                log.warn("Packaging notice scan failed: {}", e.getClass().getSimpleName());
            }
        }, 2, 5, TimeUnit.SECONDS);
    }

    @PreDestroy
    public void close() {
        executor.shutdownNow();
    }

    private boolean correctTenant() {
        if (!labEnabled) {
            return Integer.valueOf(1).equals(jdbc.queryForObject("""
                    SELECT COUNT(*) FROM system_tenant WHERE id=? AND code=? AND deleted=0
                      AND status=0 AND expire_time>CURRENT_TIMESTAMP
                    """,Integer.class,tenant,releaseCode));
        }
        return Integer.valueOf(1).equals(jdbc.queryForObject("""
                SELECT COUNT(*) FROM system_tenant WHERE id=? AND code=? AND name=?
                 AND deleted=0 AND status=0 AND expire_time>CURRENT_TIMESTAMP
                """,Integer.class,tenant,publication ? "PACKB2B" : "PACKLAB",publication ? "餐饮包装独立站" : "Packaging Lab"));
    }

    private record Task(long id,String ref,long owner,Source source) {}
    private record Target(long user,String key,Signal signal) {}

    // Neither a private note nor a system notification counts as first contact.
    private static final String READ = """
            SELECT a.id, a.external_inquiry_id,a.owner_user_id,c.state_json,
             CAST(UNIX_TIMESTAMP(a.create_time)*1000 AS UNSIGNED) AS received,
             coalesce(max(IF(e.action='assign',e.created_at,0)),0) AS assigned,
             coalesce(max(IF(e.action='assign',e.version,0)),0) AS assignment,
             coalesce(max(IF(e.action='buyer_followup',e.version,0)),0) AS question,
             coalesce(max(IF(e.action IN ('email','reply','quote_emailed','share'),1,0)),0) AS contacted
            FROM crm_clue a
              LEFT JOIN crm_website_case c ON c.tenant_id=a.tenant_id AND c.clue_id=a.id
                AND CAST(c.external_id AS BINARY)=CAST(a.external_inquiry_id AS BINARY) AND c.site_key='packaging'
              LEFT JOIN crm_website_case_event e ON e.tenant_id=a.tenant_id AND e.clue_id=a.id
            WHERE a.tenant_id=? AND a.inquiry_site='packaging' AND a.deleted=0
             AND a.external_inquiry_id REGEXP ? AND a.test_data=?
            GROUP BY a.id, a.external_inquiry_id,a.owner_user_id,c.state_json,a.create_time
            """;

    private void scan() {
        if (!correctTenant()) return;
        Set<Long> managers = new HashSet<>(jdbc.queryForList("""
                SELECT DISTINCT u.id FROM system_users u
                JOIN system_user_role ur ON ur.tenant_id=u.tenant_id AND ur.user_id=u.id AND ur.deleted=0
                JOIN system_role r ON r.id=ur.role_id AND r.tenant_id=u.tenant_id AND r.deleted=0 AND r.status=0
                JOIN system_role_menu rm ON rm.tenant_id=u.tenant_id AND rm.role_id=r.id AND rm.deleted=0
                JOIN system_menu m ON m.id=rm.menu_id AND m.deleted=0 AND m.status=0
                WHERE u.tenant_id=? AND u.deleted=0 AND u.status=0 AND r.code='tenant_admin'
                    AND m.permission='crm:inquiry:assign'
                """,Long.class,tenant));
        Set<Long> sales = new HashSet<>();
        store.salesUsers().forEach(u -> sales.add(u.id()));
        Set<String> settled = new HashSet<>(jdbc.query("""
                SELECT CONCAT_WS('/',clue_id,user_id,event_type,anchor_key,channel)
                FROM crm_website_notice WHERE tenant_id=? AND (state IN ('sent','cancelled','blocked') OR next_at>?)
                """,(r,i)->r.getString(1),tenant,System.currentTimeMillis()));
        List<Task> tasks = jdbc.query(READ,(r,i)->{
            var state = r.getString("state_json")==null ? new WebsiteCaseFlow.State() : store.state(r.getString("state_json"));
            return new Task(r.getLong("id"),r.getString("external_inquiry_id"),r.getLong("owner_user_id"),
                    new Source(r.getLong("received"),r.getLong("assigned"), r.getInt("assignment"),
                            r.getInt("question"),r.getBoolean("contacted"),state));
        },tenant,channel.pattern(),channel.test());
        for (Task task : tasks) {
            try {
                List<Signal> due = due(task.source, new Limits(assign*1000L,reply*1000L,chase*1000L,days),
                        since,System.currentTimeMillis());
                List<Target> targets = new ArrayList<>();
                for (Signal signal : due) {
                    if (signal.recipient()==null) {
                        for (long id : managers) targets.add(new Target(id,"manager",signal));
                    } else if (task.owner==signal.recipient() && sales.contains(task.owner)) {
                        targets.add(new Target(task.owner,"agent",signal));
                    } else {
                        for (long id : managers) targets.add(new Target(id,"manager",
                                new Signal("reassign",signal.anchor(),null,"负责人不可用，请重新分派")));
                    }
                }
                for (Target target : targets) {
                    String key=task.id+"/"+target.user+"/"+target.signal.kind()+"/"+target.signal.anchor()+"/";
                    if (!settled.contains(key+"inbox")) deliver(task,target,"inbox");
                    if (labEnabled && !settled.contains(key+"email")) deliver(task,target,"email");
                }
                cancelObsolete(task,targets);
            } catch (Exception e) {
                log.warn("Cannot evaluate inquiry {}: {}",task.id,e.getClass().getSimpleName());
            }
        }
    }

    private void cancelObsolete(Task t,List<Target> targets) {
        jdbc.query("""
                SELECT id,event_type,anchor_key,user_id FROM crm_website_notice
                WHERE tenant_id=? AND clue_id=? AND state IN ('retry','pending','blocked')
                """, (r,n)-> {
            String kind=r.getString(2), key=r.getString(3);
            long user=r.getLong(4);
            if (targets.stream().noneMatch(a -> a.signal.kind().equals(kind)
                    && a.signal.anchor().equals(key) && a.user==user)) return r.getLong(1);
            return 0L;
        },tenant,t.id).forEach(id-> {
            if (id>0) jdbc.update("""
                UPDATE crm_website_notice SET state='cancelled' WHERE id=? AND tenant_id=?
                AND state IN ('retry','pending','blocked')
                """,id,tenant);
        });
    }

    private record Claim(long id,int attempts) {}
    private Claim claim(Task t, Target target, String channel) {
        long now = System.currentTimeMillis();
        Signal rule=target.signal;
        jdbc.update("""
                INSERT INTO crm_website_notice (tenant_id,clue_id,event_type,anchor_key,user_id,channel,created_at)
                VALUES(?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE id=id
                """,tenant,t.id,rule.kind(),rule.anchor(),target.user,channel,now);
        List<Claim> rows = jdbc.query("""
                SELECT id,attempts FROM crm_website_notice
                WHERE tenant_id=? AND clue_id=? AND event_type=? AND anchor_key=? AND user_id=?
                 AND channel=? AND state IN ('pending','retry','sending') AND next_at<=? FOR UPDATE
                """,(r,i)->new Claim(r.getLong(1),r.getInt(2)+1),
                tenant,t.id,rule.kind(),rule.anchor(),target.user,channel,now);
        if (rows.isEmpty()) return null;
        Claim c=rows.get(0);
        jdbc.update("UPDATE crm_website_notice SET state='sending',next_at=?,attempts=? WHERE tenant_id=? AND id=?",
                now+60000,c.attempts,tenant,c.id);
        return c;
    }
    private void deliver(Task task, Target target, String channel) {
        Claim c = tx.execute(status -> claim(task,target,channel));
        if (c == null) return;
        try {
            if ("email".equals(channel)) {
                mail(task,target,c);
                finish(c,null);
            } else {
                tx.executeWithoutResult(status->{
                    var request = new NotifySendSingleToUserReqDTO().setUserId(target.user)
                            .setTemplateCode(labEnabled ? "PACKAGING_LAB_NOTICE" : "PACKAGING_RFQ_NOTICE")
                            .setTemplateParams(Map.of("reference",task.ref,"action",target.signal.text()));
                    Long id = notices.sendSingleMessageToAdmin(request).getCheckedData();
                    if (id==null) throw new IllegalStateException("Disabled template");
                    finish(c,id);
                });
            }
        } catch (Exception e) {
            jdbc.update("""
                    UPDATE crm_website_notice SET state=?,error_code=?,next_at=?
                    WHERE id=? AND tenant_id=? AND attempts=? AND state='sending'
                    ""","retry",channel+"_unavailable",
                    System.currentTimeMillis()+Math.min(900000L,5000L<<Math.min(c.attempts-1,8)),c.id,tenant,c.attempts);
            log.warn("Packaging notice {} delivery {} failed: {}",c.id,c.attempts,e.getClass().getSimpleName());
        }
    }

    private void finish(Claim c,Long message) {
        if (jdbc.update("""
                UPDATE crm_website_notice SET state='sent',sent_at=?,message_id=?,error_code=NULL
                WHERE id=? AND tenant_id=? AND attempts=? AND state='sending'
                """,System.currentTimeMillis(),message,c.id,tenant,c.attempts)!=1)
            throw new IllegalStateException("Stale reminder lease");
    }
    private void mail(Task task, Target target, Claim c) throws Exception {
        if (!labEnabled || channel != PackagingChannel.LAB) throw new IllegalStateException("Lab mail disabled");
        JavaMailSenderImpl smtp = new JavaMailSenderImpl();
        smtp.setHost("127.0.0.1");
        smtp.setPort(publication ? 1026 : 1025);
        Properties prop = smtp.getJavaMailProperties();
        prop.setProperty("mail.smtp.localhost","erp.packaging.test");
        for (String key : List.of("connectiontimeout","timeout","writetimeout")) {
            prop.setProperty("mail.smtp."+key,"4000");
        }
        MimeMessage msg=smtp.createMimeMessage();
        msg.setHeader("Message-ID","<sales."+c.id+"."+task.ref+"@packaging.test>");
        msg.setFrom(new InternetAddress("sales@packaging.test"));
        msg.setRecipient(Message.RecipientType.TO,new InternetAddress(target.key+"."+target.user+"@packaging.test"));
        msg.setSubject(target.signal.text()+" · "+task.ref,StandardCharsets.UTF_8.name());
        msg.setText("餐饮包装 · 销售工作台\n\n"+target.signal.text()+"。\n询盘编号 "+task.ref+
                "\n\n请使用本人账号进入 ERP 查看详情\nhttp://127.0.0.1:"+(publication ? 48287 : 48187)+"/crm/clue/detail/"+task.id,
                StandardCharsets.UTF_8.name());
        smtp.send(msg);
    }
}
