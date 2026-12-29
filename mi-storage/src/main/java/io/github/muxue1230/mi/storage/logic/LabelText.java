package io.github.muxue1230.mi.storage.logic;

/**
 * 标签文本的纯逻辑：清洗（去控制字符、去首尾空白）与长度上限。
 *
 * <p>标签可用于工业箱 / 货架控制器（{@code DataLabeled}）与托盘记录
 * （{@code PalletRecord.label}），分拣器与扫描门按 {@code label:<子串>} 匹配。</p>
 */
public final class LabelText {
    /** 标签最大长度（字符）。 */
    public static final int MAX_LENGTH = 64;

    private LabelText() {}

    /** 清洗标签文本：null → 空串；去控制字符、截断到上限、去首尾空白。 */
    public static String sanitize(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(Math.min(trimmed.length(), MAX_LENGTH));
        for (int i = 0; i < trimmed.length() && out.length() < MAX_LENGTH; i++) {
            char c = trimmed.charAt(i);
            if (!Character.isISOControl(c)) {
                out.append(c);
            }
        }
        return out.toString().trim();
    }

    /** 清洗后是否为空（空标签表示清除标签）。 */
    public static boolean isEmpty(String raw) {
        return sanitize(raw).isEmpty();
    }
}
