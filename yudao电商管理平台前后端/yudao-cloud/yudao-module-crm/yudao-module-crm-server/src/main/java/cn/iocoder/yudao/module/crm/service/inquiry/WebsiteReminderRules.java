package cn.iocoder.yudao.module.crm.service.inquiry;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseFlow.State;

/** Recompute outstanding work from the authoritative state, including reassignment and post-sale questions. */
final class WebsiteReminderRules {
    record Limits(long assignMs, long replyMs, long chaseMs, int days) {}
    record Signal(String kind, String anchor, Long recipient, String text) {}
    record Source(long received, long assigned, int assignment, int question, boolean contacted, State state) {}

    static List<Signal> due(Source data, Limits limits, long enabledAt, long now) {
        State s = data.state;
        List<Signal> out = new ArrayList<>();
        boolean open = s.getOutcome() == null && !"closed".equals(s.getStatus());
        Long owner = s.getOwnerId();
        String assignment = Integer.toString(data.assignment);
        if (owner == null) {
            if (open && data.received >= enabledAt) {
                out.add(new Signal("new", "initial", null, "收到新询盘，请分派业务员"));
                if (now - data.received >= limits.assignMs) {
                    out.add(new Signal("unassigned", "initial", null, "询盘仍未分派，请安排负责人"));
                }
            }
        } else if (open && data.assigned >= enabledAt) {
            out.add(new Signal("assigned", assignment, owner, "有询盘分派给你，请及时跟进"));
            if (!data.contacted && now - data.assigned >= limits.replyMs) {
                out.add(new Signal("initial", assignment, owner, "询盘尚未首次回复，请联系客户"));
                out.add(new Signal("initial_late", assignment, null, "业务员尚未首次回复，请督办"));
            }
        }
        if (s.isAwaitingReply() && s.getBuyerMessageAt() != null && s.getBuyerMessageAt() >= enabledAt) {
            String key = data.question + "." + assignment;
            out.add(new Signal("question", key, owner, "收到客户追问，请查看原询盘"));
            if (owner != null && now - s.getBuyerMessageAt() >= limits.replyMs) {
                out.add(new Signal("question_late", key, null, "客户追问尚未回复，请督办"));
            }
        }
        if (!open || owner == null) return out;
        if (s.getNextAt() != null && s.getNextAt() >= enabledAt && s.getNextAt() <= now) {
            String key = s.getNextAt() + "." + assignment;
            out.add(new Signal("follow", key, owner, "跟进计划已到时间，请处理并记录结果"));
            if (now - s.getNextAt() >= limits.chaseMs) {
                out.add(new Signal("overdue", key, null, "跟进计划已逾期，请督办"));
            }
        }
        if (s.getPublishedQuote() != null && Objects.equals(s.getPublishedQuote(), s.getActiveQuote())
                && (data.received >= enabledAt || data.assigned >= enabledAt) && s.getConfirmedQuote() == null && s.getValidUntil() != null && !"hold".equals(s.getStatus())) {
            LocalDate end = LocalDate.parse(s.getValidUntil());
            LocalDate today = Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate();
            if (end.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() <= enabledAt) return out;
            String key = s.getPublishedQuote() + "." + assignment;
            if (end.isBefore(today)) {
                out.add(new Signal("expired", key, owner,"报价已过期，请与客户确认是否续报"));
            } else if (!end.isAfter(today.plusDays(limits.days))) {
                out.add(new Signal("expiring", key, owner,"报价将于 " + end + " 到期，请及时跟进"));
            }
        }
        return out;
    }
}
