package com.daylist.app;

import static org.junit.Assert.*;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import androidx.test.core.app.ApplicationProvider;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,35})
public class UnifiedWidgetTest {
    private Context context;
    private TaskStore store;
    private LocalDate today;

    @Before public void setUp() {
        context=ApplicationProvider.getApplicationContext();
        store=TaskStore.get(context);
        store.getWritableDatabase().delete("tasks",null,null);
        today=LocalDate.now();
    }

    private long task(String title,LocalDate day,boolean done) {
        return store.save(new Task(0,title,"",day.toString(),"",done));
    }

    @Test public void tasksAndMemosShareOneOrderedCollectionAndKeepAllRows() {
        task("未完成一",today,false);
        task("已完成",today,true);
        long note=store.save(new Task(0,"記事本","過去記事",today.minusMonths(1).toString(),today.minusMonths(1).toString(),"",TaskColors.VALUES[3],false,true));
        task("未完成二",today,false);
        List<Task> items=WidgetItems.load(context,today);
        assertEquals(4,items.size());
        assertFalse(items.get(0).done);
        assertFalse(items.get(1).done);
        assertEquals(note,items.get(2).id);
        assertTrue(items.get(3).done);
        TodayWidgetService.Factory factory=new TodayWidgetService.Factory(context);
        factory.onCreate();
        assertEquals(4,factory.getCount());
        assertEquals(2,factory.getViewTypeCount());
        assertNotNull(factory.getViewAt(2).apply(context,null).findViewById(R.id.widget_memo_body));
    }

    @Test public void emptyMemoCollectionLeavesAllSpaceForUnlimitedTasks() {
        for(int index=0;index<95;index++) task("待辦 "+index,today,false);
        TodayWidgetService.Factory factory=new TodayWidgetService.Factory(context);
        factory.onCreate();
        assertEquals(95,factory.getCount());
        assertNotNull(factory.getViewAt(94));
        HashSet<Long> ids=new HashSet<>();
        for(int index=0;index<factory.getCount();index++) assertTrue(ids.add(factory.getItemId(index)));
    }

    @Test public void taskActionFinishesWithoutOpeningTheAppAndIsIdempotent() {
        long id=task("點選完成",today,false);
        Intent action=new Intent(context,WidgetActionActivity.class).putExtra("task_id",id).putExtra("done",true);
        try(ActivityController<WidgetActionActivity> controller=Robolectric.buildActivity(WidgetActionActivity.class,action).create()) {
            assertTrue(controller.get().isFinishing());
            assertTrue(store.find(id).done);
        }
        try(ActivityController<WidgetActionActivity> ignored=Robolectric.buildActivity(WidgetActionActivity.class,action).create()) {
            assertTrue(store.find(id).done);
        }
        assertNull(Shadows.shadowOf((Application)context).getNextStartedActivity());
        long expired=task("舊日期",today.minusDays(1),false);
        try(ActivityController<WidgetActionActivity> ignored=Robolectric.buildActivity(WidgetActionActivity.class,
                new Intent(context,WidgetActionActivity.class).putExtra("task_id",expired).putExtra("done",true)).create()) {
            assertFalse(store.find(expired).done);
        }
    }

    @Test public void broadcastTaskClickNeverStartsAnActivityAndTogglesBothWays() {
        long id=task("直接完成",today,false);
        TodayWidgetProvider provider=new TodayWidgetProvider();
        provider.onReceive(context,new Intent(context,TodayWidgetProvider.class).setAction(TodayWidgetProvider.ACTION_ITEM).putExtra("task_id",id).putExtra("done",true));
        assertTrue(store.find(id).done);
        assertNull(Shadows.shadowOf((Application)context).getNextStartedActivity());
        provider.onReceive(context,new Intent(context,TodayWidgetProvider.class).setAction(TodayWidgetProvider.ACTION_ITEM).putExtra("task_id",id).putExtra("done",false));
        assertFalse(store.find(id).done);
        assertNull(Shadows.shadowOf((Application)context).getNextStartedActivity());
        View widget=TodayWidgetProvider.buildViews(context,17,today).apply(context,new android.appwidget.AppWidgetHostView(context));
        android.app.PendingIntent template=(android.app.PendingIntent)widget.findViewById(R.id.widget_list).getTag();
        assertNotNull(template);
        assertFalse(Shadows.shadowOf(template).isActivityIntent());
        assertEquals(TodayWidgetProvider.class.getName(),Shadows.shadowOf(template).getSavedIntent().getComponent().getClassName());
    }

    @Test public void broadcastMemoClickStillOpensTheCorrectEditor() {
        long id=store.save(new Task(0,"記事本","內容",today.toString(),today.toString(),"",TaskColors.DEFAULT,false,true));
        new TodayWidgetProvider().onReceive(context,new Intent(context,TodayWidgetProvider.class).setAction(TodayWidgetProvider.ACTION_ITEM).putExtra(MainActivity.EXTRA_EDIT_MEMO,id));
        Intent opened=Shadows.shadowOf((Application)context).getNextStartedActivity();
        assertNotNull(opened);
        assertEquals(id,opened.getLongExtra(MainActivity.EXTRA_EDIT_MEMO,-1));
        assertFalse(store.find(id).done);
    }

    @Test public void memoActionOpensTheCorrectMemoWithoutChangingCompletion() {
        long id=store.save(new Task(0,"記事本","內容",today.toString(),today.toString(),"",TaskColors.DEFAULT,false,true));
        Intent click=new Intent(context,WidgetActionActivity.class).putExtra(MainActivity.EXTRA_EDIT_MEMO,id);
        try(ActivityController<WidgetActionActivity> controller=Robolectric.buildActivity(WidgetActionActivity.class,click).create()) {
            assertTrue(controller.get().isFinishing());
            Intent open=Shadows.shadowOf((Application)context).getNextStartedActivity();
            assertNotNull(open);
            assertEquals(MainActivity.class.getName(),open.getComponent().getClassName());
            assertEquals(id,open.getLongExtra(MainActivity.EXTRA_EDIT_MEMO,-1));
            assertFalse(store.find(id).done);
        }
    }
}
