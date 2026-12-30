package cn.iocoder.yudao.module.erp.service.packaging;

import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static cn.iocoder.yudao.module.erp.service.packaging.PackagingReviewService.*;

/** Internal follow-up events only. These never grant rights, approve evidence or change publication. */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "yudao.packaging-operations.enabled", havingValue = "true")
public class PackagingFollowUps {
    private final PackagingReviewService reviews;
    private final JdbcTemplate db;

    public record Change(@NotNull @Pattern(regexp="item|file") String type, @Positive long id,
                         @Positive int version, @PositiveOrZero long previous,
                         @NotNull @Pattern(regexp="claim|submit|return|verify") String action,
                         @Pattern(regexp="[0-9]{4}-[0-9]{2}-[0-9]{2}") String due,
                         @NotBlank @Size(max=300) String note) {}
    public record Entry(long eventId, String type, long id, int version, String action, String note,
                        long owner, String name, String due, long actor, String stamp, boolean mine) {}
    private static final String READ = """
            SELECT e.id,e.target,e.object_id,e.version,e.action,
                   JSON_UNQUOTE(JSON_EXTRACT(e.note,'$.text')),
                   JSON_UNQUOTE(JSON_EXTRACT(e.note,'$.owner')),u.nickname,
                   JSON_UNQUOTE(JSON_EXTRACT(e.note,'$.due')),e.actor,
                   DATE_FORMAT(e.created_at,'%Y-%m-%d %H:%i')
            FROM erp_packaging_review_log e
            LEFT JOIN system_users u ON u.tenant_id=e.tenant_id AND u.deleted=0 AND u.id=CAST(
              JSON_UNQUOTE(JSON_EXTRACT(IF(JSON_VALID(e.note),e.note,'{}'),'$.owner')) AS UNSIGNED)
            WHERE e.tenant_id=? AND e.target IN ('item_task','file_task')
            """;

    private List<Entry> query(String where,Object... args) {
        long me=actor();
        return db.query(READ + where,(r,i) -> new Entry(r.getLong(1),r.getString(2).replace("_task",""),
                r.getLong(3),r.getInt(4),r.getString(5),r.getString(6),r.getLong(7),r.getString(8),
                r.getString(9),r.getLong(10),r.getString(11),me==r.getLong(7)),args);
    }

    public List<Entry> open() {
        return query("""
                AND e.action<>'verify' AND NOT EXISTS (
                    SELECT 1 FROM erp_packaging_review_log n WHERE n.tenant_id=e.tenant_id
                    AND n.target=e.target AND n.object_id=e.object_id AND n.id>e.id)
                ORDER BY e.id DESC""",reviews.tenant());
    }

    public List<Entry> history(String type,long id) {
        check(("item".equals(type)||"file".equals(type)) && id>0,"请核对跟进对象");
        return query(" AND e.target=? AND e.object_id=? ORDER BY e.id DESC LIMIT 30",reviews.tenant(),type+"_task",id);
    }

    static boolean review(String action) {
        return "return".equals(action) || "verify".equals(action);
    }

    static void validate(Change change,Entry last,long me,LocalDate today,boolean reviewer) {
        check(review(change.action())==reviewer,"请使用对应的跟进或复核入口");
        check(change.previous()==(last==null?0:last.eventId()),"跟进状态已变化，请刷新");
        check(!change.note().isBlank() && change.note().chars().noneMatch(Character::isISOControl),
                "请用单行文字填写处理说明");
        if ("claim".equals(change.action())) {
            check(last==null || "verify".equals(last.action()),"已有负责人，请刷新");
            try {
                check(change.due()!=null && !LocalDate.parse(change.due()).isBefore(today),"请选择今天或以后的截止日期");
            } catch (java.time.DateTimeException invalid) {
                check(false,"请核对截止日期");
            }
            return;
        }
        check(change.due()==null,"跟进中不可修改截止日期");
        check(last!=null && !"verify".equals(last.action()),"请先认领待办");
        if (reviewer) {
            check("submit".equals(last.action()) && last.owner()!=me,"需由另一名审核员复核处理结果");
            check("return".equals(change.action()) || last.version()==change.version(),"商品已变更，请先退回重新处理");
        } else {
            check("submit".equals(change.action()) && last.owner()==me && !"submit".equals(last.action()),
                    "仅负责人可以提交处理结果");
        }
    }

    @Transactional(rollbackFor=Exception.class)
    public void change(Change change,boolean reviewer) {
        reviews.lockCatalog();
        long tenant=reviews.tenant(),me=actor();
        String sql="file".equals(change.type()) ?
            "SELECT COUNT(*) FROM erp_packaging_document WHERE tenant_id=? AND id=? AND version=?" :
            "SELECT COUNT(*) FROM erp_packaging_variant WHERE tenant_id=? AND product_id=? AND spec_version=?";
        check(Integer.valueOf(1).equals(db.queryForObject(sql,Integer.class,tenant,change.id(),change.version())),
                "请刷新后核对商品或资料的版本");
        List<Entry> events=history(change.type(),change.id());
        Entry last=events.isEmpty()?null:events.get(0);
        validate(change,last,me,LocalDate.now(ZoneOffset.UTC),reviewer);
        boolean claim="claim".equals(change.action());
        db.update("""
                INSERT INTO erp_packaging_review_log(tenant_id,target,object_id,version,action,note,actor)
                VALUES(?,?,?,?,?,JSON_OBJECT('text',?,'owner',?,'due',?),?)""",
                tenant,change.type()+"_task",change.id(),change.version(),change.action(),change.note().strip(),
                claim?me:last.owner(),claim?change.due():last.due(),me);
    }
}
