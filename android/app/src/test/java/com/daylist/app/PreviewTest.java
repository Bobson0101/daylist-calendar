package com.daylist.app;

import static org.junit.Assert.*;

import android.appwidget.AppWidgetHostView;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.test.core.app.ApplicationProvider;
import java.io.File;
import java.io.FileOutputStream;
import java.time.LocalDate;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rTW-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PreviewTest {
    private TaskStore seed() {
        Context context=ApplicationProvider.getApplicationContext();
        TaskStore store=TaskStore.get(context);
        store.getWritableDatabase().delete("tasks",null,null);
        LocalDate today=LocalDate.now();
        store.save(new Task(0,"整理論文研究背景","確認研究問題與參考文獻",today.minusDays(2).toString(),today.plusDays(3).toString(),"09:00",TaskColors.VALUES[1],false));
        store.save(new Task(0,"會議備忘錄","確認測試時程與驗證重點。\n週五前回覆討論結果。",today.toString(),today.plusDays(3).toString(),"",TaskColors.VALUES[3],false,true));
        store.save(new Task(0,"閱讀 20 分鐘","",today.toString(),today.toString(),"",TaskColors.VALUES[2],true));
        LocalDate end=today.withDayOfMonth(today.lengthOfMonth());
        store.save(new Task(0,"跨月專案安排","",end.minusDays(2).toString(),end.plusDays(3).toString(),"",TaskColors.VALUES[4],false));
        return store;
    }

    private View layout(MainActivity activity,int width,int height) {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        View root=activity.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        root.layout(0,0,width,height);
        return root;
    }

    @Test
    public void portraitShowsCalendarTasksAndMemoTogetherAndKeepsCalendarStillWhileScrolling() throws Exception {
        seed();
        Context context=ApplicationProvider.getApplicationContext();
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=controller.get();
            View root=layout(activity,822,1782);
            verifyDates(activity);
            Rect calendar=new Rect();
            Rect agenda=new Rect();
            Rect memo=new Rect();
            Rect add=new Rect();
            assertTrue(activity.findViewById(R.id.calendar_card).getGlobalVisibleRect(calendar));
            assertTrue(activity.findViewById(R.id.agenda_scroll).getGlobalVisibleRect(agenda));
            assertTrue(activity.findViewById(R.id.memo_container).getGlobalVisibleRect(memo));
            assertTrue(activity.findViewById(R.id.main_add).getGlobalVisibleRect(add));
            assertTrue(calendar.bottom<=agenda.top);
            assertTrue(memo.bottom<=add.top);
            assertTrue(add.height()>=96);
            assertTrue(add.bottom<=1782);
            View calendarView=activity.findViewById(R.id.calendar_card);
            assertTrue(calendarView.getHeight()<800);
            save(root,"phone.png",822,1782);
            save(calendarView,"calendar.png",calendarView.getWidth(),calendarView.getHeight());
            View cards=activity.findViewById(R.id.task_container);
            save(cards,"agenda.png",cards.getWidth(),cards.getHeight());
            ScrollView agendaScroll=activity.findViewById(R.id.agenda_scroll);
            agendaScroll.scrollTo(0,10000);
            Rect after=new Rect();
            assertTrue(activity.findViewById(R.id.calendar_card).getGlobalVisibleRect(after));
            assertEquals(calendar,after);
            View widget=TodayWidgetProvider.buildViews(context,7,LocalDate.now()).apply(context,new AppWidgetHostView(context));
            widget.measure(View.MeasureSpec.makeMeasureSpec(680,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(800,View.MeasureSpec.EXACTLY));
            widget.layout(0,0,680,800);
            assertEquals("剩下 1 項 · 已完成 1 / 2 · 記事 1",((TextView)widget.findViewById(R.id.widget_count)).getText().toString());
            save(widget,"widget.png",680,800);
            activity.findViewById(R.id.main_memo_add).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            AppDialog editor=((AppDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog());
            ((android.widget.EditText)editor.findViewById(R.id.task_title_input)).setText("會議記事本");
            ((android.widget.EditText)editor.findViewById(R.id.task_note_input)).setText("確認測試時程與驗證重點。\n週五前回覆討論結果。\n\n待確認：\n預充時序與量測紀錄");
            View editorView=editor.getWindow().getDecorView();
            editorView.measure(View.MeasureSpec.makeMeasureSpec(780,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1560,View.MeasureSpec.EXACTLY));
            editorView.layout(0,0,780,1560);
            assertActionsInside(editor,editorView);
            save(editorView,"editor.png",780,1560);
            editor.dismiss();
        }
    }

    @Test
    @Config(qualifiers="zh-rTW-w320dp-h720dp-xhdpi")
    public void aSixWeekMonthAndManyOverlapsDoNotHideTheAgendaOrGrowTheCalendar() throws Exception {
        Context context=ApplicationProvider.getApplicationContext();
        TaskStore store=TaskStore.get(context);
        store.getWritableDatabase().delete("tasks",null,null);
        for(int index=0;index<30;index++) {
            store.save(new Task(0,"跨天事項 "+index,"","2026-05-14","2026-05-20","",TaskColors.VALUES[index%6],false));
        }
        Bundle state=new Bundle();
        state.putString("selected","2026-05-15");
        state.putString("month","2026-05");
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).create(state).start().resume().visible()) {
            MainActivity activity=controller.get();
            View root=layout(activity,640,1440);
            verifyDates(activity);
            GridLayout grid=activity.findViewById(R.id.calendar_grid);
            assertEquals(42,grid.getChildCount());
            View calendar=activity.findViewById(R.id.calendar_card);
            assertTrue(calendar.getHeight()<=800);
            Rect agenda=new Rect();
            Rect heading=new Rect();
            Rect add=new Rect();
            assertTrue(activity.findViewById(R.id.agenda_scroll).getGlobalVisibleRect(agenda));
            assertTrue(activity.findViewById(R.id.day_heading).getGlobalVisibleRect(heading));
            assertTrue(activity.findViewById(R.id.main_add).getGlobalVisibleRect(add));
            assertTrue(agenda.height()>=200);
            assertTrue(heading.bottom<=add.top);
            assertTrue(add.bottom<=1440);
            save(root,"phone-small.png",640,1440);
            save(calendar,"calendar-small.png",calendar.getWidth(),calendar.getHeight());
        }
    }

    @Test
    @Config(qualifiers="zh-rTW-w720dp-h360dp-land-xhdpi")
    public void landscapeUsesSeparateSideBySidePanes() throws Exception {
        seed();
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=controller.get();
            View root=layout(activity,1440,720);
            Rect calendar=new Rect();
            Rect agenda=new Rect();
            assertTrue(activity.findViewById(R.id.calendar_scroll).getGlobalVisibleRect(calendar));
            assertTrue(activity.findViewById(R.id.agenda_scroll).getGlobalVisibleRect(agenda));
            assertTrue(calendar.right<agenda.left);
            assertEquals(calendar.top,agenda.top);
            save(root,"phone-landscape.png",1440,720);
        }
    }

    @Test
    public void rangeOverlayLetsDateTapsThroughAndShowsTheCorrectDaysList() {
        seed();
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=controller.get();
            layout(activity,822,1782);
            GridLayout grid=activity.findViewById(R.id.calendar_grid);
            LocalDate next=LocalDate.now().plusDays(1);
            View cell=grid.findViewWithTag(next);
            assertNotNull(cell);
            FrameLayout frame=(FrameLayout)grid.getParent();
            float x=cell.getLeft()+cell.getWidth()/2f;
            float y=cell.getTop()+88;
            MotionEvent down=MotionEvent.obtain(0,0,MotionEvent.ACTION_DOWN,x,y,0);
            MotionEvent up=MotionEvent.obtain(0,10,MotionEvent.ACTION_UP,x,y,0);
            frame.dispatchTouchEvent(down);
            frame.dispatchTouchEvent(up);
            down.recycle();
            up.recycle();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(next.getMonthValue()+"月"+next.getDayOfMonth()+"日的清單",((TextView)activity.findViewById(R.id.day_heading)).getText().toString());
        }
    }

    @Test
    public void reminderEditorShowsItsDateTimeAndPermissionStatus() throws Exception {
        Context context=ApplicationProvider.getApplicationContext();
        Shadows.shadowOf((android.app.Application)context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true);
        TaskStore store=TaskStore.get(context);
        store.getWritableDatabase().delete("tasks",null,null);
        LocalDate tomorrow=LocalDate.now().plusDays(1);
        long id=store.save(new Task(0,"核對韌體測試結果","確認記錄及測試報告",tomorrow.toString(),tomorrow.toString(),
                "09:30",TaskColors.VALUES[1],false,false,tomorrow.atTime(9,0).toString()));
        android.content.Intent open=new android.content.Intent(context,MainActivity.class).putExtra(MainActivity.EXTRA_OPEN_TASK,id);
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class,open).setup()) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            AppDialog editor=((AppDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog());
            assertTrue(((AppCheck)editor.findViewById(R.id.task_reminder_enabled)).isChecked());
            assertEquals("09:00",((TextView)editor.findViewById(R.id.task_reminder_time)).getText().toString());
            assertEquals("通知與準時提醒已開啟。",((TextView)editor.findViewById(R.id.task_reminder_status)).getText().toString());
            View view=editor.getWindow().getDecorView();
            view.measure(View.MeasureSpec.makeMeasureSpec(780,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1560,View.MeasureSpec.EXACTLY));
            view.layout(0,0,780,1560);
            save(view,"reminder-editor.png",780,1560);
            editor.dismiss();
        }
    }

    @Test
    public void sharedWidgetUsesTheWholeListForTasksWhenThereAreNoMemos() throws Exception {
        Context context=ApplicationProvider.getApplicationContext();
        TaskStore store=TaskStore.get(context);
        store.getWritableDatabase().delete("tasks",null,null);
        String today=LocalDate.now().toString();
        String[] names={"確認韌體測試結果","整理論文研究背景","回覆會議討論重點","閱讀論文 20 分鐘","核對明日行程","整理待確認事項","準備下週報告","同步專案進度"};
        for(int index=0;index<names.length;index++) {
            store.save(new Task(0,names[index],"",today,today,String.format(java.util.Locale.ROOT,"%02d:00",index+9),TaskColors.VALUES[index%6],false));
        }
        View widget=TodayWidgetProvider.buildViews(context,8,LocalDate.now()).apply(context,new AppWidgetHostView(context));
        widget.measure(View.MeasureSpec.makeMeasureSpec(680,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(800,View.MeasureSpec.EXACTLY));
        widget.layout(0,0,680,800);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        android.widget.ListView list=widget.findViewById(R.id.widget_list);
        assertEquals(8,list.getAdapter().getCount());
        assertTrue(list.getChildCount()>=4);
        assertTrue(list.getChildAt(3).getBottom()<=list.getHeight());
        assertEquals(View.GONE,widget.findViewById(R.id.widget_empty).getVisibility());
        assertTrue(list.getHeight()>widget.getHeight()/2);
        save(widget,"widget-tasks.png",680,800);
    }

    @Test
    public void lineEditorShowsTheLeadAndCalculatedSendTime() throws Exception {
        Context context=ApplicationProvider.getApplicationContext();
        LineSettings.KeyProvider originalKey=LineSettings.keyProvider;
        LineSettings.keyProvider=()->new javax.crypto.spec.SecretKeySpec(new byte[32],"AES");
        try {
            LineSettings.save(context,new LineSettings.Config("test-only-token-for-preview-0000000000","U0123456789abcdef0123456789abcdef"));
            TaskStore store=TaskStore.get(context);
            store.getWritableDatabase().delete("tasks",null,null);
            LocalDate tomorrow=LocalDate.now().plusDays(1);
            long id=store.save(new Task(0,"核對韌體測試結果","確認記錄及測試報告",tomorrow.toString(),tomorrow.toString(),"09:30",TaskColors.VALUES[1],false,false,"",30));
            android.content.Intent open=new android.content.Intent(context,MainActivity.class).putExtra(MainActivity.EXTRA_OPEN_TASK,id);
            try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class,open).setup()) {
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                AppDialog editor=((AppDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog());
                AppCheck enabled=editor.findViewById(R.id.task_line_enabled);
                assertTrue(enabled.isChecked());
                assertEquals("30",((android.widget.EditText)editor.findViewById(R.id.task_line_minutes)).getText().toString());
                assertEquals("預計傳送："+tomorrow.format(java.time.format.DateTimeFormatter.ofPattern("yyyy/M/d"))+" 09:00",((TextView)editor.findViewById(R.id.task_line_preview)).getText().toString());
                View root=editor.getWindow().getDecorView();
                root.measure(View.MeasureSpec.makeMeasureSpec(780,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1560,View.MeasureSpec.EXACTLY));
                root.layout(0,0,780,1560);
                android.view.ViewParent parent=enabled.getParent();
                while(!(parent instanceof ScrollView)) parent=parent.getParent();
                ScrollView scroll=(ScrollView)parent;
                scroll.scrollTo(0,Math.max(0,enabled.getTop()-20));
                Rect visible=new Rect();
                assertTrue(editor.findViewById(R.id.task_line_preview).getGlobalVisibleRect(visible));
                save(root,"line-editor.png",780,1560);
                editor.dismiss();
            }
        } finally {
            LineSettings.clear(context);
            LineSettings.keyProvider=originalKey;
        }
    }

    @Test
    public void sharedLineSetupShowsAReadableCodeAndNoOfficialAccountToken() throws Exception {
        Context context=ApplicationProvider.getApplicationContext();
        LineSettings.KeyProvider oldKey=LineSettings.keyProvider;
        RelayApi.Transport oldTransport=RelayApi.transport;
        LineSettings.keyProvider=()->new javax.crypto.spec.SecretKeySpec(new byte[32],"AES");
        RelaySettings.clear(context);
        LineSettings.clear(context);
        RelayApi.transport=(method,config,path,body)->new LineApi.Response(200,"{\"code\":\"ABCD-EFGH-JKLM\",\"friend_url\":\"https://line.me/R/ti/p/%40example\"}","");
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            RelaySettingsDialog.show(controller.get(),()->{});
            AppDialog dialog=((AppDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog());
            ((android.widget.EditText)dialog.findViewById(R.id.relay_url)).setText("https://daylist-example.workers.dev");
            dialog.findViewById(R.id.relay_pair).performClick();
            for(int index=0;index<300;index++) {
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                if(((TextView)dialog.findViewById(R.id.relay_code)).getText().length()>0) break;
                Thread.sleep(10);
            }
            assertEquals("綁定 ABCD-EFGH-JKLM",((TextView)dialog.findViewById(R.id.relay_code)).getText().toString());
            assertNull(dialog.findViewById(R.id.line_token));
            View root=dialog.getWindow().getDecorView();
            root.measure(View.MeasureSpec.makeMeasureSpec(780,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1560,View.MeasureSpec.EXACTLY));
            root.layout(0,0,780,1560);
            Rect code=new Rect();
            assertTrue(dialog.findViewById(R.id.relay_code).getGlobalVisibleRect(code));
            assertTrue(code.height()>=40);
            save(root,"relay-binding.png",780,1560);
            dialog.findViewById(R.id.relay_help).performClick();
            AppDialog help=((AppDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            View guide=help.getWindow().getDecorView();
            guide.measure(View.MeasureSpec.makeMeasureSpec(780,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1560,View.MeasureSpec.EXACTLY));
            guide.layout(0,0,780,1560);
            save(guide,"line-binding-help.png",780,1560);
            Rect helpUrl=new Rect();
            assertTrue(help.findViewById(R.id.line_binding_guide_url).getGlobalVisibleRect(helpUrl));
            help.dismiss();
            dialog.dismiss();
        } finally {
            RelaySettings.clear(context);
            LineSettings.keyProvider=oldKey;
            RelayApi.transport=oldTransport;
        }
    }

    private void verifyDates(MainActivity activity) {
        GridLayout grid=activity.findViewById(R.id.calendar_grid);
        assertEquals(7,grid.getColumnCount());
        View lines=activity.findViewById(R.id.range_indicators);
        assertEquals(grid.getWidth(),lines.getWidth());
        assertEquals(grid.getHeight(),lines.getHeight());
        for(int index=0;index<grid.getChildCount();index++) {
            View cell=grid.getChildAt(index);
            assertTrue(cell.getLeft()>=0);
            assertTrue(cell.getRight()<=grid.getWidth());
            assertTrue(cell.getBottom()<=grid.getHeight());
            assertEquals(1,((ViewGroup)cell).getChildCount());
        }
    }

    private void assertActionsInside(AppDialog dialog,View root) {
        for(int which:new int[]{AppDialog.BUTTON_NEGATIVE,AppDialog.BUTTON_POSITIVE}) {
            AppButton button=dialog.getButton(which);
            if(button==null) continue;
            int[] point=new int[2];
            int[] origin=new int[2];
            button.getLocationInWindow(point);
            root.getLocationInWindow(origin);
            assertTrue("action outside width: "+point[0]+"+"+button.getWidth()+" > "+root.getWidth(),point[0]+button.getWidth()<=origin[0]+root.getWidth());
            assertTrue(button.getGlobalVisibleRect(new Rect()));
        }
    }

    @Test
    public void customDateAndTimeControlsRemainUsableInShortDialogs() throws Exception {
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            AppDatePicker date=new AppDatePicker(controller.get(),(view,year,month,day)->{},2026,11,31);
            date.show();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            View calendar=date.getWindow().getDecorView();
            calendar.measure(View.MeasureSpec.makeMeasureSpec(640,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1020,View.MeasureSpec.EXACTLY));
            calendar.layout(0,0,640,1020);
            assertActionsInside(date,calendar);
            View selected=calendar.findViewWithTag(LocalDate.of(2026,12,31));
            View ancestor=(View)selected.getParent();
            while(!(ancestor instanceof ScrollView)) ancestor=(View)ancestor.getParent();
            ((ScrollView)ancestor).scrollTo(0,10000);
            Rect selectedBounds=new Rect();
            assertTrue(selected.getGlobalVisibleRect(selectedBounds));
            assertTrue(selectedBounds.height()>=80);
            save(calendar,"date-picker-small.png",640,1020);
            ((ScrollView)ancestor).scrollTo(0,0);
            calendar.measure(View.MeasureSpec.makeMeasureSpec(640,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1280,View.MeasureSpec.EXACTLY));
            calendar.layout(0,0,640,1280);
            save(calendar,"date-picker.png",640,1280);
            date.dismiss();
            AppTimePicker time=new AppTimePicker(controller.get(),(view,hour,minute)->{},9,30,true);
            time.show();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            View clock=time.getWindow().getDecorView();
            clock.measure(View.MeasureSpec.makeMeasureSpec(640,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1020,View.MeasureSpec.EXACTLY));
            clock.layout(0,0,640,1020);
            assertActionsInside(time,clock);
            save(clock,"time-picker.png",640,1020);
            time.dismiss();
        }
    }

    private void save(View view,String name,int width,int height) throws Exception {
        Bitmap bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bitmap));
        File directory=new File("build/previews");
        if(!directory.isDirectory()&&!directory.mkdirs()) throw new IllegalStateException("Cannot create preview directory");
        try(FileOutputStream output=new FileOutputStream(new File(directory,name))) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,output));
        }
        bitmap.recycle();
    }
}
