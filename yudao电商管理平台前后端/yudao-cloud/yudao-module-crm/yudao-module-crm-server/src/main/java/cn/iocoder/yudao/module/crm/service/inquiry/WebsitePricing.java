package cn.iocoder.yudao.module.crm.service.inquiry;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

import static cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseFlow.*;

/** One submitted line per price. Do not parse commercial terms or trust client totals. */
public final class WebsitePricing {
    private WebsitePricing() {}

    public record Input(@Size(max=64) String lineId, @Size(max=255) String title,
                        @Size(max=16) String quantity, @Size(max=10) String unit,
                        @Size(max=24) String unitPrice) {}
    public record Item(String lineId, String title, long quantity, String unit, String unitPrice, String amount) {}
    public record Offer(List<Item> items, int decimals, String subtotal) {}

    static int decimals(String currency) {
        try {
            int places = Currency.getInstance(currency).getDefaultFractionDigits();
            require(places >= 0 && places <= 4, "请选择可结算的币种");
            return places;
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new ServiceException(400,"请输入三位 ISO 币种代码");
        }
    }

    public static Offer price(List<Input> entries, Map<String,Object> original, String currency,
                              long quantityLimit, long pieceLimit) {
        List<?> lines = (List<?>) original.get("lines");
        if (entries == null || entries.isEmpty()) {
            require(lines.isEmpty(), "目录询价需要逐行报价");
            return null; // Sample and service requests may still use the original written terms.
        }
        require(entries.size() <= 100 && (lines.isEmpty() || entries.size() == lines.size()),
                "报价行数与原始需求不符");
        int places = decimals(currency);
        BigDecimal sum = BigDecimal.ZERO;
        List<Item> result = new ArrayList<>();
        for (int i=0; i<entries.size(); i++) {
            Input row = entries.get(i);
            require(row != null && row.quantity()!=null && row.quantity().matches("[1-9][0-9]{0,15}"),
                    "第 " + (i+1) + " 行数量须为正整数");
            long n = Long.parseLong(row.quantity());
            require(n <= quantityLimit && n <= 9007199254740991L, "报价行数量超过上限");
            String unit = required(row.unit(),"计价单位");
            require("piece".equals(unit) || "carton".equals(unit),"计价单位应为件或箱");
            require(!"piece".equals(unit) || n <= pieceLimit, "件数超过上限");
            String title, id;
            if (!lines.isEmpty()) {
                Map<?,?> line = (Map<?,?>) lines.get(i);
                id = (String) line.get("line_id");
                require(id != null && id.equals(row.lineId()),"报价行与询盘原件不符，请刷新");
                String sku = Objects.toString(line.get("sku"),"");
                title = (sku.isBlank() ? "" : sku + " · ") + required((String)line.get("name"),"商品名称");
                Map<?,?> request = (Map<?,?>) line.get("qty");
                long pack = line.get("pack") instanceof Number p ? p.longValue() : 0L;
                if ("carton".equals(unit)) require(pack>0 && n<=pieceLimit/pack,"请核对箱规与换算后的总件数");
                if ("known".equals(request.get("state"))) {
                    long asked = ((Number) request.get("value")).longValue();
                    boolean unchanged = unit.equals(request.get("unit")) && n==asked;
                    boolean perPiece = "carton".equals(request.get("unit")) && "piece".equals(unit)
                            && pack>0 && asked>0 && asked<=pieceLimit/pack && asked*pack==n;
                    require(unchanged || perPiece,"数量或单位与买家提交的版本不符");
                } else {
                    require("advice".equals(request.get("state")), "请核实询价数量");
                }
            } else {
                require(row.lineId()==null || row.lineId().isEmpty(), "手填行不能引用目录询价行");
                id = "manual-" + (i+1);
                title = required(row.title(),"项目说明");
            }
            require(title.length()<=360 && title.chars().noneMatch(Character::isISOControl), "请核对商品说明");
            require(row.unitPrice()!=null && row.unitPrice().matches("(?:0|[1-9][0-9]{0,8})(?:\\.[0-9]{1,6})?"),
                    "单价须为正数，最多 9 位整数和 6 位小数");
            BigDecimal price = new BigDecimal(row.unitPrice());
            BigDecimal amount = price.multiply(BigDecimal.valueOf(n)).setScale(places, RoundingMode.HALF_UP);
            require(price.signum()>0 && amount.signum()>0, "每行单价与金额须大于零");
            sum = sum.add(amount);
            result.add(new Item(id,title,n,unit,price.stripTrailingZeros().toPlainString(),amount.toPlainString()));
        }
        return new Offer(List.copyOf(result),places,sum.toPlainString());
    }
}
