package cn.iocoder.yudao.module.crm.service.inquiry;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseFlow.*;
import cn.iocoder.yudao.module.crm.service.inquiry.WebsitePricing.Input;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class WebsitePricingTest {
    private final Map<String,Object> original = Map.of("lines",List.of(
            Map.of("line_id","bowl","name","沙拉碗","sku","B","pack",300,
                    "qty",Map.of("unit","carton","state","known","value",2)),
            Map.of("line_id","lid","name","盖","qty",Map.of("unit","piece","state","advice"))));
    private Input bowl(String n,String price) { return new Input("bowl","unexpected",n,"piece",price); }
    private final Input lid = new Input("lid",null,"500","piece","0.05");
    private WebsitePricing.Offer price(Input... rows) {
        return WebsitePricing.price(List.of(rows),original,"USD",1000000,1000000);
    }
    @Test void snapshotPrices() {
        var v = price(bowl("600","0.12"),lid);
        assertEquals("97.00",v.subtotal());
        assertEquals("B · 沙拉碗",v.items().get(0).title());
        assertEquals("97.00",price(new Input("bowl",null,"2","carton","36"),lid).subtotal());
        assertEquals("25.02",price(bowl("600","0.000025"),lid).subtotal());
        assertEquals("2",WebsitePricing.price(List.of(new Input(null,"打样","1","piece","1.5")),
                Map.of("lines",List.of()),"JPY",10,10).subtotal());
    }

    @Test void malformedItemsCannotChangeOriginal() {
        assertThrows(ServiceException.class,()->price());
        assertThrows(ServiceException.class,()->price(lid,lid));
        assertThrows(ServiceException.class,()->price(bowl("600","-0.9"),lid));
        assertThrows(ServiceException.class,()->price(bowl("600","0.0000001"),lid));
        assertThrows(ServiceException.class,()->price(bowl("601","12"),lid));
        assertThrows(ServiceException.class,()->price(bowl("600","12"),new Input("lid",null,"5","carton","1")));
        assertThrows(ServiceException.class,()->price(bowl("600","12"),new Input("lid",null,"1000001","piece","1")));
        assertThrows(ServiceException.class,()->WebsitePricing.decimals("ZZZ"));
    }

    private static Command action(String name) { return new Command().setAction(name); }
    private static void run(State s,Command c) { WebsiteCaseFlow.apply(s,c,false,0,1000); }
    @Test void completionAndResults() {
        State s = new State().setOwnerId(7L);
        run(s,action("note").setNextAt(2000L).setNote("跟进"));
        run(s,action("done").setNote("完成"));
        assertNull(s.getNextAt());
        assertThrows(ServiceException.class,()->run(s,action("done").setNote("完成")));
        assertThrows(ServiceException.class,()->run(s,action("lost").setNote("原因")));
        run(s,action("lost").setNote("预算有限").setLossReason("price"));
        assertEquals("lost",s.getOutcome());
        assertEquals("closed",s.getStatus());
        assertThrows(ServiceException.class,()->run(s,action("won").setNote("签单")));
        run(s,action("reply").setReply("收到补充说明"));
        assertEquals("lost",s.getOutcome());
    }

    @Test void winRequiresCustomerAndApprovedCurrentVersion() {
        State s = new State().setOwnerId(7L).setStatus("confirmed").setNextAt(3000L)
                .setActiveQuote(4).setConfirmedQuote(4).setPublishedQuote(4).setValidUntil("2030-01-01");
        Command win = action("won").setQuoteVersion(4).setNote("签署订单");
        assertThrows(ServiceException.class,()->run(s,win));
        s.setCustomerId(7L).setContactId(1L);
        assertThrows(ServiceException.class,()->run(s,win.setQuoteVersion(3)));
        run(s,win.setQuoteVersion(4));
        assertEquals("won",s.getOutcome());
        assertNull(s.getNextAt());
        assertThrows(ServiceException.class,()->run(s,win));
        assertThrows(ServiceException.class,()->run(s,action("quote")));
        run(s,action("produce").setQuoteVersion(4).setNote("交接"));
        assertEquals("won",s.getOutcome());
    }
}
