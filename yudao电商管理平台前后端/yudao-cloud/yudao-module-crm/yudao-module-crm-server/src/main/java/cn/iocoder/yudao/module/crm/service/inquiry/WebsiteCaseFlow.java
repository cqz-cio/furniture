package cn.iocoder.yudao.module.crm.service.inquiry;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import jakarta.validation.constraints.*;
import lombok.Data;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Objects;
import java.util.Set;

/** Domain rules for the dedicated website sales desk. Never serialize a private draft to the buyer. */
public final class WebsiteCaseFlow {
    private WebsiteCaseFlow() {}

    @Data
    public static class Command {
        @NotBlank @Pattern(regexp="[A-Za-z0-9_-]{12,72}") private String requestId;
        @NotNull @Min(0) private Integer version;
        @NotBlank @Size(max=32) private String action;
        private Long ownerId;
        private Long nextAt;
        @Size(max=4000) private String note;
        @Size(max=2400) private String reply;
        @Size(max=500) private String nextStep;
        private Long sentAt;
        private Boolean sent;
        private Integer quoteVersion;
        @Size(max=3) private String currency;
        @Size(max=10) private String validUntil;
        @Size(max=2400) private String terms;
        @Size(max=2400) private String buyerTerms;
        @Size(max=400) private String sampleFee;
        @Size(max=400) private String shippingTerms;
        @Size(max=400) private String sampleTiming;
        @Size(max=180) private String approver;
        @Size(max=100) private String fileId;
        @JsonInclude(JsonInclude.Include.NON_NULL) @jakarta.validation.Valid @Size(max=100)
        private List<WebsitePricing.Input> items;
        @JsonInclude(JsonInclude.Include.NON_NULL) private Long customerId;
        @JsonInclude(JsonInclude.Include.NON_NULL) @Size(max=200) private String company;
        @JsonInclude(JsonInclude.Include.NON_NULL) @Size(max=200) private String contactName;
        @JsonInclude(JsonInclude.Include.NON_NULL) @Size(max=24) private String lossReason;
    }

    @Data
    public static class State {
        private String status = "submitted";
        private String beforeHold;
        private Long ownerId;
        private String ownerName;
        private int spec;
        private int quote;
        private int pricedLines;
        private Integer activeQuote;
        private int proof;
        private Integer activeProof;
        private Integer confirmedQuote;
        private Integer confirmedProof;
        private Integer sampleConfirmed;
        private Integer publishedQuote;
        private Integer emailedQuote;
        private Long nextAt;
        private String currency;
        private String validUntil;
        private Map<String,String> sampleTerms;
        private Long customerId;
        private Long contactId;
        private String outcome;
        private String lossReason;
        private Long finishedAt;
        private Long buyerMessageAt;
        private boolean awaitingReply;
    }

    public record Change(Map<String,Object> internal, Map<String,Object> buyer) {}

    static void require(boolean ok, String reason) {
        if (!ok) throw new ServiceException(409, reason);
    }

    static String required(String text, String label) {
        if (text == null || text.isBlank()) throw new ServiceException(400, "请填写" + label);
        return text.strip();
    }

    static void verifyDate(String date, LocalDate today) {
        try {
            require(!LocalDate.parse(required(date, "有效期")).isBefore(today), "报价已过期，请重新报价");
        } catch (DateTimeParseException e) {
            throw new ServiceException(400, "请填写正确的日期");
        }
    }

    private static void verifyQuote(State s, Command c, LocalDate today) {
        require(s.activeQuote != null && s.activeQuote.equals(c.quoteVersion), "报价版本已变更，请刷新后重试");
        verifyDate(s.validUntil, today);
    }

    // This operation is separate from sending mail. Recording a sent email always needs explicit attestation.
    private static void email(Command c, long receivedAt, long now, Map<String,Object> event) {
        require(Boolean.TRUE.equals(c.sent) && c.sentAt != null && c.sentAt >= receivedAt && c.sentAt <= now,
                "请确认已发信，发信时间须在询盘提交与当前时间之间");
        event.put("sentAt", c.sentAt);
    }

    public static Change apply(State s, Command c, boolean sample, long receivedAt, long now) {
        Map<String,Object> detail = new LinkedHashMap<>();
        Map<String,Object> buyer = null;
        LocalDate today = Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate();
        if (s.outcome != null) {
            require(Set.of("assign","reply","email").contains(c.action)
                    || ("won".equals(s.outcome) && "produce".equals(c.action)), "已登记销售结果，不能重复或覆盖");
        }
        boolean open = !Set.of("hold","closed","in_production").contains(s.status);
        if (!Set.of("assign","resume","close","note","done","won","lost","customer").contains(c.action)
                && !(s.outcome != null && Set.of("email","reply").contains(c.action))) {
            require(open, "请先核对当前处理阶段");
        }
        if (!"assign".equals(c.action)) require(s.ownerId != null, "请先分派业务员");
        switch (c.action) {
            case "assign" -> {
                require((!"closed".equals(s.status) || s.outcome != null) && c.ownerId != null && c.ownerId > 0
                        && !c.ownerId.equals(s.ownerId), "请选择新的业务员");
                s.ownerId = c.ownerId;
                detail.put("ownerId", s.ownerId);
            }
            case "note" -> {
                require(!"closed".equals(s.status), "询盘已关闭");
                detail.put("note", required(c.note, "跟进内容"));
                require(c.nextAt != null && c.nextAt > now && c.nextAt < now + 3660L*86400000, "请选择未来的跟进时间");
                s.nextAt = c.nextAt;
                detail.put("nextAt", s.nextAt);
            }
            case "customer" -> {
                require(!"closed".equals(s.status) && s.customerId == null, "已关联客户或询盘已关闭");
                require(c.customerId == null || c.customerId > 0, "请选择有效的客户");
                if (c.customerId == null) required(c.company,"客户名称");
                required(c.contactName,"联系人姓名");
            }
            case "done" -> {
                require(s.nextAt != null, "没有待完成的跟进计划");
                detail.put("note", required(c.note,"跟进结果"));
                detail.put("completedPlan", s.nextAt);
                s.nextAt = null;
            }
            case "won", "lost" -> {
                require(!"closed".equals(s.status), "已关闭的询盘不能登记销售结果");
                boolean won = "won".equals(c.action);
                String evidence = required(c.note, won ? "成交依据" : "未成交说明");
                require(evidence.length() <= 1000, "结果说明最多 1000 字");
                if (won) {
                    require(s.customerId != null && s.contactId != null, "请先确认并关联客户与联系人");
                    verifyQuote(s,c,today);
                    require(Set.of("confirmed","in_production").contains(s.status)
                            && s.activeQuote.equals(s.publishedQuote) && s.activeQuote.equals(s.confirmedQuote)
                            && Objects.equals(s.activeProof, s.confirmedProof)
                            && (!sample || s.activeProof != null), "请取得当前报价及所需样品的买家确认");
                    detail.put("version",s.activeQuote);
                } else {
                    require(!"in_production".equals(s.status), "已交接生产，请先核查实际结果");
                    String reason = required(c.lossReason,"未成交原因");
                    require(Set.of("price","timing","specs","competitor","no_response","cancelled","other")
                            .contains(reason), "请选择未成交原因");
                    s.lossReason = reason;
                    detail.put("lossReason",reason);
                    s.status = "closed";
                }
                detail.put("note",evidence);
                s.outcome = c.action;
                s.finishedAt = now;
                s.nextAt = null;
            }
            case "reply" -> {
                String text = required(c.reply, "给买家的回复");
                detail.put("text", text);
                buyer = Map.of("text", text);
            }
            case "email" -> {
                email(c, receivedAt, now, detail);
                detail.put("summary", required(c.note, "邮件摘要"));
                detail.put("nextStep", required(c.nextStep, "下一步"));
            }
            case "check" -> {
                detail.put("note", required(c.note, "核对结果"));
                detail.put("spec", ++s.spec);
                s.activeQuote = s.activeProof = s.confirmedQuote = s.confirmedProof = s.sampleConfirmed = null;
                s.pricedLines = 0;
                s.currency = s.validUntil = null;
                s.sampleTerms = null;
                s.status = "checking";
            }
            case "quote" -> {
                require(s.spec > 0, "请先核对规格和需求");
                require(c.currency != null && c.currency.matches("[A-Z]{3}"), "请填写三位大写币种代码");
                verifyDate(c.validUntil, today);
                s.currency = c.currency;
                s.validUntil = c.validUntil;
                if (sample) {
                    s.sampleTerms = Map.of("sample_fee",required(c.sampleFee, "样品费用"),
                            "shipping_terms",required(c.shippingTerms, "运费及承担方"),
                            "sample_timing",required(c.sampleTiming, "预计时间"));
                    detail.put("sampleTerms", s.sampleTerms);
                }
                if (!sample || (c.terms != null && !c.terms.isBlank())) detail.put("terms", required(c.terms, "内部报价"));
                s.activeQuote = ++s.quote;
                s.activeProof = s.confirmedProof = s.confirmedQuote = s.sampleConfirmed = null;
                s.status = "quoted";
                detail.put("version", s.quote);
                detail.put("currency", s.currency);
                detail.put("validUntil", s.validUntil);
            }
            case "share" -> {
                verifyQuote(s, c, today);
                require(!s.activeQuote.equals(s.publishedQuote), "本版本已发布，修改条款请先登记新版");
                s.publishedQuote = s.activeQuote;
                buyer = new LinkedHashMap<>();
                buyer.put("quote_version", s.activeQuote);
                buyer.put("currency", s.currency);
                buyer.put("valid_until", s.validUntil);
                buyer.put("terms", required(c.buyerTerms, "对客报价条款"));
                if (sample) buyer.put("sample_terms", s.sampleTerms);
                detail.putAll(buyer);
            }
            case "quote_emailed" -> {
                verifyQuote(s, c, today);
                require(s.activeQuote.equals(s.publishedQuote) && !s.activeQuote.equals(s.emailedQuote),
                        "请先发布当前版本，且勿重复登记发信");
                email(c, receivedAt, now, detail);
                detail.put("version", s.activeQuote);
                s.emailedQuote = s.activeQuote;
            }
            case "proof" -> {
                verifyQuote(s, c, today);
                require(!sample || s.activeQuote.equals(s.sampleConfirmed), "样品报价须先由买家确认");
                detail.put("note", required(c.note, "样品或校样记录"));
                if (c.fileId != null && !c.fileId.isBlank()) detail.put("fileId", c.fileId);
                s.activeProof = ++s.proof;
                detail.put("proof", s.proof);
                s.confirmedProof = s.confirmedQuote = null;
                s.status = "proofing";
            }
            case "confirm" -> {
                verifyQuote(s, c, today);
                require(s.activeQuote.equals(s.publishedQuote), "请先对买家发布当前报价");
                require(Set.of("quoted","proofing").contains(s.status), "请核对待确认的版本");
                detail.put("approver", required(c.approver, "确认人"));
                detail.put("note", required(c.note, "买家确认依据"));
                s.confirmedQuote = s.activeQuote;
                s.confirmedProof = s.activeProof;
                if (sample && s.activeProof == null) s.sampleConfirmed = s.activeQuote;
                detail.put("version", s.activeQuote);
                if (s.activeProof != null) detail.put("proof", s.activeProof);
                s.status = "confirmed";
            }
            case "produce" -> {
                verifyQuote(s, c, today);
                require("confirmed".equals(s.status) && s.activeQuote.equals(s.confirmedQuote)
                        && Objects.equals(s.activeProof, s.confirmedProof) && (!sample || s.activeProof != null),
                        "请取得当前报价及所需样品的买家确认");
                detail.put("note", required(c.note, "交接说明"));
                s.status = "in_production"; // Workflow record only, never creates a sales order.
            }
            case "hold" -> {
                detail.put("note", required(c.note, "暂停原因"));
                s.beforeHold = s.status;
                s.status = "hold";
            }
            case "resume" -> {
                require("hold".equals(s.status) && s.beforeHold != null, "询盘并未暂停");
                s.status = s.beforeHold;
                s.beforeHold = null;
            }
            case "close" -> {
                require(!"closed".equals(s.status), "该询盘已关闭");
                detail.put("note", required(c.note, "关闭原因"));
                s.status = "closed";
                s.nextAt = null;
            }
            default -> throw new ServiceException(400, "未知操作");
        }
        if (Set.of("email","quote_emailed").contains(c.action) && c.nextAt != null) {
            require(s.outcome == null && c.nextAt > now && c.nextAt < now + 3660L*86400000, "请选择未来的跟进时间");
            s.nextAt = c.nextAt;
            detail.put("nextAt", s.nextAt);
        }
        if ("reply".equals(c.action) || "share".equals(c.action)
                || (Set.of("email","quote_emailed").contains(c.action)
                    && (s.buyerMessageAt == null || c.sentAt >= s.buyerMessageAt))) s.awaitingReply = false;
        return new Change(detail, buyer);
    }
}
