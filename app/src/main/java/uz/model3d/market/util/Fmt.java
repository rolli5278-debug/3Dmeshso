package uz.model3d.market.util;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Narx va sana formatlash. */
public final class Fmt {
    private Fmt() {}

    public static String money(long sum) {
        String s = String.valueOf(Math.abs(sum));
        StringBuilder sb = new StringBuilder();
        int cnt = 0;
        for (int i = s.length() - 1; i >= 0; i--) {
            sb.append(s.charAt(i));
            if (++cnt % 3 == 0 && i > 0) sb.append(' ');
        }
        return (sum < 0 ? "-" : "") + sb.reverse().toString() + " so'm";
    }

    public static String price(long price) {
        return price <= 0 ? "Bepul" : money(price);
    }

    public static String shortMoney(long sum) {
        if (sum >= 1_000_000) return String.format(Locale.US, "%.1f mln", sum / 1_000_000.0);
        if (sum >= 10_000) return (sum / 1000) + " ming";
        return String.valueOf(sum);
    }

    public static String date(long ms) {
        return new SimpleDateFormat("dd.MM.yyyy", Locale.US).format(new Date(ms));
    }
}
