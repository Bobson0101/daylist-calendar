package com.daylist.app;

import static org.junit.Assert.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public class ThinRangesTest {
    private Task range(long id, String start, String end, int color) {
        return new Task(id, "事項" + id, "", start, end, "", TaskColors.VALUES[color], false);
    }

    @Test
    public void aRangeReachesTheWeekEdgeAndContinuesOnEveryFollowingDate() {
        List<ThinRanges.Mark> marks = ThinRanges.marks(List.of(range(1, "2026-12-04", "2026-12-15", 1)),
                LocalDate.of(2026, 11, 29), 5);
        assertEquals(3, marks.size());
        assertEquals(0, marks.get(0).week);
        assertEquals(5, marks.get(0).column);
        assertEquals(2, marks.get(0).span);
        assertFalse(marks.get(0).continuesBefore);
        assertTrue(marks.get(0).continuesAfter);
        assertEquals(0, marks.get(1).column);
        assertEquals(7, marks.get(1).span);
        assertTrue(marks.get(1).continuesBefore);
        assertTrue(marks.get(1).continuesAfter);
        assertEquals(3, marks.get(2).span);
        assertFalse(marks.get(2).continuesAfter);
        Set<LocalDate> covered = new HashSet<>();
        for (ThinRanges.Mark mark : marks) {
            assertEquals(1, mark.colorIndex);
            for (int day = 0; day < mark.span; day++) {
                assertTrue(covered.add(LocalDate.of(2026, 11, 29).plusDays(mark.week * 7L + mark.column + day)));
            }
        }
        assertEquals(12, covered.size());
        assertTrue(covered.contains(LocalDate.of(2026, 12, 4)));
        assertTrue(covered.contains(LocalDate.of(2026, 12, 15)));
    }

    @Test
    public void overlappingSameColorRangesMergeAndEmptyDatesStayEmpty() {
        List<ThinRanges.Mark> marks = ThinRanges.marks(List.of(range(1,"2026-12-01","2026-12-03",2),
                range(2,"2026-12-02","2026-12-04",2), range(3,"2026-12-08","2026-12-09",2)),
                LocalDate.of(2026, 11, 29), 2);
        assertEquals(2, marks.size());
        assertEquals(2, marks.get(0).column);
        assertEquals(4, marks.get(0).span);
        assertEquals(1, marks.get(1).week);
        assertEquals(2, marks.get(1).column);
        assertEquals(2, marks.get(1).span);
    }

    @Test
    public void colorsKeepTheirPositionAcrossMonthsAndTheYearBoundary() {
        Task task = range(1, "2026-12-29", "2027-01-08", 4);
        List<ThinRanges.Mark> december = ThinRanges.marks(List.of(task), LocalDate.of(2026,11,29),5);
        List<ThinRanges.Mark> january = ThinRanges.marks(List.of(task), LocalDate.of(2026,12,27),6);
        assertEquals(1, december.size());
        assertTrue(december.get(0).continuesAfter);
        assertEquals(2, january.size());
        assertEquals(december.get(0).colorIndex, january.get(1).colorIndex);
        assertEquals(2, january.get(0).column);
        assertEquals(6, january.get(1).span);
        assertTrue(january.get(1).continuesBefore);
        assertFalse(january.get(1).continuesAfter);
    }

    @Test
    public void singleDayUsesAColoredLineAndLeapDayIsIncluded() {
        List<ThinRanges.Mark> marks = ThinRanges.marks(List.of(range(1,"2028-02-28","2028-03-01",0),
                range(2,"2028-02-29","2028-02-29",1)),LocalDate.of(2028,2,27),1);
        assertEquals(2,marks.size());
        assertEquals(1,marks.get(0).column);
        assertEquals(3,marks.get(0).span);
        assertEquals(1,marks.get(1).colorIndex);
        assertEquals(2,marks.get(1).column);
        assertEquals(1,marks.get(1).span);
        assertFalse(marks.get(1).continuesBefore);
        assertFalse(marks.get(1).continuesAfter);
    }

    @Test
    public void manyOverlappingItemsUseAtMostSixTracksAndMemosAreIncluded() {
        List<Task> items = new ArrayList<>();
        for (int index=0;index<120;index++) {
            items.add(new Task(index+1,"事項","","2026-12-01","2026-12-05","",TaskColors.VALUES[index%6],false,index%2==0));
        }
        List<ThinRanges.Mark> marks = ThinRanges.marks(items,LocalDate.of(2026,11,29),1);
        assertEquals(6,marks.size());
        Set<Integer> colors = new HashSet<>();
        for (ThinRanges.Mark mark:marks) {
            colors.add(mark.colorIndex);
            assertEquals(5,mark.span);
        }
        assertEquals(6,colors.size());
    }
}
