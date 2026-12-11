package com.daylist.app;

import static org.junit.Assert.*;

import android.app.AlarmManager;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.Context;
import android.content.Intent;
import android.database.sqlite.SQLiteDatabase;
import android.os.Looper;
import android.widget.EditText;
import android.widget.TextView;
import androidx.test.core.app.ApplicationProvider;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONObject;
import org.junit.After;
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

@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,35})
public class LineTest {
    private static final String TOKEN="test-only-token-for-local-tests-0000000000";
    private static final String USER="U0123456789abcdef0123456789abcdef";
    private Context context;
    private TaskStore store;
    private LineSettings.KeyProvider originalKey;
    private LineApi.Transport originalTransport;
    private ShadowAlarmManager alarms;

    @Before public void setUp() {
        context=ApplicationProvider.getApplicationContext();
        store=TaskStore.get(context);
        store.getWritableDatabase().delete("tasks",null,null);
        originalKey=LineSettings.keyProvider;
        originalTransport=LineApi.transport;
        LineSettings.keyProvider=()->new SecretKeySpec(new byte[32],"AES");
        LineSettings.clear(context);
        LineApi.transport=(method,path,token,body,key)->{throw new AssertionError("Unexpected network request");};
        ShadowAlarmManager.setCanScheduleExactAlarms(true);
        ShadowAlarmManager.setAutoSchedule(false);
        alarms=Shadows.shadowOf(context.getSystemService(AlarmManager.class));
        for(ShadowAlarmManager.ScheduledAlarm alarm:new ArrayList<>(alarms.getScheduledAlarms())) context.getSystemService(AlarmManager.class).cancel(alarm.operation);
        context.getSystemService(JobScheduler.class).cancelAll();
    }

    @After public void tearDown() {
        LineSettings.clear(context);
        LineSettings.keyProvider=originalKey;
        LineApi.transport=originalTransport;
    }

    private void configure() { LineSettings.save(context,new LineSettings.Config(TOKEN,USER)); }
    private LocalDateTime start(int minutes) { return LocalDateTime.now().plusMinutes(minutes).withSecond(0).withNano(0); }
    private long task(LocalDateTime start,int lead) {
        return store.save(new Task(0,"測試待辦","測試內容",start.toLocalDate().toString(),start.toLocalDate().toString(),
                start.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm")),TaskColors.VALUES[1],false,false,"",lead));
    }
    private List<ShadowAlarmManager.ScheduledAlarm> lineAlarms() {
        List<ShadowAlarmManager.ScheduledAlarm> result=new ArrayList<>();
        for(ShadowAlarmManager.ScheduledAlarm alarm:alarms.getScheduledAlarms()) {
            if(alarm.operation!=null&&LineScheduler.ACTION_FIRE.equals(Shadows.shadowOf(alarm.operation).getSavedIntent().getAction())) result.add(alarm);
        }
        return result;
    }

    @Test public void credentialsRoundTripEncryptedAndRejectInvalidOrCorruptedData() {
        configure();
        String stored=context.getSharedPreferences("line_private",Context.MODE_PRIVATE).getString("connection","");
        assertFalse(stored.contains(TOKEN));
        assertFalse(stored.contains(USER));
        assertEquals(TOKEN,LineSettings.load(context).token);
        assertEquals(USER,LineSettings.load(context).userId);
        assertTrue(LineSettings.configured(context));
        assertThrows(IllegalArgumentException.class,()->new LineSettings.Config(TOKEN,"@account").validate());
        assertThrows(IllegalArgumentException.class,()->new LineSettings.Config(TOKEN+"\r\nextra",USER).validate());
        byte[] different=new byte[32];
        different[0]=1;
        LineSettings.keyProvider=()->new SecretKeySpec(different,"AES");
        assertFalse(LineSettings.configured(context));
        assertThrows(IllegalStateException.class,()->LineSettings.load(context));
    }

    @Test public void pushUsesTheOfficialEndpointRecipientPayloadAndRetryKey() throws Exception {
        AtomicInteger calls=new AtomicInteger();
        LineApi.transport=(method,path,token,body,key)->{
            assertEquals("POST",method);
            assertEquals("/v2/bot/message/push",path);
            assertEquals(TOKEN,token);
            assertEquals("123e4567-e89b-42d3-a456-426614174000",key);
            JSONObject json=new JSONObject(body);
            assertEquals(USER,json.getString("to"));
            assertEquals("text",json.getJSONArray("messages").getJSONObject(0).getString("type"));
            assertEquals("測試文字",json.getJSONArray("messages").getJSONObject(0).getString("text"));
            calls.incrementAndGet();
            return new LineApi.Response(200,"{}","");
        };
        assertTrue(LineApi.push(new LineSettings.Config(TOKEN,USER),"測試文字","123e4567-e89b-42d3-a456-426614174000").accepted);
        assertEquals(1,calls.get());
    }

    @Test public void verificationNeverPushesAndHttpResponsesHaveCorrectRetryBehavior() {
        AtomicInteger reads=new AtomicInteger();
        LineApi.transport=(method,path,token,body,key)->{
            assertEquals("GET",method);
            assertTrue(path.equals("/v2/bot/info")||path.equals("/v2/bot/profile/"+USER));
            assertEquals("",body);
            reads.incrementAndGet();
            return new LineApi.Response(200,"{\"displayName\":\"Test account\"}","");
        };
        assertTrue(LineApi.verify(new LineSettings.Config(TOKEN,USER)).accepted);
        assertEquals(2,reads.get());
        int[] codes={500,401,429,409};
        boolean[] retry={true,false,false,false};
        for(int index=0;index<codes.length;index++) {
            int code=codes[index];
            LineApi.transport=(method,path,token,body,key)->new LineApi.Response(code,"monthly limit",code==409?"already-accepted":"");
            LineApi.Result result=LineApi.push(new LineSettings.Config(TOKEN,USER),"text","key");
            assertEquals(retry[index],result.retryable);
            assertEquals(code==409,result.accepted);
        }
    }

    @Test public void versionFourMigrationKeepsLocalRemindersAndMemosAndDefaultsLineOff() {
        store.close();
        context.deleteDatabase("daylist.db");
        try(SQLiteDatabase db=SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath("daylist.db"),null)) {
            db.execSQL("CREATE TABLE tasks (id INTEGER PRIMARY KEY AUTOINCREMENT,title TEXT NOT NULL,note TEXT NOT NULL,day TEXT NOT NULL,end_day TEXT NOT NULL,color INTEGER NOT NULL,time TEXT NOT NULL,done INTEGER NOT NULL,created_at INTEGER NOT NULL,is_memo INTEGER NOT NULL,reminder TEXT NOT NULL,reminder_delivered INTEGER NOT NULL)");
            db.execSQL("INSERT INTO tasks VALUES (81,'保留待辦','內容','2026-12-10','2026-12-12',?,'09:30',0,123,0,'2026-12-10T09:00',1)",new Object[]{TaskColors.VALUES[2]});
            db.execSQL("INSERT INTO tasks VALUES (82,'保留記事','記事內容','2026-12-09','2026-12-09',?,'',0,124,1,'',0)",new Object[]{TaskColors.VALUES[3]});
            db.setVersion(4);
        }
        try(TaskStore upgraded=new TaskStore(context)) {
            Task old=upgraded.find(81);
            assertEquals("2026-12-10T09:00",old.reminder);
            assertTrue(old.reminderDelivered);
            assertEquals(TaskColors.VALUES[2],old.color);
            assertEquals(-1,old.lineMinutes);
            assertTrue(upgraded.pendingLine().isEmpty());
            assertTrue(upgraded.find(82).memo);
            assertEquals("記事內容",upgraded.find(82).note);
            assertEquals(5,upgraded.getReadableDatabase().getVersion());
        }
    }

    @Test public void leadTimeSchedulesAndEditingCompletionOrDeletionCancelsStaleWork() {
        configure();
        long id=task(start(180),30);
        Task old=store.find(id);
        assertEquals(1,lineAlarms().size());
        assertEquals(old.lineAt().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),lineAlarms().get(0).triggerAtTime);
        String oldKey=old.lineKey;
        store.save(new Task(id,old.title,old.note,old.day,old.endDay,old.time,old.color,false,false,old.reminder,60));
        Task changed=store.find(id);
        assertNotEquals(oldKey,changed.lineKey);
        assertEquals(1,lineAlarms().size());
        LineScheduler.enqueue(context,id,oldKey);
        assertTrue(context.getSystemService(JobScheduler.class).getAllPendingJobs().isEmpty());
        store.setDone(id,true);
        assertTrue(lineAlarms().isEmpty());
        store.setDone(id,false);
        assertEquals(1,lineAlarms().size());
        store.delete(id);
        assertTrue(lineAlarms().isEmpty());
    }

    @Test public void dueJobsSubmitOnceAndKeepTheExpectedNetworkJobConfiguration() {
        configure();
        long id=task(start(10),30);
        Task current=store.find(id);
        LineScheduler.enqueue(context,id,current.lineKey);
        JobInfo job=context.getSystemService(JobScheduler.class).getPendingJob((int)id);
        assertNotNull(job);
        assertEquals(JobInfo.NETWORK_TYPE_ANY,job.getNetworkType());
        assertTrue(job.isPersisted());
        assertEquals(current.lineKey,job.getExtras().getString("line_key"));
        AtomicInteger calls=new AtomicInteger();
        LineApi.transport=(method,path,token,body,key)->{calls.incrementAndGet();return new LineApi.Response(200,"{}","");};
        assertTrue(LineDeliveryJob.deliver(context,id,current.lineKey).accepted);
        assertTrue(store.find(id).lineSent);
        assertFalse(LineDeliveryJob.deliver(context,id,current.lineKey).accepted);
        assertEquals(1,calls.get());
    }

    @Test public void retriesKeepTheOriginalPayloadAndRetryKeyEvenIfTextIsEdited() {
        configure();
        long id=task(start(10),30);
        Task initial=store.find(id);
        List<String> payloads=new ArrayList<>();
        List<String> keys=new ArrayList<>();
        LineApi.transport=(method,path,token,body,key)->{
            payloads.add(body); keys.add(key);
            return new LineApi.Response(payloads.size()==1?500:409,"{}",payloads.size()==1?"":"accepted-id");
        };
        assertTrue(LineDeliveryJob.deliver(context,id,initial.lineKey).retryable);
        Task latest=store.find(id);
        store.save(new Task(id,"修改後文字","修改後內容",latest.day,latest.endDay,latest.time,latest.color,false,false,latest.reminder,latest.lineMinutes));
        assertTrue(LineDeliveryJob.deliver(context,id,initial.lineKey).accepted);
        assertEquals(payloads.get(0),payloads.get(1));
        assertEquals(keys.get(0),keys.get(1));
        assertTrue(store.find(id).lineSent);
    }

    @Test public void permanentErrorsWaitForManualRetryAndRecipientChangesDoNotResendToAnotherUser() {
        configure();
        long id=task(start(10),30);
        String key=store.find(id).lineKey;
        LineApi.transport=(method,path,token,body,retry)->new LineApi.Response(401,"{}","");
        assertFalse(LineDeliveryJob.deliver(context,id,key).retryable);
        assertEquals(5,store.find(id).lineAttempts);
        assertTrue(store.pendingLine().isEmpty());
        store.retryLineFailures();
        assertEquals(key,store.find(id).lineKey);
        AtomicInteger calls=new AtomicInteger();
        LineSettings.save(context,new LineSettings.Config(TOKEN,"Uffffffffffffffffffffffffffffffff"));
        LineApi.transport=(method,path,token,body,retry)->{calls.incrementAndGet();return new LineApi.Response(200,"{}","");};
        assertFalse(LineDeliveryJob.deliver(context,id,key).accepted);
        assertEquals(0,calls.get());
        assertTrue(store.find(id).lineError.contains("接收者已變更"));
    }

    @Test public void settingsDialogStoresMaskedCredentialsWithoutSendingAndTaskEditorUpdatesTheLead() {
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            LineSettingsDialog.show(controller.get(),()->{});
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            AppDialog settings=((AppDialog) ShadowDialog.getLatestDialog());
            EditText token=settings.findViewById(R.id.line_token);
            assertNotNull(token.getTransformationMethod());
            token.setText(TOKEN);
            ((EditText)settings.findViewById(R.id.line_user_id)).setText(USER);
            settings.getButton(AppDialog.BUTTON_POSITIVE).performClick();
            assertFalse(settings.isShowing());
            assertTrue(LineSettings.configured(context));
            long id=task(start(180),30);
            controller.newIntent(new Intent(context,MainActivity.class).putExtra(MainActivity.EXTRA_OPEN_TASK,id));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            AppDialog editor=((AppDialog) ShadowDialog.getLatestDialog());
            assertTrue(((AppCheck)editor.findViewById(R.id.task_line_enabled)).isChecked());
            ((EditText)editor.findViewById(R.id.task_line_minutes)).setText("60");
            assertTrue(((TextView)editor.findViewById(R.id.task_line_preview)).getText().toString().contains("預計傳送"));
            editor.getButton(AppDialog.BUTTON_POSITIVE).performClick();
            assertEquals(60,store.find(id).lineMinutes);
        }
    }

    @Test public void absentConfigurationAndMissingStartTimeCannotEnableSending() {
        assertFalse(LineSettings.configured(context));
        String today=LocalDate.now().toString();
        assertThrows(IllegalArgumentException.class,()->store.save(new Task(0,"缺少時間","",today,today,"",TaskColors.DEFAULT,false,false,"",15)));
        long id=task(start(180),15);
        assertTrue(lineAlarms().isEmpty());
        assertFalse(store.find(id).lineSent);
    }
}
