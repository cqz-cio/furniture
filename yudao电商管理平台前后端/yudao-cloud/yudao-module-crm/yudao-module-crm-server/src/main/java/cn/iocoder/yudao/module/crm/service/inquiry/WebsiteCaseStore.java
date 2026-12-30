package cn.iocoder.yudao.module.crm.service.inquiry;

import cn.hutool.crypto.digest.DigestUtil;
import cn.iocoder.yudao.module.crm.controller.admin.clue.vo.CrmClueRespVO.WebsiteProgress;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.crm.api.inquiry.CrmWebsiteCaseApi.Update;
import cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseFlow.State;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.*;

import static cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseFlow.require;

/** Dedicated tenant-scoped storage. All mutation paths lock the parent clue before reading the version. */
@Repository
public class WebsiteCaseStore {
    @Resource private JdbcTemplate jdbc;
    @Resource private ObjectMapper json;

    public record Clue(long id, String reference, String site, String locale, String type, long owner) {}
    public record Case(Clue clue, int version, int ack, State state, String snapshot) {}
    public record SalesUser(long id, String name) {}
    public record Event(int version, String kind, String actor, long createdAt, Map<String,Object> content) {}

    static long tenant() {
        return TenantContextHolder.getRequiredTenantId();
    }

    static ServiceException missing() {
        return new ServiceException(404, "询盘不存在或无权读取");
    }

    String encode(Object object) {
        try {
            return json.writeValueAsString(object);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize case", e);
        }
    }

    State state(String data) {
        try {
            return json.readValue(data, State.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot load case state", e);
        }
    }

    Map<String,Object> decode(String data) {
        try {
            return json.readValue(data, new TypeReference<Map<String,Object>>() {});
        } catch (JsonProcessingException e) {
            throw new ServiceException(400, "询盘数据格式有误");
        }
    }

    Clue lock(long id) {
        return jdbc.query("""
                SELECT id, external_inquiry_id, inquiry_site, locale, inquiry_type, owner_user_id
                FROM crm_clue WHERE tenant_id=? AND id=? AND deleted=0 AND inquiry_site <> '' FOR UPDATE
                """, (r,n) -> new Clue(r.getLong(1),r.getString(2),r.getString(3),r.getString(4),
                r.getString(5),r.getLong(6)), tenant(), id).stream().findFirst().orElseThrow(WebsiteCaseStore::missing);
    }

    Case find(Clue clue, String original) {
        List<Case> rows = jdbc.query("""
                SELECT version, acknowledged_version, state_json, request_snapshot FROM crm_website_case
                WHERE tenant_id=? AND clue_id=? AND site_key=? AND external_id=? AND locale=?
                """, (r,n) -> new Case(clue, r.getInt(1),r.getInt(2),state(r.getString(3)),r.getString(4)),
                tenant(), clue.id, clue.site, clue.reference, clue.locale);
        if (!rows.isEmpty()) {
            Case existing = rows.get(0);
            require(original == null || original.equals(existing.snapshot), "已保存的询盘原件不可覆盖");
            return existing;
        }
        require(original != null, "网站原件尚未同步，请稍后刷新");
        Map<String,Object> snapshot = decode(original);
        require(snapshot != null && snapshot.get("lines") instanceof List && snapshot.get("files") instanceof List
                && snapshot.get("brief") instanceof Map && snapshot.get("receivedAt") instanceof Number
                && clue.type.equals(snapshot.get("purpose")), "网站询盘内容不匹配");
        State state = new State();
        jdbc.update("""
                INSERT INTO crm_website_case(tenant_id,clue_id,site_key,external_id,locale,request_snapshot,state_json)
                VALUES(?,?,?,?,?,?,?)
                """, tenant(),clue.id,clue.site,clue.reference,clue.locale,original,encode(state));
        return new Case(clue,0,0,state,original);
    }

    List<SalesUser> salesUsers() {
        return jdbc.query("""
                SELECT DISTINCT u.id,u.nickname FROM system_users u
                  JOIN system_user_role ur ON ur.tenant_id=u.tenant_id AND ur.user_id=u.id AND ur.deleted=0
                  JOIN system_role r ON r.id=ur.role_id AND r.tenant_id=u.tenant_id AND r.deleted=0 AND r.status=0
                  JOIN system_role_menu rm ON rm.tenant_id=u.tenant_id AND rm.role_id=r.id AND rm.deleted=0
                  JOIN system_menu m ON m.id=rm.menu_id AND m.deleted=0 AND m.status=0
                WHERE u.tenant_id=? AND u.deleted=0 AND u.status=0
                    AND m.permission IN ('crm:inquiry:handle','crm:clue:query')
                GROUP BY u.id,u.nickname HAVING COUNT(DISTINCT m.permission)=2 ORDER BY u.id
                """, (r,n)->new SalesUser(r.getLong(1),r.getString(2)),tenant());
    }

    SalesUser user(long id) {
        return jdbc.query("SELECT id,nickname FROM system_users WHERE tenant_id=? AND id=? AND status=0 AND deleted=0",
                (r,n)->new SalesUser(r.getLong(1),r.getString(2)),tenant(),id)
                .stream().findFirst().orElseThrow(WebsiteCaseStore::missing);
    }

    String fingerprint(Object request) {
        return DigestUtil.sha256Hex(encode(request));
    }

    boolean duplicate(Case data, String key, String hash) {
        List<String> hashes = jdbc.queryForList("""
                SELECT request_hash FROM crm_website_case_event
                WHERE tenant_id=? AND clue_id=? AND request_key=?
                """, String.class,tenant(),data.clue.id,key);
        if (hashes.isEmpty()) return false;
        require(hash.equals(hashes.get(0)), "重复操作的内容与原请求不符，请刷新");
        return true;
    }

    Case append(Case data, String key, String hash, SalesUser actor, String kind, long createdAt,
                Map<String,Object> privateFields, Map<String,Object> publicFields) {
        int version = data.version + 1;
        jdbc.update("""
                INSERT INTO crm_website_case_event(tenant_id,clue_id,version,request_key,request_hash,actor_id,
                    actor_name,action,payload,buyer_payload,created_at) VALUES(?,?,?,?,?,?,?,?,?,?,?)
                """,tenant(),data.clue.id,version,key,hash,actor == null ? null : actor.id,
                actor == null ? "买家" : actor.name,kind,encode(privateFields),
                publicFields == null ? null : encode(publicFields),createdAt);
        int n = jdbc.update("""
                UPDATE crm_website_case SET version=?,state_json=?
                WHERE tenant_id=? AND clue_id=? AND version=?
                """,version,encode(data.state),tenant(),data.clue.id,data.version);
        require(n==1,"记录已变更，请刷新");
        return new Case(data.clue,version,data.ack,data.state,data.snapshot);
    }

    // Only list rows already authorized by the CRM page query. Do not fetch private payloads.
    public Map<Long, WebsiteProgress> progress(Collection<Long> ids) {
        Map<Long, WebsiteProgress> result = new HashMap<>();
        if (ids.isEmpty()) return result;
        List<Object> parameters = new ArrayList<>();
        parameters.add(tenant());
        parameters.addAll(ids);
        String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
        jdbc.query("""
                SELECT c.clue_id, c.state_json, c.version, c.acknowledged_version,
                    (SELECT e.action FROM crm_website_case_event e
                     WHERE e.tenant_id=c.tenant_id AND e.clue_id=c.clue_id
                       AND e.action IN ('reply','email','quote_emailed','share','buyer_followup')
                     ORDER BY e.version DESC LIMIT 1) AS communication
                FROM crm_website_case c WHERE c.tenant_id=? AND c.clue_id IN (
                """ + placeholders + ")", row -> {
            State s = state(row.getString(2));
            result.put(row.getLong(1), new WebsiteProgress(s.getOwnerName(),s.getStatus(),
                    row.getString(5),row.getInt(3)==row.getInt(4)));
        }, parameters.toArray());
        return result;
    }

    List<Event> timeline(Case data) {
        return jdbc.query("""
                SELECT version,action,actor_name,created_at,payload FROM crm_website_case_event
                WHERE tenant_id=? AND clue_id=? ORDER BY version DESC
                """, (r,n)->new Event(r.getInt(1),r.getString(2),r.getString(3),r.getLong(4),decode(r.getString(5))),
                tenant(),data.clue.id);
    }

    List<Update> published(Case data, int after) {
        return jdbc.query("""
                SELECT version,created_at,action,buyer_payload FROM crm_website_case_event
                WHERE tenant_id=? AND clue_id=? AND version>? AND buyer_payload IS NOT NULL ORDER BY version
                """, (r,n)->new Update(r.getInt(1),r.getLong(2),r.getString(3),decode(r.getString(4))),
                tenant(),data.clue.id,after);
    }

    void acknowledge(Case data,int after) {
        if (after > data.ack) {
            jdbc.update("""
                    UPDATE crm_website_case SET acknowledged_version=? WHERE tenant_id=? AND clue_id=?
                    """, after,tenant(),data.clue.id);
        }
    }

    void updateOwner(Clue clue, long user) {
        int n = jdbc.update("UPDATE crm_clue SET owner_user_id=? WHERE tenant_id=? AND id=? AND owner_user_id=? AND deleted=0",
                user, tenant(), clue.id, clue.owner);
        require(n==1, "负责人已变更");
    }

    void customerMessage(Clue clue) {
        jdbc.update("""
                UPDATE crm_clue SET process_status=0,processed_at=NULL
                WHERE tenant_id=? AND id=? AND deleted=0
                """, tenant(),clue.id);
    }

    void reflect(Case data, WebsiteCaseFlow.Command cmd, long actorId) {
        State s = data.state;
        Integer stage = switch(cmd.getAction()) {
            case "check" -> 10;
            case "quote", "share" -> 20;
            case "proof" -> 30;
            case "confirm" -> 40;
            case "won" -> 50;
            case "lost" -> 60;
            default -> null;
        };
        boolean finished = s.getOutcome() != null || "closed".equals(s.getStatus());
        // Operational status, conversion, quote visibility and actual email are independent facts.
        if (!"assign".equals(cmd.getAction())) {
            jdbc.update("""
                    UPDATE crm_clue SET process_status=?,processed_at=IF(?,CURRENT_TIMESTAMP,NULL),
                        sales_stage=COALESCE(?,sales_stage),contact_next_time=?,updater=?
                    WHERE tenant_id=? AND id=? AND deleted=0
                    """,finished?20:10,finished,stage,
                    s.getNextAt() == null ? null : new java.sql.Timestamp(s.getNextAt()),Long.toString(actorId),tenant(),data.clue.id);
        }
        if ("email".equals(cmd.getAction()) || "quote_emailed".equals(cmd.getAction())) {
            java.sql.Timestamp sent = new java.sql.Timestamp(cmd.getSentAt());
            jdbc.update("""
                    UPDATE crm_clue SET first_response_at=LEAST(COALESCE(first_response_at,?),?),follow_up_status=1
                    WHERE tenant_id=? AND id=? AND deleted=0
                    """,sent,sent,tenant(),data.clue.id);
        }
    }
}
