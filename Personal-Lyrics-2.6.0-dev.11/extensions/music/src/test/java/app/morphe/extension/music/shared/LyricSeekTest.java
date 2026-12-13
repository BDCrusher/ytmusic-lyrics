package app.morphe.extension.music.shared;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public final class LyricSeekTest {
    @Test
    public void tapKeepsTheExactTimestampInTheFinalHalfSecond() {
        assertEquals(179_800L, VideoInformation.resolveSeekPosition(179_800L, 180_000L, true));
        assertEquals(Integer.MAX_VALUE, VideoInformation.resolveSeekPosition(179_800L, 180_000L, false));
    }

    @Test
    public void tapClampsToThePlayableRange() {
        assertEquals(0L, VideoInformation.resolveSeekPosition(-200L, 180_000L, true));
        assertEquals(179_999L, VideoInformation.resolveSeekPosition(180_000L, 180_000L, true));
    }
}
