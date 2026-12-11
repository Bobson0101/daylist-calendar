package com.daylist.app;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.Intent;
import android.database.sqlite.SQLiteDatabase;
import android.view.ViewGroup;
import android.widget.EditText;
import androidx.test.core.app.ApplicationProvider;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowSQLiteConnection;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 35})
public class RangeTaskTest {
    private Context context;
    private TaskStore store;

    @Before
    public void setUp() {
        ShadowSQLiteConnection.setDefaultSyncMode("FULL");
        ShadowSQLiteConnection.setDefaultJournalMode("TRUNCATE");
        context = ApplicationProvider.getApplicationContext();
        store = TaskStore.get(context);
        store.getWritableDatabase().delete("tasks", null, null);
    }

    private long add(String start, String end, int color) {
        return store.save(new Task(0, "跨天待辦", "範圍備註", start, end, "09:30", color, false));
    }

    @Test
    public void versionOneDatabaseMigratesWithoutLosingAnyExistingTask() {
        store.close();
        context.deleteDatabase("daylist.db");
        try (SQLiteDatabase legacy = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath("daylist.db"), null)) {
            legacy.execSQL("CREATE TABLE tasks (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, note TEXT NOT NULL DEFAULT '', day TEXT NOT NULL, time TEXT NOT NULL DEFAULT '', done INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL)");
            legacy.execSQL("CREATE INDEX tasks_by_day ON tasks(day, done, time)");
            legacy.execSQL("INSERT INTO tasks VALUES (42, '舊版已完成事項', '保留備註', '2026-12-10', '10:45', 1, 123456)");
            legacy.execSQL("INSERT INTO tasks VALUES (43, '舊版待辦', '', '2026-12-11', '', 0, 123457)");
            legacy.setVersion(1);
        }
        try (TaskStore migrated = new TaskStore(context)) {
            Task task = migrated.find(42);
            assertNotNull(task);
            assertEquals("舊版已完成事項", task.title);
            assertEquals("保留備註", task.note);
            assertEquals("10:45", task.time);
            assertEquals(task.day, task.endDay);
            assertEquals(TaskColors.DEFAULT, task.color);
            assertTrue(task.done);
            assertFalse(migrated.find(43).done);
            assertEquals(5, migrated.getReadableDatabase().getVersion());
            long nextId = migrated.save(new Task(0, "新版跨天", "", "2026-12-11", "2026-12-13", "", TaskColors.VALUES[1], false));
            assertTrue(nextId > 43);
            assertEquals(2, migrated.forDay(LocalDate.of(2026, 12, 11)).size());
            assertEquals(1, migrated.forDay(LocalDate.of(2026, 12, 12)).size());
        }
    }

    @Test
    public void rangesIncludeBothEndpointsAndSpanTheYearBoundary() {
        long id = add("2026-12-30", "2027-01-03", TaskColors.VALUES[1]);
        assertTrue(store.forDay(LocalDate.of(2026, 12, 29)).isEmpty());
        for (LocalDate day = LocalDate.of(2026, 12, 30); !day.isAfter(LocalDate.of(2027, 1, 3)); day = day.plusDays(1)) {
            assertEquals(id, store.forDay(day).get(0).id);
        }
        assertTrue(store.forDay(LocalDate.of(2027, 1, 4)).isEmpty());
        Map<LocalDate, Integer> december = store.monthCounts(YearMonth.of(2026, 12));
        Map<LocalDate, Integer> january = store.monthCounts(YearMonth.of(2027, 1));
        assertEquals(2, december.size());
        assertEquals(3, january.size());
        assertEquals(Integer.valueOf(1), january.get(LocalDate.of(2027, 1, 3)));
    }

    @Test
    public void colorsAndRangesSurviveReopenAndEditsUpdateAllDays() {
        long id = add("2028-02-28", "2028-03-02", TaskColors.VALUES[2]);
        store.close();
        try (TaskStore reopened = new TaskStore(context)) {
            Task task = reopened.find(id);
            assertEquals("2028-03-02", task.endDay);
            assertEquals(TaskColors.VALUES[2], task.color);
            assertEquals(id, reopened.forDay(LocalDate.of(2028, 2, 29)).get(0).id);
            reopened.save(new Task(id, task.title, task.note, task.day, "2028-02-29", "", TaskColors.VALUES[3], true));
            assertTrue(reopened.forDay(LocalDate.of(2028, 3, 1)).isEmpty());
            assertTrue(reopened.forDay(LocalDate.of(2028, 2, 28)).get(0).done);
            assertTrue(reopened.forDay(LocalDate.of(2028, 2, 29)).get(0).done);
            assertEquals(TaskColors.VALUES[3], reopened.find(id).color);
            reopened.delete(id);
            assertTrue(reopened.forDay(LocalDate.of(2028, 2, 29)).isEmpty());
        }
    }

    @Test
    public void reversedRangesAreRejectedBeforeWriting() {
        assertThrows(IllegalArgumentException.class, () -> add("2026-12-12", "2026-12-10", TaskColors.DEFAULT));
        assertTrue(store.forRange(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)).isEmpty());
    }

    @Test
    public void widgetCanCompleteOngoingRangesButCannotChangeExpiredRanges() {
        LocalDate today = LocalDate.now();
        long ongoing = add(today.minusDays(3).toString(), today.plusDays(2).toString(), TaskColors.VALUES[4]);
        long expired = add(today.minusDays(3).toString(), today.minusDays(1).toString(), TaskColors.DEFAULT);
        TodayWidgetProvider widget = new TodayWidgetProvider();
        widget.onReceive(context, new Intent(TodayWidgetProvider.ACTION_SET_DONE).putExtra("task_id", ongoing).putExtra("done", true));
        widget.onReceive(context, new Intent(TodayWidgetProvider.ACTION_SET_DONE).putExtra("task_id", expired).putExtra("done", true));
        assertTrue(store.find(ongoing).done);
        assertFalse(store.find(expired).done);
    }

    @Test
    public void editorSavesTheChosenEndDateAndColor() {
        LocalDate today = LocalDate.now();
        LocalDate end = today.plusDays(4);
        try (ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            activity.findViewById(R.id.main_add).performClick();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            AppDialog editor = ((AppDialog) ShadowDialog.getLatestDialog());
            ((EditText) editor.findViewById(R.id.task_title_input)).setText("有顏色的跨天事項");
            editor.findViewById(R.id.task_end_date).performClick();
            AppDatePicker picker = (AppDatePicker) ((AppDialog) ShadowDialog.getLatestDialog());
            picker.updateDate(end.getYear(), end.getMonthValue() - 1, end.getDayOfMonth());
            picker.getButton(AppDialog.BUTTON_POSITIVE).performClick();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            editor.findViewById(R.id.task_color_picker).findViewWithTag(TaskColors.VALUES[1]).performClick();
            editor.getButton(AppDialog.BUTTON_POSITIVE).performClick();
            assertFalse(editor.isShowing());
            Task saved = store.forDay(today).get(0);
            assertEquals(end.toString(), saved.endDay);
            assertEquals(TaskColors.VALUES[1], saved.color);
            assertEquals(saved.id, store.forDay(end).get(0).id);
            ViewGroup grid = activity.findViewById(R.id.calendar_grid);
            assertTrue(grid instanceof android.widget.GridLayout);
            assertTrue(grid.getChildCount() >= 28);
            android.view.View date = grid.findViewWithTag(today);
            assertNotNull(date);
            assertTrue(date.getContentDescription().toString().contains("有待辦"));
        }
    }
}
