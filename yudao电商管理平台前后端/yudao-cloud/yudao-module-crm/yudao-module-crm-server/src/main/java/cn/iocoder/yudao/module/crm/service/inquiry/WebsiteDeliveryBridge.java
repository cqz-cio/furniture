package cn.iocoder.yudao.module.crm.service.inquiry;

import cn.iocoder.yudao.module.crm.api.inquiry.PackagingChannel;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;
import static cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseStore.tenant;

/** Optional Packaging Lab connector. Browsers never receive the shared key or choose a host or a port. */
@Component
public class WebsiteDeliveryBridge {
    @org.springframework.beans.factory.annotation.Value("${yudao.packaging-operations.channel:lab}")
    private String packagingMode = "lab";
    @Value("${yudao.website-inquiry.local-operations-secret:}") private String secret;
    @Value("${yudao.website-inquiry.sites.packaging.tenant-id:0}") private long configuredTenant;
    @Value("${yudao.packaging-catalog.publication-enabled:false}") private boolean publication;
    @Resource private WebsiteCaseService cases;
    @Resource private ObjectMapper json;
    public record Alert(String reference, String locale, String kind, String code, long token, String created, boolean retryable) {}
    public record Site(String locale, int total, int received, int connected, int failed, int mailIssues, boolean paused, List<Alert> alerts,
                       boolean mailPaused, int outstandingMail, int inboxPending, boolean inboxRejected) {}
    public record Status(String locale, boolean online, Site data) {}
    public record Retry(@NotNull @Pattern(regexp="zh-CN|en") String locale,
                        @NotNull @Pattern(regexp="(?:DEMO|RFQ)-[0-9A-F]{12}") String reference,
                        @NotNull @Pattern(regexp="delivery|exchange|mail") String kind,
                        @NotNull @PositiveOrZero Long token) {}

    private boolean enabled() {
        return secret.length()>=24 && configuredTenant>0 && tenant()==configuredTenant && cases.canAssign();
    }

    public List<Status> health() {
        if (!enabled()) return List.of();
        return List.of(one("zh-CN"),one("en"));
    }

    private Status one(String locale) {
        try {
            Site site = json.readValue(request(locale,null),Site.class);
            if (locale.equals(site.locale()) && site.alerts()!=null) return new Status(locale,true,site);
        } catch (IOException | ServiceException ignored) {
            // A failed check is not an empty queue.
        }
        return new Status(locale,false,null);
    }

    public boolean retry(Retry retry) {
        if (!enabled()) throw new ServiceException(403,"仅本站主管可重新投递");
        try {
            if (json.readTree(request(retry.locale(),retry)).path("queued").asBoolean(false)) return true;
        } catch (IOException ignored) {
            // The request may already have reached the website. Refresh before another attempt.
        }
        throw new ServiceException(503,"未能核实补送结果，请先刷新投递状态");
    }

    public com.fasterxml.jackson.databind.JsonNode metrics(String locale, int days) {
        if (!enabled()) throw new ServiceException(403, "未启用包装运营统计");
        if (days != 1 && days != 7 && days != 30) throw new ServiceException(400, "统计时间范围不正确");
        try {
            var data = json.readTree(request(locale, null, days));
            if (data != null && locale.equals(data.path("locale").asText()) && data.path("trend").isArray()
                    && data.path("traffic").isArray() && data.path("sources").isArray()
                    && data.path("items").isArray() && data.path("mail").isArray()) return data;
        } catch (IOException | ServiceException ignored) {
            // An unavailable website must not turn missing readership into zero.
        }
        return json.createObjectNode().put("locale", locale).put("offline", true);
    }

    private byte[] request(String locale, Retry retry) throws IOException {
        return request(locale, retry, 0);
    }

    public record LinkIssue(String source,String target,String fallback) {}
    public record TranslationCheck(String source,String field,String reason) {}
    public record LinkReport(String locale,long revision,int checked,int total,List<LinkIssue> issues,
                             Integer translationTotal,List<TranslationCheck> translations) {}

    /** This operation is read-only, for product operations roles. No CRM assignment rights are required or granted. */
    public LinkReport links(String locale) {
        if (!publication || secret.length()<24 || configuredTenant<2 || tenant()!=configuredTenant || getLoginUserId()==null)
            throw new ServiceException(403,"尚未为该租户启用商品链接检查");
        try {
            var report=json.readValue(request(locale,null,0,true),LinkReport.class);
            if (report!=null && locale.equals(report.locale()) && report.revision()>=0 && report.checked()>=0
                    && report.total()>=0 && report.total()<=report.checked() && report.issues()!=null
                    && report.issues().size()==Math.min(report.total(),100)
                    && ((report.translationTotal()==null && report.translations()==null)
                      || (report.translationTotal()!=null && report.translationTotal()>=0 && report.translations()!=null
                      && report.translations().size()==Math.min(100,report.translationTotal())))) return report;
        } catch (IOException unavailable) {
            // An unreachable origin is never a clean audit.
        }
        throw new ServiceException(503,"未能核对该站链接，请检查网站、ERP 目录和 WordPress 连接后重试");
    }

    private byte[] request(String locale,Retry retry,int days) throws IOException {
        return request(locale,retry,days,false);
    }

    public record Incoming(long id,String received,String sender,String subject,String body,String reason) {}
    public record Inbox(String locale,int total,List<Incoming> rows) {}
    public record Decide(@NotNull @Pattern(regexp="zh-CN|en") String locale, @Positive long id,
                         @NotNull @Pattern(regexp="link|dismiss") String action,
                         @NotNull @Size(max=32) String reference, @NotBlank @Size(max=180) String note) {}

    public Inbox inbox(String locale,Decide input) {
        if (!publication || !enabled()) throw new ServiceException(403,"仅本站主管可以核对邮件");
        if (!List.of("en","zh-CN").contains(locale)) throw new ServiceException(400,"站点语言不正确");
        if (input!=null && (!locale.equals(input.locale()) || ("link".equals(input.action())
                ? !PackagingChannel.of(packagingMode,configuredTenant,true).matches(input.reference())
                : !input.reference().isEmpty()))) throw new ServiceException(400,"请核对原询盘编号");
        try {
            Inbox result=json.readValue(request(locale,null,0,false,true,input),Inbox.class);
            if (locale.equals(result.locale()) && result.rows()!=null && result.rows().size()<=25
                    && result.total()>=result.rows().size()) return result;
        } catch (IOException ignored) {
            // Do not retry an ambiguous decision without first checking the inbox.
        }
        throw new ServiceException(503,"未能读取该站邮件，请刷新后再处理");
    }

    private byte[] request(String locale, Retry retry, int days, boolean links) throws IOException {
        return request(locale,retry,days,links,false,null);
    }

    private byte[] request(String locale, Retry retry, int days, boolean links,boolean mail,Decide decision) throws IOException {
        PackagingChannel channel = PackagingChannel.of(packagingMode, configuredTenant, publication);
        if (retry != null && !channel.matches(retry.reference())) {
            throw new ServiceException(400,"请核对本站询盘编号");
        }
        int port = channel.port(locale,publication);
        String path = "/internal/erp/deliveries" + (retry==null?"":"/"+retry.reference()+"/retry");
        if (links) path += "/links";
        if (mail) path += "/inbox";
        if (days != 0) path += "/metrics?days=" + days;
        HttpURLConnection conn = (HttpURLConnection) URI.create("http://127.0.0.1:"+port+path)
                .toURL().openConnection(Proxy.NO_PROXY);
        try {
            conn.setConnectTimeout(1200);
            conn.setReadTimeout(links ? 9500 : 2300);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("X-Operations-Key",secret);
            conn.setRequestProperty("X-ERP-Actor",String.valueOf(getLoginUserId()));
            conn.setRequestProperty("X-ERP-Tenant",String.valueOf(tenant()));
            conn.setRequestProperty("X-ERP-Locale",locale);
            if (retry!=null || decision!=null) {
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type","application/json");
                try (var out=conn.getOutputStream()) {
                    Object payload=decision!=null ? Map.of("id",decision.id(),"action",decision.action(),
                            "reference",decision.reference(),"note",decision.note()) : Map.of("kind",retry.kind(),"token",retry.token());
                    out.write(json.writeValueAsBytes(payload));
                }
            }
            if (conn.getResponseCode()==409) throw new ServiceException(409, mail ? "邮件已处理或与原询盘不匹配，请刷新核对" : "状态已变化，请刷新后再查看");
            if (conn.getResponseCode()!=200) throw new IOException("Delivery status unavailable");
            try (var in=conn.getInputStream()) {
                int limit = days == 0 && !mail && !links ? 131072 : 4 * 1024 * 1024;
                byte[] bytes = in.readNBytes(limit + 1);
                if (bytes.length > limit) throw new IOException("Response exceeds configured limit");
                return bytes;
            }
        } finally {
            conn.disconnect();
        }
    }
}
