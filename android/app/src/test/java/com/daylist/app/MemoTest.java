package com.daylist.app;

import static org.junit.Assert.*;

import android.appwidget.AppWidgetHostView;
import android.content.Context;
import android.content.Intent;
import android.database.sqlite.SQLiteDatabase;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import androidx.test.core.app.ApplicationProvider;
import java.time.LocalDate;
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
@Config(sdk={28,35})
public class MemoTest {
    private Context context;
    private TaskStore store;
    private LocalDate today;

    @Before
    public void setUp() {
        ShadowSQLiteConnection.setDefaultSyncMode("FULL");
        ShadowSQLiteConnection.setDefaultJournalMode("TRUNCATE");
        context=ApplicationProvider.getApplicationContext();
        store=TaskStore.get(context);
        store.getWritableDatabase().delete("tasks",null,null);
        today=LocalDate.now();
    }

    private long memo(String title,String body) {
        return store.save(new Task(0,title,body,today.toString(),today.plusDays(2).toString(),"09:00",TaskColors.VALUES[3],true,true));
    }

    @Test
    public void versionTwoUpgradePreservesEveryRangeColorAndCompletionFlag() {
        store.close();
        context.deleteDatabase("daylist.db");
        try(SQLiteDatabase legacy=SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath("daylist.db"),null)) {
            legacy.execSQL("CREATE TABLE tasks (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, note TEXT NOT NULL, day TEXT NOT NULL, end_day TEXT NOT NULL, color INTEGER NOT NULL, time TEXT NOT NULL, done INTEGER NOT NULL, created_at INTEGER NOT NULL)");
            legacy.execSQL("INSERT INTO tasks VALUES (41,'原有跨天','保留文字','2026-12-08','2026-12-15',?, '10:30',1,123)",new Object[]{TaskColors.VALUES[2]});
            legacy.setVersion(2);
        }
        try(TaskStore upgraded=new TaskStore(context)) {
            Task old=upgraded.find(41);
            assertEquals("原有跨天",old.title);
            assertEquals("保留文字",old.note);
            assertEquals("2026-12-15",old.endDay);
            assertEquals(TaskColors.VALUES[2],old.color);
            assertEquals("10:30",old.time);
            assertTrue(old.done);
            assertFalse(old.memo);
            assertEquals(5,upgraded.getReadableDatabase().getVersion());
            long id=upgraded.save(new Task(0,"新的備忘錄","內容","2026-12-10","2026-12-12","",TaskColors.DEFAULT,false,true));
            assertTrue(id>41);
            assertEquals(1,upgraded.forDay(LocalDate.of(2026,12,10)).size());
            assertEquals(id,upgraded.memosForDay(LocalDate.of(2026,12,12)).get(0).id);
        }
    }

    @Test
    public void memoRangeAndColorSurviveReopenAndDoNotBecomeTasks() {
        long id=memo("測試備忘錄","第一行\n第二行");
        store.close();
        try(TaskStore reopened=new TaskStore(context)) {
            Task note=reopened.find(id);
            assertTrue(note.memo);
            assertFalse(note.done);
            assertEquals("",note.time);
            assertEquals("第一行\n第二行",note.note);
            assertEquals(TaskColors.VALUES[3],note.color);
            assertTrue(reopened.forDay(today).isEmpty());
            assertEquals(id,reopened.memosForDay(today.plusDays(2)).get(0).id);
            assertTrue(reopened.memosForDay(today.plusDays(3)).isEmpty());
            reopened.setDone(id,true);
            assertFalse(reopened.find(id).done);
        }
    }

    @Test
    public void widgetCountsOnlyTasksAndCannotCompleteAMemo() {
        store.save(new Task(0,"今天待辦","",today.toString(),"",false));
        long note=memo("備忘錄","不計入待辦");
        View widget=TodayWidgetProvider.buildViews(context,7,today).apply(context,new AppWidgetHostView(context));
        assertEquals("剩下 1 項 · 已完成 0 / 1 · 記事 1",((TextView)widget.findViewById(R.id.widget_count)).getText().toString());
        new TodayWidgetProvider().onReceive(context,new Intent(TodayWidgetProvider.ACTION_SET_DONE).putExtra("task_id",note).putExtra("done",true));
        assertFalse(store.find(note).done);
        TodayWidgetService.Factory factory=new TodayWidgetService.Factory(context);
        factory.onCreate();
        assertEquals(2,factory.getCount());
    }

    @Test
    public void addEditAndDeleteMemoFromTheSharedDateView() {
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=controller.get();
            activity.findViewById(R.id.main_memo_add).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            AppDialog editor=((AppDialog) ShadowDialog.getLatestDialog());
            ((EditText)editor.findViewById(R.id.task_title_input)).setText("會議重點");
            ((EditText)editor.findViewById(R.id.task_note_input)).setText("確認驗證時程\n週五回覆結果");
            editor.findViewById(R.id.task_color_picker).findViewWithTag(TaskColors.VALUES[3]).performClick();
            editor.getButton(AppDialog.BUTTON_POSITIVE).performClick();
            assertFalse(editor.isShowing());
            Task saved=store.memosForDay(today).get(0);
            assertTrue(saved.memo);
            assertEquals(TaskColors.VALUES[3],saved.color);
            assertTrue(store.forDay(today).isEmpty());
            ViewGroup memoContainer=activity.findViewById(R.id.memo_container);
            assertEquals(0,countChecks(memoContainer));
            assertTrue(allText(memoContainer).contains("確認驗證時程"));
            memoContainer.getChildAt(1).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            AppDialog edit=((AppDialog) ShadowDialog.getLatestDialog());
            ((EditText)edit.findViewById(R.id.task_note_input)).setText("更新後的備忘錄內容");
            edit.getButton(AppDialog.BUTTON_POSITIVE).performClick();
            assertEquals("更新後的備忘錄內容",store.find(saved.id).note);
            ((ViewGroup)activity.findViewById(R.id.memo_container)).getChildAt(1).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            AppDialog delete=((AppDialog) ShadowDialog.getLatestDialog());
            delete.getButton(AppDialog.BUTTON_NEUTRAL).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            ((AppDialog) ShadowDialog.getLatestDialog()).getButton(AppDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertNull(store.find(saved.id));
        }
    }

    private int countChecks(View view) {
        int total=view instanceof AppCheck?1:0;
        if(view instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)view;
            for(int index=0;index<group.getChildCount();index++) total+=countChecks(group.getChildAt(index));
        }
        return total;
    }

    private String allText(View view) {
        StringBuilder text=new StringBuilder(view instanceof TextView?((TextView)view).getText():"");
        if(view instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)view;
            for(int index=0;index<group.getChildCount();index++) text.append(allText(group.getChildAt(index)));
        }
        return text.toString();
    }
}
