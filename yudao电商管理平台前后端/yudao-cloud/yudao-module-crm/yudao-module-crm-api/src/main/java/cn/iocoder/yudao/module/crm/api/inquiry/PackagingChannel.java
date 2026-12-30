package cn.iocoder.yudao.module.crm.api.inquiry;

/** The site key and tenant are server configuration. Never derive a callback from buyer data. */
public enum PackagingChannel {
    LAB("DEMO", true), EXERCISE("RFQ", true), LIVE("RFQ", false);

    public static final long EXERCISE_TENANT = 900165L;
    private final String prefix;
    private final boolean test;

    PackagingChannel(String prefix, boolean test) {
        this.prefix = prefix;
        this.test = test;
    }

    public static PackagingChannel of(String value, long tenant, boolean publication) {
        PackagingChannel result = switch (value) {
            case "lab" -> LAB;
            case "exercise" -> EXERCISE;
            case "live" -> LIVE;
            default -> throw new IllegalArgumentException("Unknown packaging channel");
        };
        if (tenant <= 0 || tenant == 1 || tenant == 121 || tenant == 162
                || (result == EXERCISE) != (tenant == EXERCISE_TENANT)
                || (result != LAB && (!publication || tenant == 122 || tenant == 163 || tenant == 164 || tenant == 165))) {
            throw new IllegalArgumentException("Inconsistent packaging channel");
        }
        return result;
    }

    public int port(String locale, boolean publication) {
        int en = this != LAB ? 9076 : publication ? 8976 : 8876;
        return switch (locale) {
            case "zh-CN" -> en + 1;
            case "en" -> en;
            default -> throw new IllegalArgumentException("Unknown locale");
        };
    }

    public boolean matches(String reference) {
        return reference != null && reference.matches(pattern());
    }
    public String pattern() { return "^" + prefix + "-[0-9A-F]{12}$"; }
    public boolean test() { return test; }
}
