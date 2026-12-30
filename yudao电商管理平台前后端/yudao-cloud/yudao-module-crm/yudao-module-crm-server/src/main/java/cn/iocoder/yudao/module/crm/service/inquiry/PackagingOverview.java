package cn.iocoder.yudao.module.crm.service.inquiry;

import cn.iocoder.yudao.module.crm.api.inquiry.PackagingChannel;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;

import static cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseStore.tenant;

/** The CRM is authoritative for the cohort, revisions, ownership and outcomes.
 * A disconnected reader affects only the website data, never the sales totals. */
@Service
@ConditionalOnProperty(name = "yudao.packaging-operations.enabled", havingValue = "true")
public class PackagingOverview {
    @org.springframework.beans.factory.annotation.Value("${yudao.packaging-operations.channel:lab}")
    private String packagingMode = "lab";
    @org.springframework.beans.factory.annotation.Value("${yudao.packaging-catalog.publication-enabled:false}")
    private boolean publication;
    @Value("${yudao.website-inquiry.sites.packaging.tenant-id:0}") private long owner;
    @Resource private WebsiteDeliveryBridge bridge;
    @Resource private WebsiteCaseService cases;
    @Resource private WebsiteCaseStore store;
    @Resource private ObjectMapper json;
    @Resource private JdbcTemplate jdbc;

    public record Report(String start, String end, List<Inquiry> inquiries, List<JsonNode> sites) {}
    public record Inquiry(long id, String reference, String locale, String purpose, long received,
                          long ownerId, String agent, String status, boolean awaiting, boolean linked,
                          List<String> items, int publications, Long firstReplyMs,
                          String outcome, String currency, String amount,
                          String source, String medium, String campaign, String landing) {}

    public Report report(int days) {
        if (owner < 2 || tenant()!=owner || !cases.canAssign()) throw new ServiceException(403,"无权查看本站统计");
        PackagingChannel channel = PackagingChannel.of(packagingMode,owner,publication);
        if (!Set.of(1,7,30).contains(days)) throw new ServiceException(400,"不支持的日期范围");
        LocalDate end = LocalDate.now(ZoneOffset.UTC);
        LocalDate start = end.minusDays(days-1L);
        long from=start.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        long until=end.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        // One row per clue, regardless of lines, quote versions, replies or reminder retries.
        List<Inquiry> records = jdbc.query("""
                SELECT a.id,a.external_inquiry_id,a.locale,a.inquiry_type,c.state_json,
                 COALESCE(CAST(JSON_UNQUOTE(JSON_EXTRACT(c.request_snapshot,'$.receivedAt')) AS UNSIGNED),
                          UNIX_TIMESTAMP(a.create_time)*1000) received,
                 JSON_EXTRACT(c.request_snapshot,'$.lines[*].variant_id') items,
                 JSON_UNQUOTE(JSON_EXTRACT(c.request_snapshot,'$.brief.reference_id')) ref_item,
                 o.result,o.currency,o.subtotal,
                 a.utm_source,a.utm_medium,a.utm_campaign,a.source_page,
                 (SELECT COUNT(*) FROM crm_website_case_event e WHERE e.tenant_id=a.tenant_id
                    AND e.clue_id=a.id AND e.action='share' AND e.buyer_payload IS NOT NULL) publications,
                 (SELECT MIN(CASE WHEN e.action='reply' THEN e.created_at ELSE
                          CAST(JSON_UNQUOTE(JSON_EXTRACT(e.payload,'$.sentAt')) AS UNSIGNED) END)
                    FROM crm_website_case_event e WHERE e.tenant_id=a.tenant_id AND e.clue_id=a.id
                    AND e.action IN ('reply','email','quote_emailed')) first_reply
                FROM crm_clue a LEFT JOIN crm_website_case c ON c.tenant_id=a.tenant_id AND c.clue_id=a.id
                  AND c.site_key=CAST(a.inquiry_site AS BINARY) AND c.external_id=CAST(a.external_inquiry_id AS BINARY)
                LEFT JOIN crm_website_outcome o ON o.tenant_id=a.tenant_id AND o.clue_id=a.id
                WHERE a.tenant_id=? AND a.deleted=0 AND a.inquiry_site='packaging'
                  AND a.test_data=? AND a.locale IN ('zh-CN','en') AND a.external_inquiry_id REGEXP ?
                HAVING received>=? AND received<? ORDER BY received DESC,a.id DESC
                """,(r,i)->{
                String raw = r.getString("state_json");
                WebsiteCaseFlow.State state = raw==null ? new WebsiteCaseFlow.State() : store.state(raw);
                long stamp = r.getBigDecimal("received").longValueExact();
                BigDecimal reply = r.getBigDecimal("first_reply");
                String result = r.getString("result");
                boolean won = "won".equals(result);
                return new Inquiry(r.getLong("id"),r.getString("external_inquiry_id"),r.getString("locale"),
                        r.getString("inquiry_type"),stamp,state.getOwnerId()==null?0L:state.getOwnerId(),state.getOwnerName(),
                        state.getStatus(),state.isAwaitingReply(),raw!=null,
                        items(r.getString("items"),r.getString("ref_item")),r.getInt("publications"),
                        reply==null?null:Math.max(0L,reply.longValueExact()-stamp),result,
                        won?r.getString("currency"):null,won&&r.getBigDecimal("subtotal")!=null?
                        r.getBigDecimal("subtotal").toPlainString():null,
                        r.getString("utm_source"),r.getString("utm_medium"),r.getString("utm_campaign"),r.getString("source_page"));
                },owner,channel.test(),channel.pattern(),from,until);
        return new Report(start.toString(),end.toString(),records,List.of(bridge.metrics("zh-CN",days),bridge.metrics("en",days)));
    }

    private List<String> items(String lines, String ref) {
        Set<String> keys = new LinkedHashSet<>();
        try {
            if (lines!=null) json.readTree(lines).forEach(n->{ if (n.isTextual()) keys.add(n.asText()); });
        } catch (IOException e) {
            throw new ServiceException(422,"无法读取历史询盘商品索引");
        }
        if (ref!=null && !ref.isBlank() && !"null".equals(ref)) keys.add(ref);
        return List.copyOf(keys);
    }
}
