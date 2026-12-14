package com.formmitra.app;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.*;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class JobsTest {

    private List<View> allViews(View v) {
        List<View> out = new ArrayList<>(); out.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) out.addAll(allViews(g.getChildAt(i)));
        }
        return out;
    }
    private List<String> texts(View root) {
        List<String> out = new ArrayList<>();
        for (View v : allViews(root)) if (v instanceof TextView)
            out.add(((TextView) v).getText().toString());
        return out;
    }
    private void shot(View root, String name) throws Exception {
        int w = 1080, h = 2200;
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                     View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        File dir = new File("/home/hatch/workspace/formmitra-app/qa");
        dir.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(dir, name))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    @Test public void bundledFeedParsesAndLinksPresets() {
        List<Job> jobs = Jobs.INSTANCE.parse(Jobs.INSTANCE.getBUNDLED_JSON());
        assertEquals(11, jobs.size());
        // sorted by last date
        for (int i = 1; i < jobs.size(); i++)
            assertTrue(jobs.get(i-1).getLastDate().compareTo(jobs.get(i).getLastDate()) <= 0);
        Set<String> cats = new HashSet<>();
        Set<String> presetIds = new HashSet<>();
        for (Preset p : Presets.INSTANCE.getAll()) presetIds.add(p.getId());
        for (Job j : jobs) {
            cats.add(j.getCategory());
            assertTrue(j.getTitle(), j.getApplyUrl().startsWith("https://"));
            assertTrue(j.getTitle(), j.getOfficialUrl().startsWith("https://"));
            assertTrue(j.getTitle(), j.getPosts() > 0);
            if (!j.getPresetPhoto().isEmpty())
                assertTrue(j.getTitle()+" photo preset", presetIds.contains(j.getPresetPhoto()));
            if (!j.getPresetSig().isEmpty())
                assertTrue(j.getTitle()+" sig preset", presetIds.contains(j.getPresetSig()));
        }
        assertTrue(cats.containsAll(Arrays.asList(
            "West Bengal", "SSC", "Bank", "Railway", "Police")));
        System.out.println("JOBS bundled=11 categories=" + cats);
    }

    @Test public void daysLeftCountdown() {
        Calendar today = Calendar.getInstance();
        today.set(2026, Calendar.DECEMBER, 14, 12, 0, 0);
        Job j = new Job("x","t","o","Bank",1,"Graduate","","a",
            "2026-12-01","2026-12-20","f","https://x","https://x","","","open");
        assertEquals(6, j.daysLeft(today));
        Job past = new Job("y","t","o","Bank",1,"Graduate","","a",
            "2026-12-01","2026-12-10","f","https://x","https://x","","","open");
        assertEquals(-4, past.daysLeft(today));
    }

    @Test public void bookmarkAndReminder() {
        Context ctx = RuntimeEnvironment.getApplication();
        assertTrue(Jobs.INSTANCE.toggleBookmark(ctx, "wbpsc-lda-2024"));
        assertTrue(Jobs.INSTANCE.bookmarks(ctx).contains("wbpsc-lda-2024"));
        assertFalse(Jobs.INSTANCE.toggleBookmark(ctx, "wbpsc-lda-2024"));
        Job j = Jobs.INSTANCE.parse(Jobs.INSTANCE.getBUNDLED_JSON()).get(7);
        String msg = Jobs.INSTANCE.scheduleReminder(ctx, j);
        System.out.println("REMINDER " + msg);
        assertTrue(msg.startsWith("Reminder set"));
        assertTrue(Jobs.INSTANCE.reminderSet(ctx, j.getId()));
        Jobs.INSTANCE.cancelReminder(ctx, j);
        assertFalse(Jobs.INSTANCE.reminderSet(ctx, j.getId()));
        // receiver builds a notification without crashing
        android.content.Intent i = new android.content.Intent()
            .putExtra("title", j.getTitle()).putExtra("org", j.getOrg())
            .putExtra("lastDate", j.getLastDate()).putExtra("id", j.getId());
        new ReminderReceiver().onReceive(ctx, i);
    }

    @Test public void jobsUiFlow() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).create().get();
        View root = a.getWindow().getDecorView();
        // bottom nav present with 3 tabs
        List<String> t0 = texts(root);
        assertTrue(t0.contains("Jobs") && t0.contains("Form Tools") && t0.contains("History"));
        // open Jobs via private method (tab click target)
        Method showJobs = MainActivity.class.getDeclaredMethod("showJobs");
        showJobs.setAccessible(true); showJobs.invoke(a);
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        List<String> t1 = texts(root);
        System.out.println("JOBS UI texts=" + t1.subList(0, Math.min(14, t1.size())));
        assertTrue(t1.toString().contains("Sarkari Jobs"));
        assertTrue(t1.toString().contains("forms open now"));
        assertTrue(t1.toString().contains("Punjab & Sind Bank"));
        assertTrue(t1.toString().contains("days left") || t1.toString().contains("day left"));
        shot(root, "jobs.png");
        // detail screen for first job
        Job first = Jobs.INSTANCE.parse(Jobs.INSTANCE.getBUNDLED_JSON()).get(0);
        Method detail = MainActivity.class.getDeclaredMethod("showJobDetail", Job.class);
        detail.setAccessible(true); detail.invoke(a, first);
        List<String> t2 = texts(root);
        assertTrue(t2.toString().contains("Apply on official website"));
        assertTrue(t2.toString().contains("Make photo"));
        assertTrue(t2.toString().contains("Make signature"));
        assertTrue(t2.toString().contains("Disclaimer"));
        assertTrue(t2.toString().contains("Set alert"));
        shot(root, "job-detail.png");
        System.out.println("JOBS UI detail OK: " + first.getTitle());
    }
}
