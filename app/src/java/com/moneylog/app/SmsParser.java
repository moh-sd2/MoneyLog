package com.moneylog.app;

import org.json.JSONObject;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads one bank SMS (Commercial Bank, Dukhan Bank, QIB, or a general English/Arabic debit/credit message) and returns what kind of money movement it is. */
public final class SmsParser {
    private SmsParser() { }

    private static final Pattern NOISE = Pattern.compile("OTP|One Time|Reminder|dispatched|authori[sz]ation code|declined|[Tt]oken|appointment|scheduled transfer request|[Pp]assword|verification code|unable to process|not enabled|limit (?:for|has been|to)|transfer limit|رمز|كلمة المرور|مرفوض|رفض");
    private static final Pattern PROMO = Pattern.compile("(?i)\\b(offer|win|winners?|prizes?|promo|cashback|discount|% off|apply now|eligible|T&C|miss out|register|contactless|without PIN|visit www|voucher#)\\b|عرض|اربح|خصومات|احصل");
    private static final Pattern CARD = Pattern.compile("Card \\*\\*(\\d+) (?:was )?used (?:for )?(cash )?(QAR|[A-Z]{3}) ?([\\d,.]+\\d) at (.+?) at \\d");
    private static final Pattern SALARY = Pattern.compile("(?i)salary has been credited.*?QAR ?([\\d,.]+\\d)");
    private static final Pattern CHEQUE = Pattern.compile("Cheque number \\d+ for QAR ([\\d,.]+\\d) has been debited.*?(?:to (.+?)\\.)?(?: Balance|$)");
    private static final Pattern BILLPAY = Pattern.compile("(Ooredoo account topup|Ooredoo bill payment|Vodafone bill payment|Kahramaa bill payment) of QAR ?([\\d,.]+\\d)");
    private static final Pattern INTEREST = Pattern.compile("credited with QAR ([\\d,.]+\\d) for Interest");
    private static final Pattern ACCT = Pattern.compile("(CUR\\d|Current Acc|Regular Saver Acc)\\S*(?: ending)?(?: xxx\\d+)? (?:has been )?(debited|credited) (?:by|with) QAR ?([\\d,.]+\\d)\\s*(?:for |through )?(.+?)(?: (?:from/|to/)?ref (.+?))? at \\d");

    // Dukhan Bank: "Account PSV887 is debited with QAR 6.75 using debit card ending 3972 at CARRY FRESH EXPRESS DOHA QA. Available balance is QAR 725.30."
    private static final Pattern DUKHAN = Pattern.compile("(?i)Account \\S+ (?:is|has been) (debited|credited) (?:with|by) ([A-Z]{3}) ?([\\d,.]+\\d)(?: using (?:debit |credit |prepaid )?card ending (\\d+))?(?: (?:at|from|to|by|for) (.+?))?\\.? (?:Available|Your available|Avl|Balance)");
    // QIB (Arabic): "تم خصم QAR 768.50 من بطاقة ***8 لدى ANSAR GALLERY DOHA من حساب التوفير ..."
    private static final Pattern AR_AMT = Pattern.compile("(QAR|USD|EUR|GBP|SAR|AED|JOD|KWD|TRY|ر\\.? ?ق\\.?|ريال)\\s?([\\d,]+(?:\\.\\d+)?)|([\\d,]+(?:\\.\\d+)?)\\s?(QAR|ر\\.? ?ق\\.?|ريال)");
    private static final Pattern AR_OUT = Pattern.compile("خصم|سحب|شراء|دفع|تحويل مبلغ|حوالة صادرة");
    private static final Pattern AR_IN = Pattern.compile("إيداع|ايداع|إضافة|اضافة|استلام|حوالة واردة|راتب");
    private static final Pattern AR_PARTY = Pattern.compile("(?:لدى|في|إلى|الى|من) ([A-Za-z0-9&'.*/\\- ]{3,60}?)(?= من حساب| من بطاقة| الرصيد|\\.|،|$)");
    // Any other English bank message with a debit/credit and an amount
    private static final Pattern GEN = Pattern.compile("(?i)\\b(debited|credited|debit|credit|spent|paid|purchase|withdrawn|transferred|received|deposited|reversed|refunded)\\b.{0,60}?\\b(QAR|USD|EUR|GBP|SAR|AED|JOD|KWD|TRY|INR|EGP) ?([\\d,]+(?:\\.\\d+)?)|\\b(QAR|USD|EUR|GBP|SAR|AED|JOD|KWD|TRY|INR|EGP) ?([\\d,]+(?:\\.\\d+)?).{0,60}?\\b(debited|credited|spent|paid|withdrawn|transferred|received|deposited)\\b");
    private static final Pattern GEN_PARTY = Pattern.compile("(?i) (?:at|to|from) (?!account|your |ac |a/c)([A-Z][A-Z0-9&'.*/\\- ]{2,49}?)(?=\\.| on \\d| Avl| Available| Bal| Ref|,|$)");
    private static final Pattern ANY_AMT = Pattern.compile("(?i)\\b(QAR|USD|EUR|GBP|SAR|AED)\\s?([\\d,]+(?:\\.\\d+)?)|ر\\.? ?ق");

    /** Your own rates from Settings (1 X = rate main currency). Set from rules.json before each message is read. */
    static String MAIN = "QAR";
    static final java.util.Map<String, Double> RATES = new java.util.HashMap<>();
    static void setRates(org.json.JSONObject fx) {
        RATES.clear(); MAIN = "QAR";
        if (fx == null) return;
        MAIN = fx.optString("main", "QAR");
        org.json.JSONObject r = fx.optJSONObject("rates");
        if (r == null) return;
        java.util.Iterator<String> it = r.keys();
        while (it.hasNext()) { String k = it.next(); double v = r.optDouble(k, 0); if (v > 0) RATES.put(k, v); }
    }

    /** False for a currency nobody gave a rate for: its amount must not be taken as it is. */
    static boolean hasRate(String cur) { return cur.equals(MAIN) || RATES.containsKey(cur) || ("QAR".equals(MAIN) && "QAR USD JOD GBP EUR SAR AED KWD TRY".contains(cur)); }

    static double fx(String cur) {
        if (cur.equals(MAIN)) return 1;
        if (RATES.containsKey(cur)) return RATES.get(cur);
        switch (cur) {
            case "QAR": return 1;
            case "USD": return 3.65;
            case "JOD": return 5.15;
            case "GBP": return 4.6;
            case "EUR": return 3.95;
            case "SAR": return 0.97;
            case "AED": return 0.99;
            case "KWD": return 11.85;
            case "TRY": return 0.11;
            default: return 1;
        }
    }

    private static double num(String s) {
        s = s.replace(",", "");
        while (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        return Double.parseDouble(s);
    }

    private static double r2(double v) { return Math.round(v * 100.0) / 100.0; }

    /** Returns null for messages that are not money movements (OTPs, reminders...). */
    public static JSONObject parse(String body) {
        try {
            String t = body.replaceAll("\\s+", " ").trim();
            if (NOISE.matcher(t).find()) return null;
            JSONObject o = new JSONObject();
            Matcher m = CARD.matcher(t);
            if (m.find()) {
                String cur = m.group(3);
                double a = num(m.group(4));
                o.put("kind", "card").put("dir", "out").put("cash", m.group(2) != null).put("card", m.group(1))
                 .put("cur", cur).put("orig", a).put("amt", r2(a * fx(cur))).put("party", m.group(5).trim());
                return o;
            }
            if ((m = SALARY.matcher(t)).find()) return o.put("kind", "salary").put("dir", "in").put("amt", num(m.group(1))).put("party", "Salary");
            if ((m = CHEQUE.matcher(t)).find())
                return o.put("kind", "cheque").put("dir", "out").put("amt", num(m.group(1))).put("party", m.group(2) == null ? "Cheque" : m.group(2).trim());
            if ((m = BILLPAY.matcher(t)).find()) // names the bill; the "Account Debited" SMS after it carries the payment
                return o.put("kind", "billpay").put("dir", "out").put("amt", num(m.group(2))).put("party", m.group(1));
            if ((m = INTEREST.matcher(t)).find()) return o.put("kind", "interest").put("dir", "in").put("amt", num(m.group(1))).put("party", "Saver interest");
            if ((m = ACCT.matcher(t)).find()) {
                String typ = m.group(4).trim();
                String ref = m.group(5) == null ? "" : m.group(5).trim();
                String kind = "acct";
                if (typ.contains("Standing Order") || typ.contains("Interest")) kind = "own";
                o.put("kind", kind).put("dir", "debited".equals(m.group(2)) ? "out" : "in").put("amt", num(m.group(3)))
                 .put("party", ref.isEmpty() ? typ : ref).put("typ", typ);
                return o;
            }
            if ((m = DUKHAN.matcher(t)).find()) {
                String cur = m.group(2).toUpperCase(Locale.ROOT);
                double a = num(m.group(3));
                String party = m.group(5) == null ? ("debited".equalsIgnoreCase(m.group(1)) ? "Account debited" : "Account credited") : m.group(5).trim();
                boolean cash = party.toUpperCase(Locale.ROOT).matches(".*\\bATM\\b.*|.*CASH.*");
                return o.put("kind", m.group(4) != null ? "card" : "acct").put("dir", "debited".equalsIgnoreCase(m.group(1)) ? "out" : "in")
                        .put("cash", cash).put("cur", cur).put("orig", a).put("amt", r2(a * fx(cur))).put("party", party);
            }
            boolean arOut = AR_OUT.matcher(t).find(), arIn = AR_IN.matcher(t).find();
            if (arOut || arIn) {
                m = AR_AMT.matcher(t);
                if (m.find()) {
                    String cur = m.group(1) != null ? m.group(1) : m.group(4);
                    cur = cur.matches("[A-Z]{3}") ? cur : "QAR";
                    double a = num(m.group(2) != null ? m.group(2) : m.group(3));
                    // The first verb in the message decides the direction ("تم خصم" vs "تم إيداع")
                    int io = firstIndex(AR_OUT, t), ii = firstIndex(AR_IN, t);
                    boolean out = io >= 0 && (ii < 0 || io < ii);
                    Matcher pm = AR_PARTY.matcher(t);
                    String party = pm.find() ? pm.group(1).trim() : (out ? "Account debited" : "Account credited");
                    boolean cash = t.contains("سحب نقدي") || party.toUpperCase(Locale.ROOT).matches(".*\\bATM\\b.*");
                    return o.put("kind", t.contains("بطاقة") ? "card" : "acct").put("dir", out ? "out" : "in").put("cash", cash)
                            .put("cur", cur).put("orig", a).put("amt", r2(a * fx(cur))).put("party", party);
                }
            }
            if (!PROMO.matcher(t).find() && (m = GEN.matcher(t)).find()) {
                String verb = (m.group(1) != null ? m.group(1) : m.group(6)).toLowerCase(Locale.ROOT);
                String cur = (m.group(2) != null ? m.group(2) : m.group(4)).toUpperCase(Locale.ROOT);
                double a = num(m.group(3) != null ? m.group(3) : m.group(5));
                if (t.matches("(?i).*\\b(as fee|fees?|charges?)\\b.*") && !verb.startsWith("credit")) return o.put("kind", "fee").put("dir", "out").put("amt", num(m.group(3) != null ? m.group(3) : m.group(5))).put("party", "Bank fee");
                boolean in = verb.startsWith("credit") || verb.equals("reversed") || verb.equals("refunded") || verb.equals("received") || verb.equals("deposited");
                Matcher pm = GEN_PARTY.matcher(t);
                String party = pm.find() ? pm.group(1).trim() : (in ? "Account credited" : "Account debited");
                return o.put("kind", "acct").put("dir", in ? "in" : "out").put("cash", verb.equals("withdrawn"))
                        .put("cur", cur).put("orig", a).put("amt", r2(a * fx(cur))).put("party", party);
            }
            // Has money in it but no format we know: the app asks you to enter it yourself
            if (!PROMO.matcher(t).find() && ANY_AMT.matcher(t).find()) return o.put("kind", "unknown").put("amt", 0).put("party", "");
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private static int firstIndex(Pattern p, String t) { Matcher m = p.matcher(t); return m.find() ? m.start() : -1; }

    /** Same "shape" for messages that only differ in numbers: lowercase, digits removed, first 6 words. */
    public static String sig(String body) {
        String t = body.replaceAll("[\\d.,*]+", " ").replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
        String[] w = t.split(" ");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < w.length && i < 6; i++) { if (i > 0) sb.append(' '); sb.append(w[i]); }
        return sb.toString();
    }

    /** First amount in a message, for messages logged by a learned "do the same" rule. */
    public static double firstAmount(String body) {
        Matcher m = Pattern.compile("([\\d,]+\\.\\d{1,2}|[\\d,]{1,9})").matcher(body.replaceAll("\\*+\\d+|\\d{6,}", " "));
        Matcher c = ANY_AMT.matcher(body);
        if (c.find() && c.group(2) != null) return num(c.group(2));
        Matcher a = AR_AMT.matcher(body);
        if (a.find()) return num(a.group(2) != null ? a.group(2) : a.group(3));
        return m.find() ? num(m.group(1)) : 0;
    }

    /** Shop "key" used to remember categories: first two words, letters only. Same as the history import. */
    public static String key(String party) {
        String p = party.toUpperCase(Locale.ROOT).replaceAll("[^A-Z\\u0621-\\u064A ]", " ");
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (String w : p.trim().split("\\s+")) {
            if (w.isEmpty()) continue;
            switch (w) { case "WWW": case "COM": case "QA": case "DOHA": case "LLC": case "WLL": case "W": case "L": case "THE": continue; default: }
            if (n > 0) sb.append(' ');
            sb.append(w);
            if (++n == 2) break;
        }
        return sb.toString();
    }

    /** "FAMILY FOOD CENTRE" -> "Family Food Centre" */
    public static String tidy(String party) {
        String p = party.replaceAll("\\s+", " ").replaceAll(",?QAR.*$", "").trim();
        StringBuilder sb = new StringBuilder();
        for (String w : p.toLowerCase(Locale.ROOT).split(" ")) {
            if (w.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        String s = sb.toString();
        return s.length() > 30 ? s.substring(0, 30) : s;
    }
}
