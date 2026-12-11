package com.daylist.app;

import static org.junit.Assert.*;

import android.appwidget.AppWidgetHostView;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import androidx.test.core.app.ApplicationProvider;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowSQLiteConnection;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 35})
public class DaylistTest {
    private Context context;
    private TaskStore store;
    private LocalDate today;

    @Before
    public void setUp() {
        ShadowSQLiteConnection.setDefaultSyncMode("FULL");
        ShadowSQLiteConnection.setDefaultJournalMode("TRUNCATE");
        context = ApplicationProvider.getApplicationContext();
        store = TaskStore.get(context);
        store.getWritableDatabase().delete("tasks", null, null);
        today = LocalDate.now();
    }

    private long add(String title, LocalDate day, String time, boolean done) {
        return store.save(new Task(0, title, "備註", day.toString(), time, done));
    }

    @Test
    public void dayQueriesAreIsolatedAndSorted() {
        add("隔天事項", today.plusDays(1), "08:00", false);
        add("無指定時間", today, "", false);
        add("下午事項", today, "15:00", false);
        add("完成事項", today, "07:00", true);
        add("上午事項", today, "09:00", false);
        List<Task> tasks = store.forDay(today);
        assertEquals(4, tasks.size());
        assertEquals("上午事項", tasks.get(0).title);
        assertEquals("下午事項", tasks.get(1).title);
        assertEquals("無指定時間", tasks.get(2).title);
        assertEquals("完成事項", tasks.get(3).title);
    }

    @Test
    public void editsAndCompletionSurviveDatabaseReopen() {
        long id = add("原始名稱", today, "09:30", false);
        store.save(new Task(id, "修改後", "新的備註", today.plusDays(1).toString(), "11:45", false));
        store.setDone(id, true);
        store.close();
        TaskStore reopened = new TaskStore(context);
        Task task = reopened.find(id);
        assertNotNull(task);
        assertEquals("修改後", task.title);
        assertEquals("新的備註", task.note);
        assertEquals("11:45", task.time);
        assertTrue(task.done);
        assertTrue(reopened.forDay(today).isEmpty());
        assertEquals(1, reopened.forDay(today.plusDays(1)).size());
        reopened.delete(id);
        assertNull(reopened.find(id));
        reopened.close();
    }

    @Test
    public void monthDotsHandleYearBoundaryAndLeapDay() {
        add("十二月", LocalDate.of(2026, 12, 31), "", false);
        add("一月", LocalDate.of(2027, 1, 1), "", false);
        add("閏日", LocalDate.of(2028, 2, 29), "", false);
        Map<LocalDate, Integer> december = store.monthCounts(YearMonth.of(2026, 12));
        assertEquals(1, december.size());
        assertEquals(Integer.valueOf(1), december.get(LocalDate.of(2026, 12, 31)));
        assertTrue(store.monthCounts(YearMonth.of(2028, 2)).containsKey(LocalDate.of(2028, 2, 29)));
    }

    @Test
    public void blankTitlesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> add("   ", today, "", false));
        assertTrue(store.forDay(today).isEmpty());
    }

    @Test
    public void widgetCompletesOnlyTodaysTaskAndRepeatedTapIsIdempotent() {
        long id = add("今天", today, "", false);
        long old = add("昨天", today.minusDays(1), "", false);
        TodayWidgetProvider widget = new TodayWidgetProvider();
        Intent complete = new Intent(TodayWidgetProvider.ACTION_SET_DONE).putExtra("task_id", id).putExtra("done", true);
        widget.onReceive(context, complete);
        widget.onReceive(context, complete);
        assertTrue(store.find(id).done);
        widget.onReceive(context, new Intent(TodayWidgetProvider.ACTION_SET_DONE).putExtra("task_id", old).putExtra("done", true));
        assertFalse(store.find(old).done);
        widget.onReceive(context, new Intent(TodayWidgetProvider.ACTION_SET_DONE).putExtra("task_id", id).putExtra("done", false));
        assertFalse(store.find(id).done);
    }

    @Test
    public void widgetLayoutsInflateAndShowTodaysCount() {
        add("今天未完成", today, "09:00", false);
        add("今天已完成", today, "", true);
        add("明天", today.plusDays(1), "", false);
        View widget = TodayWidgetProvider.buildViews(context, 7, today).apply(context, new AppWidgetHostView(context));
        assertEquals("剩下 1 項 · 已完成 1 / 2", ((TextView) widget.findViewById(R.id.widget_count)).getText().toString());
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            assertEquals(2, ((android.widget.ListView) widget.findViewById(R.id.widget_list)).getAdapter().getCount());
        }
        View task = TodayWidgetProvider.taskRow(context, store.forDay(today).get(0)).apply(context, null);
        assertEquals("今天未完成", ((TextView) task.findViewById(R.id.widget_task_title)).getText().toString());
    }

    @Test
    public void midnightScheduleUsesLocalDateAcrossDstAndYearBoundary() {
        ZoneId taipei = ZoneId.of("Asia/Taipei");
        LocalDate end = LocalDate.of(2026, 12, 31);
        assertEquals(LocalDate.of(2027, 1, 1).atStartOfDay(taipei).toInstant().toEpochMilli(),
                TodayWidgetProvider.nextMidnightMillis(end, taipei));
        ZoneId newYork = ZoneId.of("America/New_York");
        LocalDate dst = LocalDate.of(2026, 3, 8);
        assertEquals(dst.plusDays(1).atStartOfDay(newYork).toInstant().toEpochMilli(),
                TodayWidgetProvider.nextMidnightMillis(dst, newYork));
    }

    @Test
    public void calendarNavigationAndAddFormWork() {
        try (ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            String originalMonth = ((TextView) activity.findViewById(R.id.month_title)).getText().toString();
            activity.findViewById(R.id.calendar_next).performClick();
            assertNotEquals(originalMonth, ((TextView) activity.findViewById(R.id.month_title)).getText().toString());
            activity.findViewById(R.id.main_today).performClick();
            assertEquals(originalMonth, ((TextView) activity.findViewById(R.id.month_title)).getText().toString());
            activity.findViewById(R.id.main_add).performClick();
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            AppDialog dialog = ((AppDialog) ShadowDialog.getLatestDialog());
            dialog.getButton(AppDialog.BUTTON_POSITIVE).performClick();
            assertTrue(dialog.isShowing());
            assertTrue(store.forDay(today).isEmpty());
            ((EditText) dialog.findViewById(R.id.task_title_input)).setText("整理論文資料");
            ((EditText) dialog.findViewById(R.id.task_note_input)).setText("核對研究方法");
            dialog.getButton(AppDialog.BUTTON_POSITIVE).performClick();
            assertFalse(dialog.isShowing());
            assertEquals("整理論文資料", store.forDay(today).get(0).title);
            assertTrue(allText(activity.findViewById(R.id.task_container)).contains("整理論文資料"));
        }
    }

    @Test
    public void activityResumesWithWidgetChanges() {
        long id = add("小工具勾選測試", today, "", false);
        try (ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            TodayWidgetProvider widget = new TodayWidgetProvider();
            widget.onReceive(context, new Intent(TodayWidgetProvider.ACTION_SET_DONE).putExtra("task_id", id).putExtra("done", true));
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            controller.pause().resume();
            assertTrue(allText(controller.get().findViewById(R.id.task_container)).contains("已完成"));
        }
    }

    @Test
    public void widgetFactoryLoadsEveryRowWithoutDeletingTasks() {
        for (int i = 0; i < 85; i++) {
            add("事項 " + i, today, "", false);
        }
        TodayWidgetService.Factory factory = new TodayWidgetService.Factory(context);
        factory.onCreate();
        assertEquals(85, factory.getCount());
        assertEquals(85, store.forDay(today).size());
        assertNotNull(factory.getViewAt(0));
        assertNotNull(factory.getViewAt(84));
        assertNull(factory.getViewAt(85));
        store.setDone(factory.getItemId(0), true);
        factory.onDataSetChanged();
        assertFalse(store.find(factory.getItemId(0)).done);
    }

    private String allText(View view) {
        StringBuilder text = new StringBuilder();
        if (view instanceof TextView) {
            text.append(((TextView) view).getText());
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                text.append(allText(group.getChildAt(i)));
            }
        }
        return text.toString();
    }
}
