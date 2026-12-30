package com.lapp.unlockai;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Recognises bank and payment messages, so that NotiSum neither summarises them nor sends them to a
 * cloud model.
 *
 * <p>Samsung's own summary has this rule too: an amount of money and at least two different finance
 * words. NotiSum replaces the method that applies it, and in Chinese it hardly works anyway. The
 * stock word list mixes full width and half width commas, but the stock code splits at half width
 * ones only, so most of the common words end up in long chains that never match.
 *
 * <p>This class takes the stock list, splits it properly, and adds what it lacks.
 */
final class FinanceText {
    private static final int MIN_WORDS = 2;

    private static final Pattern AMOUNT = Pattern.compile(
            "(?:[¥￥$€£]|人民币|rmb|cny|usd|hkd)\\s*[-+]?\\d"
                    + "|\\d\\s*(?:元(?!旦)|人民币|美元|港元|港币|欧元|英镑|日元|rmb|cny|usd|hkd|円|€|£)",
            Pattern.CASE_INSENSITIVE);

    // Where one word contains another, the longer one comes first.
    private static final String OWN_WORDS =
            "信用卡|储蓄卡|借记卡|银行卡|银联|尾号|账户|账号|余额|可用额度"
                    + "|微信支付|支付宝|已支付|支付|付款|收款|扣款|代扣|扣费|消费|支出|收入"
                    + "|转账|汇款|入账|到账|存入|存款|取款|取现|提现|退款"
                    + "|还款|账单|欠款|逾期|分期|手续费|交易|工资|理财|基金"
                    + "|credit card|debit card|account|balance|payment|paid|transaction"
                    + "|transfer|deposit|withdrawal|refund|statement|purchase";

    /** Stock words that ordinary chats use as well, or that only repeat the amount. */
    private static final List<String> TOO_GENERAL =
            Arrays.asList("通知", "取消", "授权", "收据", "金额", "免税", "美元符号", "₩", "$", "USD");

    private static final Pattern CHAIN = Pattern.compile("[，、]");

    private static volatile Pattern sStockWords;
    private static volatile Pattern sWords = compile(OWN_WORDS);

    private FinanceText() {
    }

    /** @param stockWords the pattern that Samsung built from its list, or null if there is none */
    static boolean matches(String text, Pattern stockWords) {
        if (text == null || text.isEmpty() || !AMOUNT.matcher(text).find()) {
            return false;
        }
        Set<String> found = new HashSet<>();
        Matcher words = wordsWith(stockWords).matcher(text);
        while (words.find()) {
            found.add(words.group().toLowerCase(Locale.ROOT));
            if (found.size() >= MIN_WORDS) {
                return true;
            }
        }
        return false;
    }

    /** The stock pattern is a new object after a language change. */
    private static Pattern wordsWith(Pattern stockWords) {
        if (stockWords != null && stockWords != sStockWords) {
            try {
                sWords = compile(OWN_WORDS + "|" + repaired(stockWords.pattern()));
            } catch (PatternSyntaxException e) {
                sWords = compile(OWN_WORDS);
                HookEntry.logE("FinanceText: stock words not usable, own list only", e);
            }
            sStockWords = stockWords;
        }
        return sWords;
    }

    /** Splits the chains. The other entries stay as they are, because some are expressions. */
    private static String repaired(String stock) {
        if (!CHAIN.matcher(stock).find()) {
            return stock;
        }
        Set<String> words = new LinkedHashSet<>();
        for (String entry : stock.split("\\|")) {
            if (!CHAIN.matcher(entry).find()) {
                if (!entry.trim().isEmpty()) {
                    words.add(entry.trim());
                }
                continue;
            }
            for (String word : CHAIN.split(entry)) {
                if (!word.trim().isEmpty() && !TOO_GENERAL.contains(word.trim())) {
                    words.add(Pattern.quote(word.trim()));
                }
            }
        }
        return String.join("|", words);
    }

    private static Pattern compile(String words) {
        return Pattern.compile(words, Pattern.CASE_INSENSITIVE);
    }
}
