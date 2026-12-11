package com.daylist.app;

import static org.junit.Assert.*;

import android.app.Application;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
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
import org.robolectric.shadows.ShadowAppWidgetManager;
import org.robolectric.shadows.ShadowSQLiteConnection;
import org.robolectric.shadows.ShadowToast;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,35})
public class MemoWidgetTest {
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

    private long note(String title,String body,LocalDate date) {
        return store.save(new Task(0,title,body,date.toString(),date.toString(),"",TaskColors.VALUES[3],false,true));
    }

    @Test
    public void notebookIncludesPastFutureAndCurrentMemosAndKeepsTasksSeparate() {
        long past=note("過去記事","持續保留的內容",today.minusYears(1));
        note("未來記事","未來日期也保留",today.plusMonths(1));
        note("今天記事","今天的內容",today);
        store.save(new Task(0,"今天待辦","",today.toString(),"",false));
        assertEquals(3,store.allMemos().size());
        assertTrue(store.allMemos().stream().anyMatch(task->task.id==past));
        View widget=TodayWidgetProvider.buildViews(context,7,today).apply(context,new AppWidgetHostView(context));
        assertEquals("剩下 1 項 · 已完成 0 / 1 · 記事 3",((TextView)widget.findViewById(R.id.widget_count)).getText().toString());
        assertEquals(4,WidgetItems.load(context,today).size());
        assertNotNull(widget.findViewById(R.id.widget_content));
        View row=TodayWidgetProvider.memoRow(context,store.find(past)).apply(context,null);
        assertEquals("持續保留的內容",((TextView)row.findViewById(R.id.widget_memo_body)).getText().toString());
        assertNull(row.findViewById(R.id.widget_check));
    }

    @Test
    public void memoFactoryKeepsEveryMemoBeyondEightyAndRefreshesContent() {
        for(int index=0;index<85;index++) note("記事 "+index,"原本內容",today.minusDays(index));
        MemoWidgetService.Factory factory=new MemoWidgetService.Factory(context);
        factory.onCreate();
        assertEquals(85,factory.getCount());
        assertNotNull(factory.getViewAt(84));
        assertNull(factory.getViewAt(85));
        Task first=store.find(factory.getItemId(0));
        store.save(new Task(first.id,first.title,"更新後內容",first.day,first.endDay,"",first.color,false,true));
        factory.onDataSetChanged();
        View row=factory.getViewAt(0).apply(context,null);
        assertEquals("更新後內容",((TextView)row.findViewById(R.id.widget_memo_body)).getText().toString());
        store.delete(first.id);
        factory.onDataSetChanged();
        assertEquals(84,factory.getCount());
    }

    @Test
    public void widgetOpensTheCorrectOldMemoAndSavingOrDeletingRefreshesTheWidget() {
        long id=note("舊記事","原本內容",today.minusMonths(2));
        ShadowAppWidgetManager manager=Shadows.shadowOf(AppWidgetManager.getInstance(context));
        manager.setAlwaysRecreateViewsDuringUpdate(true);
        int widgetId=manager.createWidget(TodayWidgetProvider.class,R.layout.widget_today);
        Intent open=new Intent(context,MainActivity.class).putExtra(MainActivity.EXTRA_EDIT_MEMO,id);
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class,open).setup()) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            AppDialog editor=((AppDialog) ShadowDialog.getLatestDialog());
            assertEquals("舊記事",((EditText)editor.findViewById(R.id.task_title_input)).getText().toString());
            ((EditText)editor.findViewById(R.id.task_note_input)).setText("已更新記事本\n第二行內容");
            editor.getButton(AppDialog.BUTTON_POSITIVE).performClick();
            assertEquals("已更新記事本\n第二行內容",store.find(id).note);
            View widget=manager.getViewFor(widgetId);
            assertEquals("記事本 1 則 · 點內容編輯",((TextView)widget.findViewById(R.id.widget_count)).getText().toString());
            if(android.os.Build.VERSION.SDK_INT>=31) {
                android.widget.ListView list=widget.findViewById(R.id.widget_list);
                View row=list.getAdapter().getView(0,null,list);
                assertEquals("已更新記事本\n第二行內容",((TextView)row.findViewById(R.id.widget_memo_body)).getText().toString());
            }
            controller.newIntent(new Intent(context,MainActivity.class).putExtra(MainActivity.EXTRA_EDIT_MEMO,id));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            AppDialog delete=((AppDialog) ShadowDialog.getLatestDialog());
            delete.getButton(AppDialog.BUTTON_NEUTRAL).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            ((AppDialog) ShadowDialog.getLatestDialog()).getButton(AppDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertNull(store.find(id));
            assertTrue(WidgetItems.load(context,today).isEmpty());
            assertTrue(((TextView)manager.getViewFor(widgetId).findViewById(R.id.widget_count)).getText().toString().contains("今天"));
        }
    }

    @Test
    public void widgetPencilOpensANewMemoAndBodyOnlyWritingCreatesATitle() {
        View widget=TodayWidgetProvider.buildViews(context,7,today).apply(context,new AppWidgetHostView(context));
        widget.findViewById(R.id.widget_memo_add).performClick();
        Intent launch=Shadows.shadowOf((Application)context).getNextStartedActivity();
        assertNotNull(launch);
        assertTrue(launch.getBooleanExtra(MainActivity.EXTRA_ADD_MEMO,false));
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class,launch).setup()) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            AppDialog editor=((AppDialog) ShadowDialog.getLatestDialog());
            EditText body=editor.findViewById(R.id.task_note_input);
            assertTrue(body.getMinLines()>=6);
            body.setText("新的記事第一行\n繼續記錄第二行");
            editor.getButton(AppDialog.BUTTON_POSITIVE).performClick();
            assertFalse(editor.isShowing());
            Task saved=store.allMemos().get(0);
            assertEquals("新的記事第一行",saved.title);
            assertEquals("新的記事第一行\n繼續記錄第二行",saved.note);
            assertTrue(saved.memo);
            assertEquals(today.toString(),saved.day);
        }
    }

    @Test
    public void onlyMemosUseTheNotebookSpaceAndStaleDeletedMemoDoesNotOpen() {
        long id=note("只有記事","原本內容",today.minusDays(3));
        View widget=TodayWidgetProvider.buildViews(context,7,today).apply(context,new AppWidgetHostView(context));
        assertEquals(1,WidgetItems.load(context,today).size());
        assertNotNull(widget.findViewById(R.id.widget_list));
        assertEquals("記事本 1 則 · 點內容編輯",((TextView)widget.findViewById(R.id.widget_count)).getText().toString());
        store.delete(id);
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class,
                new Intent(context,MainActivity.class).putExtra(MainActivity.EXTRA_EDIT_MEMO,id)).setup()) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(ShadowToast.getTextOfLatestToast().contains("已被刪除"));
            assertTrue(store.allMemos().isEmpty());
        }
    }
}
