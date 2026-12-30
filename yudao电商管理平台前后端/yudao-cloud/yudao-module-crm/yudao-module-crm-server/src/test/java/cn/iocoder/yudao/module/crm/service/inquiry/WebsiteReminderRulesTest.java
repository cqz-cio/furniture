package cn.iocoder.yudao.module.crm.service.inquiry;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static cn.iocoder.yudao.module.crm.service.inquiry.WebsiteReminderRules.*;
import static org.junit.jupiter.api.Assertions.*;

class WebsiteReminderRulesTest {
    final long now=Instant.parse("2026-12-28T10:00:00Z").toEpochMilli();
    final Limits limits=new Limits(3000,5000,4000,3);
    final WebsiteCaseFlow.State s=new WebsiteCaseFlow.State();

    List<Signal> events(boolean contacted) {
        return due(new Source(now-9000,now-5000,2,7,contacted,s),limits,now-10000,now);
    }
    List<String> kinds(boolean contacted) {
        return events(contacted).stream().map(Signal::kind).toList();
    }

    @Test void unassignedAndFirstContact() {
        assertEquals(List.of("new","unassigned"),kinds(false));
        assertTrue(events(false).stream().allMatch(e -> e.recipient()==null));
        s.setOwnerId(147L);
        assertEquals(List.of("assigned","initial","initial_late"),kinds(false));
        assertEquals(List.of("assigned"),kinds(true));
        assertEquals(147L, events(false).get(1).recipient());
        assertNull(events(false).get(2).recipient());
    }

    @Test void oldActivationDoesNotReplayHistory() {
        s.setOwnerId(147L).setNextAt(now-9000);
        assertTrue(due(new Source(now-10000,now-6000,1,0,false,s),limits,now,now).isEmpty());
    }

    @Test void dueTimesFollowOwnerAndTaskCompletion() {
        s.setOwnerId(147L).setNextAt(now+1);
        assertEquals(List.of("assigned"),kinds(true));
        s.setNextAt(now);
        assertEquals(List.of("assigned","follow"),kinds(true));
        s.setNextAt(now-4000).setOwnerId(148L);
        assertEquals(List.of("assigned","follow","overdue"),kinds(true));
        assertEquals(148L,events(true).get(1).recipient());
        s.setNextAt(null);
        assertEquals(List.of("assigned"),kinds(true));
    }

    @Test void unansweredFollowupSurvivesClosing() {
        s.setStatus("closed").setOutcome("lost").setOwnerId(147L).setBuyerMessageAt(now-6000).setAwaitingReply(true);
        assertEquals(List.of("question","question_late"),kinds(true));
        s.setAwaitingReply(false);
        assertTrue(kinds(true).isEmpty());
    }

    @Test void quotesUsePublishedVersionAndUtcDate() {
        s.setOwnerId(147L).setPublishedQuote(1).setActiveQuote(1).setValidUntil("2026-12-31");
        assertEquals(List.of("assigned","expiring"),kinds(true));
        s.setValidUntil("2026-12-27");
        assertEquals(List.of("assigned"),kinds(true)); // expired before activation
        assertEquals("expired",due(new Source(now-10000,now-6000,1,0,true,s),limits,
                now-172800000,now).get(1).kind());
        s.setValidUntil("2026-12-28").setActiveQuote(2);
        assertEquals(List.of("assigned"),kinds(true));
        s.setPublishedQuote(2).setConfirmedQuote(2);
        assertEquals(List.of("assigned"),kinds(true));
        s.setOutcome("won");
        assertTrue(kinds(true).isEmpty());
    }
}
