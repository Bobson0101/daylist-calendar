package com.daylist.app;

import static org.junit.Assert.*;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import androidx.test.core.app.ApplicationProvider;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,35})
public class CustomUiTest {
    @Test
    public void endDateCannotPrecedeStartAndCrossYearChoiceKeepsTheWholeRange() {
        LocalDate start=LocalDate.of(2026,12,31);
        AtomicReference<LocalDate> chosen=new AtomicReference<>();
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            AppDatePicker picker=new AppDatePicker(controller.get(),(view,year,month,day)->chosen.set(LocalDate.of(year,month+1,day)),2026,11,31);
            picker.setMinDate(start.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli());
            picker.show();
            View yesterday=picker.getWindow().getDecorView().findViewWithTag(start.minusDays(1));
            assertNotNull(yesterday);
            assertFalse(yesterday.isEnabled());
            picker.updateDate(2026,11,1);
            assertEquals(start,picker.getSelectedDate());
            picker.updateDate(2027,0,3);
            picker.getButton(AppDialog.BUTTON_POSITIVE).performClick();
            assertEquals(LocalDate.of(2027,1,3),chosen.get());
            assertFalse(picker.isShowing());
        }
    }

    @Test
    public void invalidTimeStaysOpenAndSteppersWrapMidnightBeforeSaving() {
        AtomicReference<String> chosen=new AtomicReference<>();
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            AppTimePicker picker=new AppTimePicker(controller.get(),(view,hour,minute)->chosen.set(hour+":"+minute),23,59,true);
            picker.show();
            AppInput hour=picker.findViewById(R.id.picker_time_hour);
            AppInput minute=picker.findViewById(R.id.picker_time_minute);
            hour.setText("24");
            minute.setText("60");
            picker.getButton(AppDialog.BUTTON_POSITIVE).performClick();
            assertTrue(picker.isShowing());
            assertNull(chosen.get());
            assertNotNull(hour.getError());
            assertNotNull(minute.getError());
            picker.updateTime(23,59);
            find(picker.getWindow().getDecorView(),"增加一小時").performClick();
            find(picker.getWindow().getDecorView(),"增加一分鐘").performClick();
            assertEquals("00",hour.getText().toString());
            assertEquals("00",minute.getText().toString());
            picker.getButton(AppDialog.BUTTON_POSITIVE).performClick();
            assertEquals("0:0",chosen.get());
        }
    }

    @Test
    public void aCustomToggleExposesItsStateAndNotifiesOncePerTap() {
        Context context=ApplicationProvider.getApplicationContext();
        AppCheck toggle=new AppCheck(context);
        toggle.setText("LINE 訊息提醒");
        AtomicInteger changes=new AtomicInteger();
        toggle.setOnCheckedChangeListener((view,checked)->changes.incrementAndGet());
        toggle.performClick();
        AccessibilityNodeInfo info=toggle.createAccessibilityNodeInfo();
        assertTrue(info.isCheckable());
        assertTrue(info.isChecked());
        assertEquals(1,changes.get());
        toggle.performClick();
        assertFalse(toggle.isChecked());
        assertEquals(2,changes.get());
    }

    private View find(View root,String description) {
        if(description.contentEquals(root.getContentDescription()==null?"":root.getContentDescription())) return root;
        if(root instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)root;
            for(int index=0;index<group.getChildCount();index++) {
                View found=find(group.getChildAt(index),description);
                if(found!=null) return found;
            }
        }
        return null;
    }
}
