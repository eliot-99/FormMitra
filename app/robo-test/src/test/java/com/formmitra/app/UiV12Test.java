package com.formmitra.app;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;
import android.graphics.*;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class UiV12Test {
    private void shot(MainActivity a, String name) throws Exception {
        View root = a.getWindow().getDecorView();
        int w = 1080, h = 2200;
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                     View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        File out = new File("/home/hatch/workspace/formmitra-app/qa/" + name);
        out.getParentFile().mkdirs();
        try (FileOutputStream o = new FileOutputStream(out)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        System.out.println("SHOT " + name + " " + out.length());
        assertTrue(out.length() > 5000);
    }

    private void assertStickyScrolled(MainActivity a, String tag, String shotName) throws Exception {
        View sticky = null; ScrollView scroll = null;
        for (View v : all(a.getWindow().getDecorView())) {
            if (tag.equals(String.valueOf(v.getTag()))) sticky = v;
            if (v instanceof ScrollView && scroll == null) scroll = (ScrollView) v;
        }
        assertNotNull("sticky bar " + tag, sticky);
        assertNotNull(scroll);
        // Sticky bar must not live inside the scrolling content.
        for (View parent = (View) sticky.getParent(); parent != null;
             parent = parent.getParent() instanceof View ? (View) parent.getParent() : null)
            assertFalse("sticky bar inside ScrollView", parent instanceof ScrollView);
        shot(a, shotName.replace("sticky-", "top-"));
        scroll.scrollTo(0, 1400);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        int stickyTop = sticky.getTop();
        shot(a, shotName);
        assertEquals("sticky bar stays pinned while scrolling", stickyTop, sticky.getTop());
        assertTrue("content actually scrolled", scroll.getScrollY() > 0);
    }
    private List<View> all(View v) {
        List<View> out = new ArrayList<>(); out.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) out.addAll(all(g.getChildAt(i)));
        }
        return out;
    }
    private String texts(MainActivity a) {
        StringBuilder sb = new StringBuilder();
        for (View v : all(a.getWindow().getDecorView()))
            if (v instanceof TextView) sb.append(((TextView) v).getText()).append('\n');
        return sb.toString();
    }
    private void dismissPermissionOnboarding(MainActivity a) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS);
        for (View v : all(a.getWindow().getDecorView())) {
            if ("permission_later".equals(String.valueOf(v.getTag()))) {
                v.performClick();
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                return;
            }
        }
    }
    private void call(MainActivity a, String name) throws Exception {
        Method m = MainActivity.class.getDeclaredMethod(name);
        m.setAccessible(true); m.invoke(a);
    }
    private Bitmap photo() {
        Bitmap b = Bitmap.createBitmap(900, 1100, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Color.rgb(232, 238, 245));
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.rgb(198, 150, 118));
        c.drawOval(new RectF(300, 150, 600, 520), p);
        p.setColor(Color.rgb(18, 52, 92));
        c.drawRect(220, 600, 680, 1100, p);
        return b;
    }

    @Test public void splashThenEveryScreen() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).create().start().resume().get();
        // Splash is showing first, with the wordmark/tagline.
        String splash = texts(a);
        // Splash is exactly logomark + wordmark (TubeMitra style): no tagline.
        assertFalse(splash, splash.contains("Exact form photo and signature"));
        assertTrue(splash, splash.contains("Form") && splash.contains("Mitra"));
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(950, TimeUnit.MILLISECONDS);
        shot(a, "splash.png");
        // Advance past splash to first-open permission onboarding.
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS);
        String permissions = texts(a);
        assertTrue(permissions, permissions.contains("Set up FormMitra"));
        assertTrue(permissions, permissions.contains("Camera"));
        assertTrue(permissions, permissions.contains("Notifications"));
        assertTrue(permissions, permissions.contains("No broad photo access is requested"));
        shot(a, "permissions.png");
        dismissPermissionOnboarding(a);
        String home = texts(a);
        assertTrue(home, home.contains("Form Tools"));
        assertFalse(home, home.contains("Prepare a photo or signature that your application portal"));
        assertTrue(home, home.contains("No more photo-size rejection."));
        assertTrue(home, home.contains("EXACT SIZE, FIRST TIME"));
        assertTrue(home, home.contains("Make file"));
        assertTrue(home, home.contains(" - V2.4"));
        assertTrue(home, home.contains("Exam presets"));
        assertTrue(home, home.contains("All examination presets"));
        boolean closeFound = false, chevronFound = false;
        for (View v : all(a.getWindow().getDecorView())) {
            if ("Dismiss".equals(String.valueOf(v.getContentDescription()))) closeFound = true;
            if ("More options".equals(String.valueOf(v.getContentDescription()))) chevronFound = true;
        }
        assertTrue("exact-size card close button", closeFound);
        assertTrue("exact-size card split-button chevron", chevronFound);
        shot(a, "home.png");
        assertStickyScrolled(a, "sticky_tools_search", "sticky-tools.png");

        Preset ibps = null;
        for (Preset x : Presets.INSTANCE.getAll()) if (x.getId().equals("ibps-photo")) ibps = x;
        Method open = MainActivity.class.getDeclaredMethod("openPreset", Preset.class);
        open.setAccessible(true); open.invoke(a, ibps);
        String pick = texts(a);
        assertTrue(pick, pick.contains("Required specification"));
        assertTrue(pick, pick.contains("Choose from gallery"));
        assertTrue(pick, pick.contains("Take a photo"));
        shot(a, "pick.png");

        Field sb = MainActivity.class.getDeclaredField("sourceBitmap");
        sb.setAccessible(true); sb.set(a, photo());
        call(a, "showEditor");
        String editor = texts(a);
        assertTrue(editor, editor.contains("Crop and adjust"));
        assertTrue(editor, editor.contains("Create my file"));
        List<View> specFields = new ArrayList<>();
        for (View v : all(a.getWindow().getDecorView()))
            if ("output_spec_field".equals(String.valueOf(v.getTag()))) specFields.add(v);
        assertEquals(4, specFields.size());
        for (View field : specFields) {
            assertEquals(specFields.get(0).getWidth(), field.getWidth());
            assertEquals(specFields.get(0).getHeight(), field.getHeight());
            assertEquals(specFields.get(0).getTop(), field.getTop());
            TextView label = (TextView) ((ViewGroup) field).getChildAt(0);
            assertEquals(android.view.Gravity.CENTER_HORIZONTAL | android.view.Gravity.CENTER_VERTICAL, label.getGravity());
            assertEquals(1, label.getMaxLines());
            assertFalse(label.getText().toString().isEmpty());
            EditText value = (EditText) ((ViewGroup) field).getChildAt(1);
            assertFalse(value.getText().toString().isEmpty());
            assertEquals(android.view.Gravity.CENTER_HORIZONTAL | android.view.Gravity.CENTER_VERTICAL, value.getGravity());
        }
        shot(a, "editor.png");
        // Result screen with a real engine-made file.
        MadeFile made = ImageEngine.INSTANCE.make(photo(), ibps,
            new MakeOptions(0f, 0f, false, false, 170, false));
        Method result = MainActivity.class.getDeclaredMethod("showResult", MadeFile.class, Preset.class);
        result.setAccessible(true); result.invoke(a, made, ibps);
        String res = texts(a);
        assertTrue(res, res.contains("Ready to upload"));
        assertTrue(res, res.contains("Save to gallery"));
        shot(a, "result.png");

        call(a, "showHistory");
        assertTrue(texts(a).contains("History"));
        shot(a, "history.png");

        call(a, "showJobs");
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(texts(a).contains("Sarkari Jobs"));
        String jobs = texts(a);
        assertTrue(jobs, jobs.contains("Forms open"));
        assertTrue(jobs, jobs.contains("Closing in 7 days"));
        assertTrue(jobs, jobs.contains("Total posts"));
        assertTrue(jobs, jobs.contains("Closing soon"));
        assertTrue(jobs, jobs.contains("Forms by category"));
        shot(a, "jobs.png");
        assertStickyScrolled(a, "sticky_jobs_filters", "sticky-jobs.png");

        Job first = Jobs.INSTANCE.parse(Jobs.INSTANCE.getBUNDLED_JSON()).get(0);
        Method detail = MainActivity.class.getDeclaredMethod("showJobDetail", Job.class);
        detail.setAccessible(true); detail.invoke(a, first);
        assertTrue(texts(a).contains("Apply on official website"));
        shot(a, "job-detail.png");

        // No text-glyph icons anywhere in the UI copy.
        String allText = home + pick + editor + res;
        for (String glyph : new String[]{"\u25A4","\u25C9","\u25A6","\u270E","\u25CE","\u2630","\u203A","\u2713","\u2717","\u2605","\u2606","\u21BB","\u2192","\u2022"})
            assertFalse("glyph leaked: " + glyph, allText.contains(glyph));
        System.out.println("UI V1.2 every screen OK");
    }

    @Test public void customDropdownMatchesButtonAndTitleIsOneLine() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).create().start().resume().get();
        dismissPermissionOnboarding(a);
        View decor = a.getWindow().getDecorView();
        int w = 1080, h = 2200;
        decor.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                      View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, w, h);

        TextView title = null; View split = null; View chevron = null;
        for (View v : all(decor)) {
            if ("exact_card_title".equals(String.valueOf(v.getTag()))) title = (TextView) v;
            if ("exact_split_button".equals(String.valueOf(v.getTag()))) split = v;
            if ("More options".equals(String.valueOf(v.getContentDescription()))) chevron = v;
        }
        assertNotNull(title); assertNotNull(split); assertNotNull(chevron);
        List<View> quickCards = new ArrayList<>();
        for (View v : all(decor))
            if ("quick_card".equals(String.valueOf(v.getTag()))) quickCards.add(v);
        assertEquals("three quick cards in one row", 3, quickCards.size());
        assertEquals(quickCards.get(0).getHeight(), quickCards.get(1).getHeight());
        assertEquals(quickCards.get(0).getHeight(), quickCards.get(2).getHeight());
        assertEquals(quickCards.get(0).getTop(), quickCards.get(1).getTop());
        assertEquals(quickCards.get(0).getTop(), quickCards.get(2).getTop());
        assertTrue("quick cards stay compact",
            quickCards.get(0).getHeight() <= Math.round(104 * a.getResources().getDisplayMetrics().density));
        assertEquals("No more photo-size rejection.", title.getText().toString());
        assertEquals(1, title.getMaxLines());
        assertEquals("exact-size title must render on one line", 1, title.getLineCount());
        assertTrue("title text must fit its full-width row",
            title.getPaint().measureText(title.getText().toString())
                <= title.getWidth() - title.getPaddingLeft() - title.getPaddingRight() + 1);

        chevron.performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        Field active = MainActivity.class.getDeclaredField("activeDropdown");
        active.setAccessible(true);
        PopupWindow popup = (PopupWindow) active.get(a);
        assertNotNull("custom dropdown must open", popup);
        assertTrue(popup.isShowing());
        assertEquals("dropdown width must match the complete split button",
            split.getWidth(), popup.getWidth());
        View content = popup.getContentView();
        assertEquals("custom_dropdown", String.valueOf(content.getTag()));
        List<String> labels = new ArrayList<>();
        View photoItem = null;
        for (View v : all(content)) {
            if (v instanceof TextView) labels.add(((TextView) v).getText().toString());
            if ("dropdown_item_photo".equals(String.valueOf(v.getTag()))) photoItem = v;
        }
        assertTrue(labels.toString(), labels.contains("Photo presets"));
        assertTrue(labels.toString(), labels.contains("Signature presets"));
        assertTrue(labels.toString(), labels.contains("Custom size"));
        assertNotNull(photoItem);

        // Composite screenshot: real home screen plus the real dropdown content
        // positioned directly below the split button at its exact width.
        content.setAlpha(1f); content.setScaleX(1f); content.setScaleY(1f);
        content.measure(View.MeasureSpec.makeMeasureSpec(popup.getWidth(), View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.AT_MOST));
        content.layout(0, 0, content.getMeasuredWidth(), content.getMeasuredHeight());
        int splitX = 0, splitY = 0; View cursor = split;
        while (cursor != null && cursor != decor) {
            splitX += cursor.getLeft(); splitY += cursor.getTop();
            View parent = (View) cursor.getParent();
            if (parent instanceof android.widget.ScrollView)
                splitY -= ((android.widget.ScrollView) parent).getScrollY();
            cursor = parent;
        }
        Bitmap shot = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(shot);
        decor.draw(canvas);
        canvas.save();
        canvas.translate(splitX, splitY + split.getHeight()
            + Math.round(8 * a.getResources().getDisplayMetrics().density));
        content.draw(canvas);
        canvas.restore();
        File out = new File("/home/hatch/workspace/formmitra-app/qa/dropdown.png");
        try (FileOutputStream o = new FileOutputStream(out)) {
            shot.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        assertTrue(out.length() > 5000);

        photoItem.performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertFalse("dropdown dismisses after selection", popup.isShowing());
        boolean searchFiltered = false;
        for (View v : all(decor))
            if (v instanceof EditText && "Photo".equals(((EditText) v).getText().toString()))
                searchFiltered = true;
        assertTrue("Photo presets selection filters the preset list", searchFiltered);

        String source = new String(Files.readAllBytes(Paths.get(
            "/home/hatch/workspace/formmitra-app/src/com/formmitra/app/MainActivity.kt")), "UTF-8");
        assertFalse("legacy PopupMenu must not be used", source.contains("PopupMenu(this"));
        assertTrue(source.contains("showCustomDropdown"));
        System.out.println("CUSTOM DROPDOWN width=" + popup.getWidth()
            + " splitWidth=" + split.getWidth() + " titleLines=" + title.getLineCount());
    }

    @Test public void exactSizeCardCloseDismisses() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).create().start().resume().get();
        dismissPermissionOnboarding(a);
        View close = null;
        for (View v : all(a.getWindow().getDecorView()))
            if ("Dismiss".equals(String.valueOf(v.getContentDescription()))) close = v;
        assertNotNull(close);
        close.performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(View.GONE, ((View) close.getParent()).getVisibility());
        System.out.println("EXACT CARD dismiss OK");
    }

    @Test public void inAppCameraAndPermissionOnboarding() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).create().start().resume().get();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS);
        String onboarding = texts(a);
        assertTrue(onboarding, onboarding.contains("Allow camera and notifications"));
        assertTrue(onboarding, onboarding.contains("Continue without allowing"));
        dismissPermissionOnboarding(a);
        assertTrue(texts(a).contains("Form Tools"));

        // Grant camera in Robolectric, then open the built-in preview screen.
        Shadows.shadowOf(a.getApplication()).grantPermissions(android.Manifest.permission.CAMERA);
        Method take = MainActivity.class.getDeclaredMethod("takePhoto");
        take.setAccessible(true); take.invoke(a);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        boolean cameraScreen = false, captureButton = false;
        for (View v : all(a.getWindow().getDecorView())) {
            if ("in_app_camera".equals(String.valueOf(v.getTag()))) cameraScreen = true;
            if ("Capture photo".equals(String.valueOf(v.getContentDescription()))) captureButton = true;
        }
        assertTrue("in-app camera screen must open", cameraScreen);
        assertTrue("capture button must exist", captureButton);
        assertTrue(texts(a).contains("Take photo"));
        shot(a, "camera.png");
        assertNull("no external camera activity may be started",
            Shadows.shadowOf(a).getNextStartedActivity());

        String source = new String(Files.readAllBytes(Paths.get(
            "/home/hatch/workspace/formmitra-app/src/com/formmitra/app/MainActivity.kt")), "UTF-8");
        String cameraSource = new String(Files.readAllBytes(Paths.get(
            "/home/hatch/workspace/formmitra-app/src/com/formmitra/app/InAppCamera.kt")), "UTF-8");
        assertFalse(source.contains("ACTION_IMAGE_CAPTURE"));
        assertFalse(cameraSource.contains("ACTION_IMAGE_CAPTURE"));
        assertTrue(cameraSource.contains("CameraManager"));
        assertTrue(cameraSource.contains("TextureView"));
        assertTrue(cameraSource.contains("ImageReader"));
        String manifest = new String(Files.readAllBytes(Paths.get(
            "/home/hatch/workspace/formmitra-app/AndroidManifest.xml")), "UTF-8");
        assertFalse(manifest.contains("android.media.action.IMAGE_CAPTURE"));
        assertTrue(manifest.contains("android.permission.CAMERA"));
        assertTrue(manifest.contains("android:versionName=\"2.4\""));
        System.out.println("IN-APP CAMERA + PERMISSION ONBOARDING OK");
    }
}
