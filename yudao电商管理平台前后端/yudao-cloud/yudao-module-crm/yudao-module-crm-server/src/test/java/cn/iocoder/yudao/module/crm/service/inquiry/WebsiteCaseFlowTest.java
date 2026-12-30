package cn.iocoder.yudao.module.crm.service.inquiry;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseFlow.Command;
import cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseFlow.State;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class WebsiteCaseFlowTest {
    private final long now = Instant.parse("2026-12-28T01:00:00Z").toEpochMilli();
    private final State s = new State();
    private boolean sample;

    private Command cmd(String action) {
        return new Command().setAction(action);
    }
    private WebsiteCaseFlow.Change apply(Command c) {
        return WebsiteCaseFlow.apply(s, c, sample, now - 3600000L, now);
    }
    private void reject(Command c) {
        assertThrows(ServiceException.class, () -> apply(c));
    }
    private void start() {
        apply(cmd("assign").setOwnerId(8L));
        apply(cmd("check").setNote("尺寸及数量已核对"));
    }
    private Command quote() {
        return cmd("quote").setCurrency("USD").setValidUntil("2027-01-06").setTerms("private supplier cost");
    }
    private Command share(int v) {
        return cmd("share").setBuyerTerms("public terms").setQuoteVersion(v);
    }
    private Command confirm(int v) {
        return cmd("confirm").setApprover("Buyer").setNote("Message 12").setQuoteVersion(v);
    }

    @Test void routingAndFollowUpHaveNoBuyerPayload() {
        reject(cmd("reply").setReply("Not assigned"));
        reject(cmd("assign"));
        assertNull(apply(cmd("assign").setOwnerId(20L)).buyer());
        reject(cmd("assign").setOwnerId(20L));
        reject(cmd("note").setNote("note").setNextAt(now));
        assertNull(apply(cmd("note").setNote("note").setNextAt(now+60000L)).buyer());
        reject(cmd("reply").setReply(" "));
        assertEquals(Map.of("text","hello"),apply(cmd("reply").setReply("hello").setNote("secret")).buyer());
        reject(quote());
        reject(cmd("unknown"));
    }

    @Test void replaceQuoteWithNewVersionWithoutPublishingInternalTerms() {
        start();
        reject(quote().setValidUntil("2026-12-27"));
        reject(quote().setCurrency("usd"));
        reject(quote().setValidUntil("2027-02-29"));
        assertNull(apply(quote()).buyer());
        reject(confirm(1));
        reject(share(2));
        var publicQuote = apply(share(1)).buyer();
        assertEquals(Map.of("currency","USD","terms","public terms","valid_until","2027-01-06","quote_version",1), publicQuote);
        reject(share(1));
        apply(confirm(1));
        apply(quote());
        assertNull(s.getConfirmedQuote());
        reject(share(1));
        reject(cmd("produce").setQuoteVersion(2).setNote("no signoff"));
        apply(share(2));
        apply(cmd("check").setNote("规格变化"));
        assertNull(s.getActiveQuote());
        reject(confirm(2));
    }

    @Test void sampleRequiresAllThreeTermsThenApprovalBeforeProof() {
        sample = true;
        start();
        reject(quote());
        reject(quote().setSampleFee("0").setShippingTerms("freight collect"));
        apply(quote().setSampleFee("0").setShippingTerms("freight collect").setSampleTiming("after approval"));
        assertEquals(s.getSampleTerms(),apply(share(1)).buyer().get("sample_terms"));
        Command proof = cmd("proof").setQuoteVersion(1).setNote("proof 1");
        Command produce = cmd("produce").setQuoteVersion(1).setNote("record only");
        reject(proof);
        apply(confirm(1));
        reject(produce);
        apply(proof);
        reject(produce);
        apply(confirm(1));
        assertNull(apply(produce).buyer());
        assertEquals("in_production",s.getStatus());
    }

    @Test void onlyExplicitSentRecordCountsAsEmail() {
        start();
        Command mail = cmd("email").setNote("reply").setNextStep("follow up");
        reject(mail.setSentAt(now));
        reject(mail.setSent(true).setSentAt(now+1));
        reject(mail.setSentAt(now-3600001));
        assertNull(apply(mail.setSentAt(now-1)).buyer());
        apply(quote());
        var quoted = cmd("quote_emailed").setSent(true).setSentAt(now).setQuoteVersion(1);
        reject(quoted);
        apply(share(1));
        assertNull(apply(quoted).buyer());
        reject(quoted);
    }

    @Test void holdBlocksPublicationAndResumeRestoresStage() {
        start();
        apply(quote());
        apply(cmd("hold").setNote("等待确认"));
        reject(share(1));
        apply(cmd("resume"));
        assertEquals("quoted",s.getStatus());
        apply(share(1));
        apply(cmd("close").setNote("已完成"));
        reject(cmd("resume"));
        reject(quote());
        reject(cmd("assign").setOwnerId(9L));
    }
}
