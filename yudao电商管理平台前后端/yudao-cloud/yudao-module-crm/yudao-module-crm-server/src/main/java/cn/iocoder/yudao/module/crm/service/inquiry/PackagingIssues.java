package cn.iocoder.yudao.module.crm.service.inquiry;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.security.core.service.SecurityFrameworkService;
import cn.iocoder.yudao.module.crm.api.inquiry.PackagingChannel;
import jakarta.annotation.Resource;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.*;

import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;
import static cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseStore.tenant;

/** Durable tenant-scoped findings. Buyer data stays in the CRM. */
@Service
public class PackagingIssues {
    @Resource private JdbcTemplate db;
    @Resource private TransactionTemplate transaction;
    @Resource private SecurityFrameworkService security;
    @Resource private WebsiteCaseService cases;
    @Resource private WebsiteDeliveryBridge bridge;
    @Value("${yudao.packaging-operations.channel:lab}") private String mode;
    @Value("${yudao.website-inquiry.sites.packaging.tenant-id:0}") private long bound;
    @Value("${yudao.packaging-catalog.publication-enabled:false}") private boolean publication;

    public record Ticket(long id,String locale,String kind,String title,String stage,Long owner,String name,
                         String due,int revision,String seen,String checked,boolean present,boolean mine) {}
    public record Step(String action,String actor,String time,String note) {}
    public record Board(List<Ticket> rows,List<WebsiteCaseStore.SalesUser> users,boolean supervisor,
                        boolean mayClaim,boolean mayVerify,List<String> warnings) {}
    public record Update(@Positive long id,@Positive int revision,
                         @NotNull @Pattern(regexp="claim|assign|submit|return|verify") String action,
                         @Positive Long owner,@Size(max=10) String due,@NotBlank @Size(max=220) String note) {}
    record Finding(String locale,String kind,String signature,String title) {}
    record Scan(Map<String,Finding> findings,Set<String> checked,Map<String,Long> versions,List<String> warnings) {
        Scan(){this(new LinkedHashMap<>(),new HashSet<>(),new HashMap<>(),new ArrayList<>());}
        void seen(String lang,String kind,String key,String label) {
            String sig=digest(lang+"\0"+kind+"\0"+key);
            String title=label.replaceAll("\\p{Cntrl}", " ");
            findings.put(sig,new Finding(lang,kind,sig,title.substring(0,Math.min(300,title.length()))));
        }
        void complete(String locale,String kind){checked.add(locale+"/"+kind);}
        boolean completed(String locale,String kind){return checked.contains(locale+"/"+kind);}
    }
    private static String digest(String value){
        try {return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    private static void check(boolean ok,String msg){if(!ok)throw new ServiceException(409,msg);}
    private static long me(){return getLoginUserId();}
    private void guard(){
        if(!publication || bound<2 || tenant()!=bound || getLoginUserId()==null ||
                PackagingChannel.of(mode,bound,true)==PackagingChannel.LAB)
            throw new ServiceException(403,"未启用该站点的运营待办");
    }
    private boolean supervisor(){return cases.canAssign() && security.hasPermission("crm:clue:query");}
    private boolean editor(){return security.hasPermission("erp:packaging:update");}
    private boolean reviewer(){return security.hasPermission("erp:packaging:verify");}

    private List<WebsiteCaseStore.SalesUser> eligible(){
        return db.query("""
             SELECT u.id,u.nickname FROM system_users u
             JOIN system_user_role ur ON ur.tenant_id=u.tenant_id AND ur.user_id=u.id AND ur.deleted=0
             JOIN system_role r ON r.id=ur.role_id AND r.tenant_id=u.tenant_id AND r.deleted=0 AND r.status=0
             JOIN system_role_menu rm ON rm.tenant_id=u.tenant_id AND rm.role_id=r.id AND rm.deleted=0
             JOIN system_menu m ON m.id=rm.menu_id AND m.deleted=0 AND m.status=0
             WHERE u.tenant_id=? AND u.deleted=0 AND u.status=0
                AND m.permission IN ('erp:packaging:query','erp:packaging:operations','erp:packaging:update')
             GROUP BY u.id,u.nickname HAVING COUNT(DISTINCT m.permission)=3 ORDER BY u.id
             """,(r,n)->new WebsiteCaseStore.SalesUser(r.getLong(1),r.getString(2)),tenant());
    }
    private static final String SELECT="""
        SELECT t.id,t.locale,t.kind,t.title,t.stage,t.owner_id,u.nickname,
          DATE_FORMAT(t.due,'%Y-%m-%d'),t.revision,DATE_FORMAT(t.last_seen,'%Y-%m-%d %H:%i'),
          DATE_FORMAT(t.last_checked,'%Y-%m-%d %H:%i'),t.present
        FROM erp_packaging_issue t LEFT JOIN system_users u ON u.tenant_id=t.tenant_id AND u.deleted=0 AND u.id=t.owner_id
        WHERE t.tenant_id=? AND t.channel=?
        """;
    private List<Ticket> rows(String suffix,Object... args){
        return db.query(SELECT+suffix,(r,n)->new Ticket(r.getLong(1),r.getString(2),r.getString(3),r.getString(4),
                r.getString(5),r.getObject(6,Long.class),r.getString(7),r.getString(8),r.getInt(9),r.getString(10),
                r.getString(11),r.getBoolean(12),r.getLong(6)==me()),args);
    }
    public Board board(List<String> notices) {
        guard();
        boolean lead=supervisor();
        List<String> warnings=new ArrayList<>(notices);
        List<Ticket> tickets=rows(" ORDER BY (t.stage='closed'),t.due IS NULL,t.due,t.id DESC LIMIT 500",tenant(),mode);
        if(tickets.size()==500)warnings.add("仅显示 500 条，请先处理临期待办。");
        return new Board(tickets,lead?eligible():List.of(),lead,editor(),reviewer(),warnings);
    }
    // The shared review log uses session-local CURRENT_TIMESTAMP; tickets and the UI use UTC.
    public List<Step> history(long id) {
        guard();
        return db.query("""
            SELECT a.action,COALESCE(u.nickname,'运营检查'),
                   DATE_FORMAT(TIMESTAMPADD(SECOND,UNIX_TIMESTAMP(a.created_at),'1970-01-01 00:00:00'),'%Y-%m-%d %H:%i'),a.note
            FROM erp_packaging_review_log a JOIN erp_packaging_issue t ON t.tenant_id=a.tenant_id AND t.id=a.object_id
            LEFT JOIN system_users u ON u.tenant_id=a.tenant_id AND u.deleted=0 AND u.id=a.actor
            WHERE a.tenant_id=? AND t.channel=? AND t.id=? AND a.target='site_issue'
            ORDER BY a.id DESC LIMIT 40
            """,(r,n)->new Step(r.getString(1),r.getString(2),r.getString(3),r.getString(4)),tenant(),mode,id);
    }

    private static final Set<String> SHIPPING = Set.of("mail","exchange","delivery","pause","inbox","offline");
    private Scan inspect(boolean operational) {
        Scan scan=new Scan();
        for(String lang:List.of("en","zh-CN")){
            String label="en".equals(lang)?"英文站":"中文站";
            try {
                var report=bridge.links(lang);
                scan.versions.put(lang,report.revision());
                for(var link:report.issues()) {
                    scan.seen(lang,"link",link.source()+"\0"+link.target(),link.source()+" · "+link.target());
                }
                if(report.total()==report.issues().size())scan.complete(lang,"link");
                else scan.warnings.add(label+"链接过多，仅检查首批，未显示的问题不结案");
                if(report.translations()!=null){
                    for(var row:report.translations()){
                        scan.seen(lang,"translation",row.source()+"\0"+row.field(),row.source()+" · "+row.field()+" · "+row.reason());
                    }
                    if(report.translationTotal()==report.translations().size())scan.complete(lang,"translation");
                    else scan.warnings.add(label+"缺译列表不完整，请修正后复查");
                }else scan.warnings.add(label+"未提供翻译检查结果");
                scan.complete(lang,"content");
            } catch (ServiceException failed){
                if(failed.getCode()!=503)throw failed;
                scan.warnings.add(label+"内容或目录不可用，原有问题继续保留");
                scan.seen(lang,"content","feed","无法核对 WordPress 内容与 ERP 目录");
            }
        }
        if(!operational)return scan;
        for(var status:bridge.health()){
            String lang=status.locale();
            if(!status.online()){
                scan.seen(lang,"offline","web","询盘服务暂时无法连接");
                scan.warnings.add(("en".equals(lang)?"英文站":"中文站")+"投递服务失联");
                continue;
            }
            scan.complete(lang,"offline");
            var s=status.data();
            if(s.paused()||s.mailPaused())scan.seen(lang,"pause","worker","同步或通知已暂停，恢复前请核对积压");
            scan.complete(lang,"pause");
            if(s.inboxPending()>0)scan.seen(lang,"inbox","pending","有待核对的客户来信，请主管打开邮件核对");
            if(s.inboxRejected())scan.seen(lang,"inbox","blocked","收件文件异常，请检查本机隔离目录");
            scan.complete(lang,"inbox");
            for (var a:s.alerts()){
                if(!List.of("mail","delivery","exchange").contains(a.kind()))continue;
                String title=switch (a.kind()){
                    case "mail" -> "mail_bounced".equals(a.code())?"通知邮件退回，请主管核对收件人":"通知邮件发送异常";
                    case "exchange" -> "回复或报价同步异常";
                    default -> "询盘尚未正常进入 ERP";
                };
                scan.seen(lang,a.kind(),a.reference()+"\0"+("mail".equals(a.kind()) ? a.token()/1000000 : 0),
                        title+" · 请在询盘汇总查看详情");
            }
            if(!s.paused() && s.failed()==0 && s.total()==s.connected()){
                scan.complete(lang,"delivery");
                scan.complete(lang,"exchange");
            }
            if(!s.mailPaused() && s.outstandingMail()==0 && s.mailIssues()==0)scan.complete(lang,"mail");
        }
        return scan;
    }

    private long lock() {
        Long version=db.queryForObject("SELECT revision FROM erp_packaging_catalog WHERE tenant_id=? FOR UPDATE",Long.class,tenant());
        return Objects.requireNonNull(version);
    }
    private void log(long id,int revision,String action,String note) {
        db.update("""
              INSERT INTO erp_packaging_review_log(tenant_id,target,object_id,version,action,note,actor)
              VALUES(?,'site_issue',?,?,?,?,?)""",tenant(),id,revision,action,note,me());
    }

    public Board refresh(){
        guard();
        boolean lead=supervisor();
        if(!lead && !editor() && !reviewer())throw new ServiceException(403,"无权发起检查");
        Scan scan=inspect(lead);
        if(!lead)scan.warnings.add("本次仅检查内容，邮件与询盘投递由主管核对。");
        transaction.executeWithoutResult(tx -> {
            long version=lock();
            check(scan.versions.values().stream().allMatch(v->v==version),"目录已变化，请重新检查");
            for(Finding f:scan.findings.values()){
                Long id=db.query("""
                    SELECT id FROM erp_packaging_issue WHERE tenant_id=? AND channel=? AND locale=? AND kind=? AND fingerprint=?
                    """,(r,n)->r.getLong(1),tenant(),mode,f.locale(),f.kind(),f.signature()).stream().findFirst().orElse(null);
                if(id==null){
                    db.update("""
                       INSERT INTO erp_packaging_issue(tenant_id,channel,locale,kind,fingerprint,title,
                           discovered_at,last_seen,last_checked,updated_at)
                       VALUES(?,?,?,?,?,?,UTC_TIMESTAMP(),UTC_TIMESTAMP(),UTC_TIMESTAMP(),UTC_TIMESTAMP())
                       """,tenant(),mode,f.locale(),f.kind(),f.signature(),f.title());
                    log(Objects.requireNonNull(db.queryForObject("SELECT LAST_INSERT_ID()",Long.class)),1,"detect","首次发现");
                }else{
                    Ticket prior=get(id);
                    if ("closed".equals(prior.stage())){
                        db.update("""
                           UPDATE erp_packaging_issue SET stage='open',owner_id=NULL,due=NULL,revision=revision+1,
                           updated_at=UTC_TIMESTAMP() WHERE id=? AND tenant_id=? AND channel=?
                           """,id,tenant(),mode);
                        log(id,prior.revision()+1,"reopen","问题再次出现");
                    }
                    db.update("""
                        UPDATE erp_packaging_issue SET title=?,present=1,last_seen=UTC_TIMESTAMP(),last_checked=UTC_TIMESTAMP()
                        WHERE id=? AND tenant_id=? AND channel=?
                        """,f.title(),id,tenant(),mode);
                }
            }
            record Pending(long id,String locale,String kind,String signature) {}
            var pending=db.query("SELECT id,locale,kind,fingerprint FROM erp_packaging_issue WHERE tenant_id=? AND channel=? AND stage<>'closed'",
                    (r,n)->new Pending(r.getLong(1),r.getString(2),r.getString(3),r.getString(4)),tenant(),mode);
            for(Pending f:pending)if(scan.completed(f.locale(),f.kind()) && !scan.findings.containsKey(f.signature()))
                db.update("UPDATE erp_packaging_issue SET present=0,last_checked=UTC_TIMESTAMP() WHERE tenant_id=? AND channel=? AND id=?",
                        tenant(),mode,f.id());
        });
        return board(scan.warnings);
    }

    private Ticket get(long id) {
        return rows(" AND t.id=?",tenant(),mode,id).stream().findFirst()
                .orElseThrow(()->new ServiceException(404,"待办不存在"));
    }

    public Board change(Update cmd){
        guard();
        boolean lead=supervisor(),edit=editor(),review=reviewer(),verify="verify".equals(cmd.action());
        if(!edit&&!review&&!lead)throw new ServiceException(403,"无权处理运营待办");
        Ticket target=get(cmd.id());
        boolean system=SHIPPING.contains(target.kind());
        if(verify && (!review || (system&&!lead)))throw new ServiceException(403,"该问题需有相应权限的复核人检查");
        Scan scan=verify?inspect(system):null;
        transaction.executeWithoutResult(tx -> {
            long current=lock();
            Ticket ticket=get(cmd.id());
            check(cmd.revision()==ticket.revision()&&!"closed".equals(ticket.stage()),"待办已变化，请刷新后重试");
            String next;
            Long owner=ticket.owner();
            String due=ticket.due(),note=cmd.note().strip();
            check(!note.isEmpty() && note.chars().noneMatch(Character::isISOControl),"请填写单行处理说明");
            boolean submitting="review".equals(ticket.stage());
            if(!"claim".equals(cmd.action())&&!"assign".equals(cmd.action()))
                check(cmd.due()==null && cmd.owner()==null,"请单独进行指派");
            switch(cmd.action()){
                case "claim","assign" -> {
                    boolean assign="assign".equals(cmd.action());
                    check(assign ? lead && cmd.owner()!=null : edit && owner==null && cmd.owner()==null,"请核对负责人或操作权限");
                    owner=assign?cmd.owner():me();
                    long person=owner;
                    check(eligible().stream().anyMatch(u->u.id()==person),"请在本站选择仍有处理权限的同事");
                    try {
                        check(cmd.due()!=null && !LocalDate.parse(cmd.due()).isBefore(LocalDate.now(ZoneOffset.UTC)),"请选择今天或以后的日期");
                    } catch(DateTimeParseException ex){throw new ServiceException(400,"请检查日期");}
                    due=cmd.due();
                    note="负责人 #"+owner+" · 截止 "+due+" · "+note;
                    next="doing";
                }
                case "submit" -> {
                    check(edit && ticket.mine() && "doing".equals(ticket.stage()),"仅当前负责人可提交处理结果");
                    next="review";
                }
                case "return","verify" -> {
                    check(review && submitting && !ticket.mine(),"需由另一名审核员复核已提交的结果");
                    next=verify?"closed":"doing";
                    if(verify){
                        String sig=db.queryForObject("SELECT fingerprint FROM erp_packaging_issue WHERE tenant_id=? AND channel=? AND id=?",
                                String.class,tenant(),mode,ticket.id());
                        check(!scan.findings.containsKey(sig),"问题仍存在，不能结案");
                        check(scan.completed(ticket.locale(),ticket.kind()) &&
                                Objects.equals(scan.versions.get(ticket.locale()),current),
                                "站点不可用、目录变更或相关队列尚未清空，请稍后复核");
                    }
                }
                default -> throw new ServiceException(400,"操作无效");
            }
            int done=db.update("""
                UPDATE erp_packaging_issue SET stage=?,owner_id=?,due=?,revision=revision+1,updated_at=UTC_TIMESTAMP(),
                   present=IF(?,0,present),last_checked=IF(?,UTC_TIMESTAMP(),last_checked)
                WHERE tenant_id=? AND channel=? AND id=? AND revision=?
                """,next,owner,due,verify,verify,tenant(),mode,ticket.id(),ticket.revision());
            check(done==1,"待办已被其他人更新");
            log(ticket.id(),ticket.revision()+1,cmd.action(),note);
        });
        return board(List.of());
    }
}
