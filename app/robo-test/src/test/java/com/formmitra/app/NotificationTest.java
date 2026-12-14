package com.formmitra.app;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowNotificationManager;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NotificationTest {

    private Job job(String id, String lastDate) {
        return new Job(id, "Assistant Engineer", "West Bengal PSC", "West Bengal",
            42, "Graduate", "Degree in engineering", "Advt. 01/2099",
            "2099-01-01", lastDate, "No fee",
            "https://psc.wb.gov.in", "https://psc.wb.gov.in",
            "wbpsc-photo", "wbpsc-sig", "open");
    }

    private ShadowNotificationManager notifications(Context ctx) {
        NotificationManager nm = (NotificationManager)
            ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        return Shadows.shadowOf(nm);
    }

    @Test public void newJobDiffAndLastDateUpdateNotifyOnce() {
        Context ctx = RuntimeEnvironment.getApplication();
        Shadows.shadowOf(RuntimeEnvironment.getApplication())
            .grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        Job first = job("alert-job", "2099-02-10");

        // First fetch is a silent baseline.
        assertEquals(0, JobNotifications.INSTANCE.processFetched(
            ctx, Collections.singletonList(first), true));
        assertEquals(0, notifications(ctx).getAllNotifications().size());

        // A genuinely new job posts one branded notification, then dedupes.
        Job second = job("new-job", "2099-02-12");
        assertEquals(1, JobNotifications.INSTANCE.processFetched(
            ctx, Arrays.asList(first, second), true));
        assertEquals(1, notifications(ctx).getAllNotifications().size());
        Notification posted = notifications(ctx).getAllNotifications().get(0);
        assertEquals("New Sarkari job",
            posted.extras.getCharSequence(Notification.EXTRA_TITLE).toString());
        assertNotNull(posted.contentIntent);
        assertNotNull(posted.bigContentView);
        assertEquals(0, JobNotifications.INSTANCE.processFetched(
            ctx, Arrays.asList(first, second), true));
        assertEquals(1, notifications(ctx).getAllNotifications().size());

        // Bell alert state, then a last-date change during a foreground
        // refresh still posts the related update and keeps the alert on.
        Jobs.INSTANCE.scheduleReminder(ctx, first);
        assertTrue(Jobs.INSTANCE.reminderSet(ctx, first.getId()));
        Job moved = job("alert-job", "2099-02-20");
        assertEquals(1, JobNotifications.INSTANCE.processFetched(
            ctx, Arrays.asList(moved, second), false));
        assertTrue(Jobs.INSTANCE.reminderSet(ctx, first.getId()));
        assertEquals(2, notifications(ctx).getAllNotifications().size());
        Notification update = notifications(ctx).getAllNotifications().get(1);
        assertEquals("Last date updated",
            update.extras.getCharSequence(Notification.EXTRA_TITLE).toString());
        assertTrue(update.extras.getCharSequence(Notification.EXTRA_TEXT)
            .toString().contains("20 Feb 2099"));

        // Same update again: no duplicate popup.
        assertEquals(0, JobNotifications.INSTANCE.processFetched(
            ctx, Arrays.asList(moved, second), false));
        assertEquals(2, notifications(ctx).getAllNotifications().size());
        System.out.println("NOTIFICATIONS baseline/new/dedupe/last-date-update OK");
    }

    private List<View> allViews(View v) {
        List<View> out = new ArrayList<>();
        out.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) out.addAll(allViews(g.getChildAt(i)));
        }
        return out;
    }

    private View byTag(View root, String tag) {
        for (View v : allViews(root)) if (tag.equals(v.getTag())) return v;
        return null;
    }

    private List<String> texts(View root) {
        List<String> out = new ArrayList<>();
        for (View v : allViews(root)) if (v instanceof TextView)
            out.add(((TextView) v).getText().toString());
        return out;
    }

    @Test public void jobCardBellToggleStateAndScreenshot() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).create().get();
        Method showJobs = MainActivity.class.getDeclaredMethod("showJobs");
        showJobs.setAccessible(true);
        showJobs.invoke(a);
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        Job first = Jobs.INSTANCE.parse(Jobs.INSTANCE.getBUNDLED_JSON()).get(0);
        View root = a.getWindow().getDecorView();
        View bell = byTag(root, "job_alert_" + first.getId());
        assertNotNull("job card bell", bell);
        assertEquals("Set job alert", bell.getContentDescription().toString());

        bell.performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertTrue(Jobs.INSTANCE.reminderSet(a, first.getId()));
        bell = byTag(root, "job_alert_" + first.getId());
        assertNotNull(bell);
        assertEquals("Job alert on", bell.getContentDescription().toString());
        assertTrue(texts(root).toString().contains(
            "Alert on  •  Reminder and last-date updates"));

        // Screenshot with the alert-on state visible on the first job card.
        int w = 1080, h = 2200;
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, w, h);
        for (View v : allViews(root)) {
            if (v instanceof ScrollView) ((ScrollView) v).scrollTo(0, 850);
        }
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        File dir = new File("/home/hatch/workspace/formmitra-app/qa");
        dir.mkdirs();
        try (FileOutputStream o = new FileOutputStream(
                new File(dir, "job-alert-state.png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }

        // Toggle back off from the same card bell.
        bell.performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertFalse(Jobs.INSTANCE.reminderSet(a, first.getId()));
        bell = byTag(root, "job_alert_" + first.getId());
        assertEquals("Set job alert", bell.getContentDescription().toString());
        System.out.println("JOB CARD BELL on/off state OK: " + first.getId());
    }
}
