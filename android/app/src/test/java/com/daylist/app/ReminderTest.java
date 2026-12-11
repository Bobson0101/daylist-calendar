package com.daylist.app;

import static org.junit.Assert.*;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.database.sqlite.SQLiteDatabase;
import android.os.Build;
import android.os.Looper;
import android.widget.EditText;
import androidx.test.core.app.ApplicationProvider;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowNotificationManager;
import org.robolectric.shadows.ShadowSQLiteConnection;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,35})
public class ReminderTest {
    private Context context;
    private TaskStore store;
    private AlarmManager alarmManager;
    private ShadowAlarmManager alarms;
    private ShadowNotificationManager notifications;

    @Before
    public void setUp() {
        ShadowSQLiteConnection.setDefaultSyncMode("FULL");
        ShadowSQLiteConnection.setDefaultJournalMode("TRUNCATE");
        context=ApplicationProvider.getApplicationContext();
        store=TaskStore.get(context);
        store.getWritableDatabase().delete("tasks",null,null);
        alarmManager=context.getSystemService(AlarmManager.class);
        alarms=Shadows.shadowOf(alarmManager);
        ShadowAlarmManager.setAutoSchedule(false);
        ShadowAlarmManager.setCanScheduleExactAlarms(true);
        for(ShadowAlarmManager.ScheduledAlarm alarm:new ArrayList<>(alarms.getScheduledAlarms())) alarmManager.cancel(alarm.operation);
        notifications=Shadows.shadowOf(context.getSystemService(NotificationManager.class));
        notifications.setNotificationsEnabled(true);
        context.getSystemService(NotificationManager.class).cancelAll();
        if(Build.VERSION.SDK_INT>=33) Shadows.shadowOf((Application)context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
    }

    private String time(int minutes) {
        return LocalDateTime.now().plusMinutes(minutes).withSecond(0).withNano(0).toString();
    }

    private long task(String title,String reminder) {
        String today=LocalDate.now().toString();
        return store.save(new Task(0,title,"提醒內容",today,today,"",TaskColors.VALUES[1],false,false,reminder));
    }

    private List<ShadowAlarmManager.ScheduledAlarm> reminders() {
        List<ShadowAlarmManager.ScheduledAlarm> result=new ArrayList<>();
        for(ShadowAlarmManager.ScheduledAlarm alarm:alarms.getScheduledAlarms()) {
            if(alarm.operation!=null&&ReminderReceiver.ACTION_FIRE.equals(Shadows.shadowOf(alarm.operation).getSavedIntent().getAction())) result.add(alarm);
        }
        return result;
    }

    private void fire(long id) {
        for(ShadowAlarmManager.ScheduledAlarm alarm:reminders()) {
            if(Shadows.shadowOf(alarm.operation).getSavedIntent().getLongExtra("task_id",-1)==id) {
                alarms.fireAlarm(alarm);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                return;
            }
        }
        fail("No reminder alarm for task "+id);
    }

    @Test
    public void versionThreeUpgradePreservesTasksAndMemosAndDisablesOldReminders() {
        store.close();
        context.deleteDatabase("daylist.db");
        try(SQLiteDatabase legacy=SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath("daylist.db"),null)) {
            legacy.execSQL("CREATE TABLE tasks (id INTEGER PRIMARY KEY AUTOINCREMENT,title TEXT NOT NULL,note TEXT NOT NULL,day TEXT NOT NULL,end_day TEXT NOT NULL,color INTEGER NOT NULL,time TEXT NOT NULL,done INTEGER NOT NULL,created_at INTEGER NOT NULL,is_memo INTEGER NOT NULL)");
            legacy.execSQL("INSERT INTO tasks VALUES (71,'原有待辦','保留備註','2026-12-10','2026-12-13',?,'09:30',1,123,0)",new Object[]{TaskColors.VALUES[2]});
            legacy.execSQL("INSERT INTO tasks VALUES (72,'原有記事','完整記事內容','2026-12-09','2026-12-09',?,'',0,124,1)",new Object[]{TaskColors.VALUES[3]});
            legacy.setVersion(3);
        }
        try(TaskStore upgraded=new TaskStore(context)) {
            Task old=upgraded.find(71);
            assertEquals("原有待辦",old.title);
            assertEquals("保留備註",old.note);
            assertEquals("2026-12-13",old.endDay);
            assertEquals("09:30",old.time);
            assertEquals(TaskColors.VALUES[2],old.color);
            assertTrue(old.done);
            assertEquals("",old.reminder);
            assertFalse(old.reminderDelivered);
            assertTrue(upgraded.find(72).memo);
            assertEquals("完整記事內容",upgraded.find(72).note);
            assertEquals(5,upgraded.getReadableDatabase().getVersion());
        }
    }

    @Test
    public void editingCompletionRestoringAndDeletionReplaceOrCancelTheAlarm() {
        String when=time(60);
        long id=task("要提醒的事項",when);
        assertEquals(1,reminders().size());
        assertEquals(ReminderScheduler.triggerMillis(when,ZoneId.systemDefault()),reminders().get(0).triggerAtTime);
        assertEquals(0,reminders().get(0).getWindowLengthMs());
        assertTrue(reminders().get(0).allowWhileIdle);
        Task original=store.find(id);
        String later=time(120);
        store.save(new Task(id,"修改時間",original.note,original.day,original.endDay,"",original.color,false,false,later));
        assertEquals(1,reminders().size());
        assertEquals(ReminderScheduler.triggerMillis(later,ZoneId.systemDefault()),reminders().get(0).triggerAtTime);
        store.setDone(id,true);
        assertTrue(reminders().isEmpty());
        store.setDone(id,false);
        assertEquals(1,reminders().size());
        store.delete(id);
        assertTrue(reminders().isEmpty());
    }

    @Test
    @Config(sdk=35)
    public void deniedExactAlarmAccessUsesAnInexactIdleAlarm() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false);
        task("一般提醒",time(60));
        assertEquals(1,reminders().size());
        assertTrue(reminders().get(0).getWindowLengthMs()!=0);
        assertTrue(reminders().get(0).allowWhileIdle);
    }

    @Test
    public void anAlarmPostsTheCorrectNotificationOnceAndPersistsDelivery() {
        long id=task("通知標題",time(-1));
        String expected=store.find(id).reminder;
        fire(id);
        Notification notification=notifications.getNotification("task:"+id,0);
        assertNotNull(notification);
        assertEquals("通知標題",notification.extras.getString(Notification.EXTRA_TITLE));
        assertTrue(notification.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString().contains("提醒內容"));
        assertEquals(ReminderScheduler.CHANNEL,notification.getChannelId());
        assertTrue(store.find(id).reminderDelivered);
        assertFalse(ReminderScheduler.deliver(context,id,expected));
        assertEquals(1,notifications.size());
        store.close();
        assertTrue(store.find(id).reminderDelivered);
        ReminderScheduler.restore(context);
        assertTrue(reminders().isEmpty());
        Task old=store.find(id);
        store.save(new Task(id,"只改名稱",old.note,old.day,old.endDay,old.time,old.color,false,false,old.reminder));
        assertTrue(store.find(id).reminderDelivered);
        assertTrue(reminders().isEmpty());
    }

    @Test
    public void staleEarlyCompletedAndDeletedRemindersDoNotNotify() {
        long id=task("改期事項",time(-1));
        Task old=store.find(id);
        String previous=old.reminder;
        String future=time(90);
        store.save(new Task(id,old.title,old.note,old.day,old.endDay,old.time,old.color,false,false,future));
        assertFalse(ReminderScheduler.deliver(context,id,previous));
        assertFalse(ReminderScheduler.deliver(context,id,future));
        assertFalse(store.find(id).reminderDelivered);
        assertEquals(1,reminders().size());
        store.setDone(id,true);
        assertFalse(ReminderScheduler.deliver(context,id,future));
        store.delete(id);
        assertFalse(ReminderScheduler.deliver(context,id,future));
        assertEquals(0,notifications.size());
    }

    @Test
    public void notificationDenialDoesNotConsumeTheReminderAndGrantAllowsDelivery() {
        long id=task("權限測試",time(-1));
        String reminder=store.find(id).reminder;
        notifications.setNotificationsEnabled(false);
        assertFalse(ReminderScheduler.deliver(context,id,reminder));
        assertFalse(store.find(id).reminderDelivered);
        notifications.setNotificationsEnabled(true);
        if(Build.VERSION.SDK_INT>=33) {
            Shadows.shadowOf((Application)context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS);
            assertFalse(ReminderScheduler.deliver(context,id,reminder));
            assertFalse(store.find(id).reminderDelivered);
            Shadows.shadowOf((Application)context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        }
        assertTrue(ReminderScheduler.deliver(context,id,reminder));
    }

    @Test
    public void rebootAndTimeChangesRestorePendingRemindersAndIgnoreVeryOldMisses() {
        task("稍早錯過",time(-30));
        task("明天提醒",time(24*60));
        task("兩天前提醒",time(-48*60));
        for(ShadowAlarmManager.ScheduledAlarm alarm:reminders()) alarmManager.cancel(alarm.operation);
        assertTrue(reminders().isEmpty());
        new ReminderReceiver().onReceive(context,new Intent(Intent.ACTION_BOOT_COMPLETED));
        assertEquals(2,reminders().size());
        new ReminderReceiver().onReceive(context,new Intent(Intent.ACTION_TIMEZONE_CHANGED));
        assertEquals(2,reminders().size());
        new ReminderReceiver().onReceive(context,new Intent(AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED));
        assertEquals(2,reminders().size());
    }

    @Test
    public void notificationOpensItsTaskAndTheCompleteActionCancelsIt() throws Exception {
        long id=task("點開通知事項",time(-1));
        fire(id);
        Notification notification=notifications.getNotification("task:"+id,0);
        Intent open=Shadows.shadowOf(notification.contentIntent).getSavedIntent();
        assertEquals(id,open.getLongExtra(MainActivity.EXTRA_OPEN_TASK,-1));
        assertTrue(Shadows.shadowOf(notification.contentIntent).isActivity());
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class,open).setup()) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            AppDialog editor=((AppDialog) ShadowDialog.getLatestDialog());
            assertEquals("點開通知事項",((EditText)editor.findViewById(R.id.task_title_input)).getText().toString());
            assertTrue(((AppCheck)editor.findViewById(R.id.task_reminder_enabled)).isChecked());
            notification.actions[0].actionIntent.send();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(store.find(id).done);
            assertNull(notifications.getNotification("task:"+id,0));
            assertTrue(reminders().isEmpty());
        }
    }

    @Test
    public void editorSavesAChosenReminderAndTurningItOffCancelsTheAlarm() {
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=controller.get();
            activity.findViewById(R.id.main_add).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            AppDialog editor=((AppDialog) ShadowDialog.getLatestDialog());
            ((EditText)editor.findViewById(R.id.task_title_input)).setText("表單提醒測試");
            ((AppCheck)editor.findViewById(R.id.task_reminder_enabled)).setChecked(true);
            LocalDate tomorrow=LocalDate.now().plusDays(1);
            editor.findViewById(R.id.task_reminder_date).performClick();
            AppDatePicker date=(AppDatePicker)((AppDialog) ShadowDialog.getLatestDialog());
            date.updateDate(tomorrow.getYear(),tomorrow.getMonthValue()-1,tomorrow.getDayOfMonth());
            date.getButton(AppDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            editor.findViewById(R.id.task_reminder_time).performClick();
            AppTimePicker time=(AppTimePicker)((AppDialog) ShadowDialog.getLatestDialog());
            time.updateTime(13,45);
            time.getButton(AppDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            editor.getButton(AppDialog.BUTTON_POSITIVE).performClick();
            Task saved=store.forDay(LocalDate.now()).get(0);
            assertEquals(tomorrow.atTime(13,45).toString(),saved.reminder);
            assertEquals(1,reminders().size());
            controller.newIntent(new Intent(context,MainActivity.class).putExtra(MainActivity.EXTRA_OPEN_TASK,saved.id));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            AppDialog edit=((AppDialog) ShadowDialog.getLatestDialog());
            ((AppCheck)edit.findViewById(R.id.task_reminder_enabled)).setChecked(false);
            edit.getButton(AppDialog.BUTTON_POSITIVE).performClick();
            assertEquals("",store.find(saved.id).reminder);
            assertTrue(reminders().isEmpty());
        }
    }

    @Test
    public void disabledDoneAndMemoItemsDoNotScheduleNotifications() {
        task("沒有提醒", "");
        String today=LocalDate.now().toString();
        store.save(new Task(0,"已完成","",today,today,"",TaskColors.DEFAULT,true,false,time(60)));
        long memo=store.save(new Task(0,"記事本","內容",today,today,"",TaskColors.DEFAULT,false,true,time(60)));
        assertEquals("",store.find(memo).reminder);
        assertTrue(reminders().isEmpty());
        assertTrue(store.pendingReminders().isEmpty());
    }

    @Test
    public void aNewReminderInThePastIsRejectedByTheEditor() {
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            controller.get().findViewById(R.id.main_add).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            AppDialog editor=((AppDialog) ShadowDialog.getLatestDialog());
            ((EditText)editor.findViewById(R.id.task_title_input)).setText("不能設過去提醒");
            ((AppCheck)editor.findViewById(R.id.task_reminder_enabled)).setChecked(true);
            editor.findViewById(R.id.task_reminder_date).performClick();
            AppDatePicker picker=(AppDatePicker)((AppDialog) ShadowDialog.getLatestDialog());
            LocalDate yesterday=LocalDate.now().minusDays(1);
            picker.updateDate(yesterday.getYear(),yesterday.getMonthValue()-1,yesterday.getDayOfMonth());
            picker.getButton(AppDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            editor.getButton(AppDialog.BUTTON_POSITIVE).performClick();
            assertTrue(editor.isShowing());
            assertTrue(store.forDay(LocalDate.now()).isEmpty());
            assertTrue(reminders().isEmpty());
        }
    }

    @Test
    public void remindersUseTheLocalTimeZoneAcrossDstAndYearBoundaries() {
        String newYear="2026-12-31T23:55";
        assertEquals(LocalDateTime.parse(newYear).atZone(ZoneId.of("Asia/Taipei")).toInstant().toEpochMilli(),
                ReminderScheduler.triggerMillis(newYear,ZoneId.of("Asia/Taipei")));
        String missingTime="2026-03-08T02:30";
        assertEquals(LocalDateTime.of(2026,3,8,3,30).atZone(ZoneId.of("America/New_York")).toInstant().toEpochMilli(),
                ReminderScheduler.triggerMillis(missingTime,ZoneId.of("America/New_York")));
    }
}
