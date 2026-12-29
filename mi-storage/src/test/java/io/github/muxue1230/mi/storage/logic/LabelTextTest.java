package io.github.muxue1230.mi.storage.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 标签文本（LabelText）单测：清洗 / 限长 / 控制字符 / 空标签。 */
class LabelTextTest {

    @Test
    void nullAndBlankBecomeEmpty() {
        assertEquals("", LabelText.sanitize(null));
        assertEquals("", LabelText.sanitize(""));
        assertEquals("", LabelText.sanitize("   \t  "));
        assertTrue(LabelText.isEmpty(null));
        assertTrue(LabelText.isEmpty("   "));
        assertFalse(LabelText.isEmpty("ZONE-A"));
    }

    @Test
    void trimsAndStripsControlCharacters() {
        assertEquals("ZONE-COLD", LabelText.sanitize("  ZONE-COLD  "), "去首尾空白");
        assertEquals("AB", LabelText.sanitize("A\nB\r\t"), "去控制字符");
        assertEquals("A B", LabelText.sanitize("A B"), "中间空格保留");
    }

    @Test
    void truncatesToMaxLength() {
        String longText = "X".repeat(LabelText.MAX_LENGTH + 20);
        String result = LabelText.sanitize(longText);
        assertEquals(LabelText.MAX_LENGTH, result.length(), "超长截断到上限");
        assertEquals("X".repeat(LabelText.MAX_LENGTH), result);
    }

    @Test
    void keepsUnicodeText() {
        assertEquals("冷库区A", LabelText.sanitize("  冷库区A "));
    }
}
