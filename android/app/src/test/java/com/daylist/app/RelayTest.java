package com.daylist.app;

import static org.junit.Assert.*;

import android.content.Context;
import android.os.Looper;
import android.widget.EditText;
import android.widget.TextView;
import androidx.test.core.app.ApplicationProvider;
import java.time.LocalDateTime;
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
import org.robolectric.shadows.ShadowDialog;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,35})
public class RelayTest {
    private Context context;
    private LineSettings.KeyProvider oldKey;
    private RelayApi.Transport oldTransport;
    private LineApi.Transport oldLineTransport;

    @Before public void setup() {
        context=ApplicationProvider.getApplicationContext();
        oldKey=LineSettings.keyProvider;
        oldTransport=RelayApi.transport;
        oldLineTransport=LineApi.transport;
        LineSettings.keyProvider=()->new SecretKeySpec(new byte[32],"AES");
        RelaySettings.clear(context);
        LineSettings.clear(context);
        RelayApi.transport=(method,config,path,body)->{throw new AssertionError("Unexpected network");};
        LineApi.transport=(method,path,token,body,key)->{throw new AssertionError("Must not call LINE directly");};
        TaskStore.get(context).getWritableDatabase().delete("tasks",null,null);
    }

    @After public void cleanup() {
        RelaySettings.clear(context);
        LineSettings.clear(context);
        LineSettings.keyProvider=oldKey;
        RelayApi.transport=oldTransport;
        LineApi.transport=oldLineTransport;
    }

    private RelaySettings.Config bound() {
        RelaySettings.Config config=RelaySettings.prepare(context,"https://daylist.example.workers.dev").bound("binding-a");
        RelaySettings.save(context,config);
        return config;
    }

    private long dueTask() {
        LocalDateTime start=LocalDateTime.now().plusMinutes(10).withSecond(0).withNano(0);
        return TaskStore.get(context).save(new Task(0,"手機自己的事項","內容",start.toLocalDate().toString(),start.toLocalDate().toString(),start.toLocalTime().toString(),TaskColors.DEFAULT,false,false,"",30));
    }

    @Test public void urlAndDeviceCredentialAreValidatedAndEncrypted() {
        for(String invalid:new String[]{"http://relay.example","https://localhost","https://127.0.0.1","https://relay.example/path","https://user@relay.example","https://relay.example?x=1","https://relay.internal"}) {
            assertThrows(IllegalArgumentException.class,()->RelaySettings.prepare(context,invalid));
        }
        RelaySettings.Config first=RelaySettings.prepare(context,"https://daylist.example.workers.dev/");
        assertEquals(first.deviceSecret,RelaySettings.prepare(context,first.url).deviceSecret);
        assertEquals(43,first.deviceSecret.length());
        String raw=context.getSharedPreferences("relay_private",0).getString("connection","");
        assertFalse(raw.contains(first.deviceSecret));
        assertFalse(raw.contains(first.url));
        assertFalse(RelaySettings.configured(context));
        RelaySettings.save(context,first.bound("binding-a"));
        assertTrue(RelaySettings.configured(context));
        assertThrows(IllegalStateException.class,()->RelaySettings.prepare(context,"https://other.example.workers.dev"));
        RelaySettings.clear(context);
        assertNotEquals(first.deviceSecret,RelaySettings.prepare(context,first.url).deviceSecret);
    }

    @Test public void relayDeliveryUsesOnlyDeviceIdentityAndServerChoosesTheRecipient() throws Exception {
        RelaySettings.Config config=bound();
        long id=dueTask();
        Task task=TaskStore.get(context).find(id);
        AtomicInteger calls=new AtomicInteger();
        RelayApi.transport=(method,current,path,body)->{
            calls.incrementAndGet();
            assertEquals("POST",method);
            assertEquals("/push",path);
            assertEquals(config.deviceSecret,current.deviceSecret);
            JSONObject data=new JSONObject(body);
            assertEquals("binding-a",data.getString("binding_id"));
            assertEquals(task.lineKey,data.getString("retry_key"));
            assertFalse(data.has("user_id"));
            assertFalse(data.has("token"));
            return new LineApi.Response(200,"{\"accepted\":true,\"retryable\":false,\"message\":\"已接受\"}","");
        };
        assertTrue(LineConnection.configured(context));
        assertTrue(LineDeliveryJob.deliver(context,id,task.lineKey).accepted);
        assertTrue(TaskStore.get(context).find(id).lineSent);
        assertFalse(LineDeliveryJob.deliver(context,id,task.lineKey).accepted);
        assertEquals(1,calls.get());
    }

    @Test public void aChangedBindingCannotRetargetTheRetryOfAnOldMessage() {
        RelaySettings.Config config=bound();
        long id=dueTask();
        Task task=TaskStore.get(context).find(id);
        AtomicInteger calls=new AtomicInteger();
        RelayApi.transport=(method,current,path,body)->{calls.incrementAndGet();return new LineApi.Response(503,"{\"accepted\":false,\"retryable\":true,\"message\":\"重試\"}","");};
        assertTrue(LineDeliveryJob.deliver(context,id,task.lineKey).retryable);
        RelaySettings.save(context,config.bound("binding-b"));
        assertFalse(LineDeliveryJob.deliver(context,id,task.lineKey).retryable);
        assertEquals(1,calls.get());
        assertEquals(5,TaskStore.get(context).find(id).lineAttempts);
    }

    @Test public void relayQuotaAndNetworkFailuresHaveDifferentRetryBehavior() {
        RelaySettings.Config config=bound();
        RelayApi.transport=(method,current,path,body)->new LineApi.Response(429,"{\"accepted\":false,\"retryable\":false,\"message\":\"免費額度用完\"}","");
        assertFalse(RelayApi.push(config,"提醒",java.util.UUID.randomUUID().toString()).retryable);
        RelayApi.transport=(method,current,path,body)->{throw new java.io.IOException("offline");};
        assertTrue(RelayApi.push(config,"提醒",java.util.UUID.randomUUID().toString()).retryable);
    }

    @Test public void sharedDialogHasNoTokenFieldsAndChecksBindingBeforeClearingLegacySettings() throws Exception {
        LineSettings.save(context,new LineSettings.Config("TEST_ONLY_PREVIOUS_TOKEN_000000000000000000","U0123456789abcdef0123456789abcdef"));
        AtomicInteger checks=new AtomicInteger();
        RelayApi.transport=(method,config,path,body)->{
            if(path.equals("/pair")) return new LineApi.Response(200,"{\"code\":\"ABCD-EFGH-JKLM\",\"friend_url\":\"https://line.me/R/ti/p/%40test\"}","");
            if(path.equals("/status")) {checks.incrementAndGet();return new LineApi.Response(200,"{\"bound\":true,\"binding_id\":\"binding-a\"}","");}
            throw new AssertionError(path);
        };
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            RelaySettingsDialog.show(controller.get(),()->{});
            AppDialog dialog=((AppDialog) ShadowDialog.getLatestDialog());
            assertNull(dialog.findViewById(R.id.line_token));
            assertNull(dialog.findViewById(R.id.line_user_id));
            assertEquals(RelaySettings.DEFAULT_URL,((EditText)dialog.findViewById(R.id.relay_url)).getText().toString());
            assertEquals("",RelaySettings.load(context).url);
            ((EditText)dialog.findViewById(R.id.relay_url)).setText("https://daylist.example.workers.dev");
            dialog.findViewById(R.id.relay_pair).performClick();
            awaitText(dialog,R.id.relay_code,"綁定 ABCD-EFGH-JKLM");
            assertTrue(LineSettings.configured(context));
            dialog.findViewById(R.id.relay_check).performClick();
            awaitText(dialog,R.id.relay_status,"已完成綁定");
            assertTrue(RelaySettings.configured(context));
            assertFalse(LineSettings.configured(context));
            assertEquals(1,checks.get());
            dialog.dismiss();
            String savedSecret=RelaySettings.load(context).deviceSecret;
            RelaySettingsDialog.show(controller.get(),()->{});
            AppDialog reopened=((AppDialog) ShadowDialog.getLatestDialog());
            assertEquals("https://daylist.example.workers.dev",((EditText)reopened.findViewById(R.id.relay_url)).getText().toString());
            assertEquals(savedSecret,RelaySettings.load(context).deviceSecret);
            assertEquals("binding-a",RelaySettings.load(context).bindingId);
            reopened.findViewById(R.id.relay_help).performClick();
            AppDialog help=((AppDialog) ShadowDialog.getLatestDialog());
            help.findViewById(R.id.line_binding_copy_url).performClick();
            assertEquals(RelaySettings.DEFAULT_URL,context.getSystemService(android.content.ClipboardManager.class).getPrimaryClip().getItemAt(0).getText().toString());
            assertEquals(1,checks.get());
            help.dismiss();
            reopened.dismiss();
        }
    }

    private void awaitText(AppDialog dialog,int id,String content) throws Exception {
        for(int count=0;count<300;count++) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            if(((TextView)dialog.findViewById(id)).getText().toString().contains(content)) return;
            Thread.sleep(10);
        }
        fail(((TextView)dialog.findViewById(id)).getText().toString());
    }
}
