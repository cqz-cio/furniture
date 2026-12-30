package cn.iocoder.yudao.module.crm.service.inquiry;

import cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseFlow.*;
import cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseStore.Case;
import cn.iocoder.yudao.module.crm.service.inquiry.WebsitePricing.*;
import jakarta.annotation.Resource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseFlow.require;
import static cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseStore.tenant;

@Component
public class WebsiteSalesRecords {
    @Resource private JdbcTemplate jdbc;
    @Resource private WebsiteCustomers customers;
    @Value("${yudao.website-inquiry.max-line-quantity:1000000}") private long maxQuantity;
    @Value("${yudao.website-inquiry.max-line-pieces:1000000}") private long maxPieces;

    private Offer saved(Case data) {
        State s = data.state();
        if (s.getActiveQuote()==null) return null;
        List<Item> items = jdbc.query("""
                SELECT source_line,description,quantity,unit,unit_price,line_total,currency,valid_until
                FROM crm_website_quote_item WHERE tenant_id=? AND clue_id=? AND quote_version=? ORDER BY line_no
                """,(r,n)-> {
                    require(s.getCurrency().equals(r.getString(7)) && s.getValidUntil().equals(r.getString(8)),
                            "保存的报价明细与当前版本不一致");
                    return new Item(r.getString(1),r.getString(2),r.getLong(3),r.getString(4),
                            r.getBigDecimal(5).stripTrailingZeros().toPlainString(),
                            r.getBigDecimal(6).setScale(WebsitePricing.decimals(s.getCurrency())).toPlainString());
                },tenant(),data.clue().id(),s.getActiveQuote());
        if (items.isEmpty()) return null;
        BigDecimal sum = items.stream().map(i->new BigDecimal(i.amount())).reduce(BigDecimal.ZERO,BigDecimal::add);
        return new Offer(items,WebsitePricing.decimals(s.getCurrency()),sum.toPlainString());
    }

    private void save(Case data, Offer offer) {
        State s = data.state();
        int n=0;
        for (Item row : offer.items()) {
            jdbc.update("""
                    INSERT INTO crm_website_quote_item
                      (tenant_id,clue_id,quote_version,line_no,source_line,description,quantity,unit,
                       unit_price,line_total,currency,valid_until) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)
                    """,tenant(),data.clue().id(),s.getActiveQuote(),++n,row.lineId(),row.title(),row.quantity(),
                    row.unit(),new BigDecimal(row.unitPrice()),new BigDecimal(row.amount()),s.getCurrency(),s.getValidUntil());
        }
    }

    void record(Case data, Command cmd, Change change, Map<String,Object> original, long actor) {
        State s = data.state();
        switch(cmd.getAction()) {
            case "customer" -> customers.link(data,cmd,change.internal());
            case "quote" -> {
                WebsitePricing.decimals(s.getCurrency());
                Offer offer = WebsitePricing.price(cmd.getItems(),original,s.getCurrency(),maxQuantity,maxPieces);
                if (offer!=null) {
                    save(data,offer);
                    change.internal().put("pricing",offer);
                }
                s.setPricedLines(offer == null ? 0 : offer.items().size());
            }
            case "share" -> {
                Offer offer = checked(data);
                if (offer!=null) {
                    change.internal().put("pricing",offer);
                    change.buyer().put("pricing",offer);
                }
            }
            case "won","lost" -> {
                Offer offer = checked(data);
                if ("won".equals(s.getOutcome())) {
                    require(offer != null,"请先按项目登记、发布并确认有明细的报价，再标记成交");
                    customers.markDeal(data);
                }
                jdbc.update("""
                        INSERT INTO crm_website_outcome
                          (tenant_id,clue_id,result,customer_id,contact_id,quote_version,currency,subtotal,
                           loss_reason,evidence,actor_id,finished_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)
                        """,tenant(),data.clue().id(),s.getOutcome(),s.getCustomerId(),s.getContactId(),
                        s.getActiveQuote(),s.getCurrency(),offer==null?null:new BigDecimal(offer.subtotal()),
                        s.getLossReason(),cmd.getNote().strip(),actor,s.getFinishedAt());
                if (offer!=null) {
                    change.internal().put("subtotal",offer.subtotal());
                    change.internal().put("currency",s.getCurrency());
                }
            }
        }
    }

    private Offer checked(Case data) {
        Offer offer = saved(data);
        require(data.state().getPricedLines()==(offer==null?0:offer.items().size()),"报价明细不完整，请重新核实");
        return offer;
    }
}
