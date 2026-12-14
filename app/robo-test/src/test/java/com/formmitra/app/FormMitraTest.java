package com.formmitra.app;
import android.graphics.*;
import android.view.View;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.io.*;
import java.util.Random;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class FormMitraTest {

    @Test public void launchesAndScreenshot() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).create().start().resume().get();
        assertNotNull(a.getWindow().getDecorView());
        View root = a.getWindow().getDecorView();
        int w = 1080, h = 2200;
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                     View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, w, h);
        Bitmap shot = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(shot));
        File out = new File("/home/hatch/workspace/formmitra-app/qa/home.png");
        out.getParentFile().mkdirs();
        try (FileOutputStream fos = new FileOutputStream(out)) {
            shot.compress(Bitmap.CompressFormat.PNG, 100, fos);
        }
        System.out.println("LAUNCH_OK screenshot=" + out.length());
    }

    private void shot(MainActivity a, String name) throws Exception {
        View root = a.getWindow().getDecorView();
        int w = 1080, h = 2200;
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                     View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, w, h);
        Bitmap s = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(s));
        File out = new File("/home/hatch/workspace/formmitra-app/qa/" + name);
        try (FileOutputStream fos = new FileOutputStream(out)) {
            s.compress(Bitmap.CompressFormat.PNG, 100, fos);
        }
        System.out.println("SHOT " + name + " " + out.length());
    }

    @Test public void pickAndEditorScreens() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).create().start().resume().get();
        Preset ibps = null;
        for (Preset x : Presets.INSTANCE.getAll()) if (x.getId().equals("ibps-photo")) ibps = x;
        java.lang.reflect.Method open = MainActivity.class.getDeclaredMethod("openPreset", Preset.class);
        open.setAccessible(true); open.invoke(a, ibps);
        shot(a, "pick.png");
        java.lang.reflect.Field sb = MainActivity.class.getDeclaredField("sourceBitmap");
        sb.setAccessible(true); sb.set(a, samplePhoto());
        java.lang.reflect.Method ed = MainActivity.class.getDeclaredMethod("showEditor");
        ed.setAccessible(true); ed.invoke(a);
        shot(a, "editor.png");
    }

    private Bitmap samplePhoto() {
        Bitmap b = Bitmap.createBitmap(900, 1100, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(Color.rgb(215, 225, 235));
        Paint p = new Paint();
        Random r = new Random(7);
        for (int i = 0; i < 9000; i++) {
            p.setColor(Color.rgb(r.nextInt(256), r.nextInt(256), r.nextInt(256)));
            c.drawPoint(r.nextInt(900), r.nextInt(1100), p);
        }
        p.setColor(Color.rgb(198, 150, 118));
        c.drawOval(new RectF(270, 130, 630, 570), p);
        p.setColor(Color.rgb(40, 70, 120));
        c.drawRect(160, 640, 740, 1100, p);
        return b;
    }

    private Bitmap sampleSignature() {
        Bitmap b = Bitmap.createBitmap(1400, 500, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(Color.rgb(246, 244, 238));
        Paint p = new Paint();
        p.setColor(Color.rgb(20, 20, 60)); p.setStrokeWidth(7f);
        p.setStyle(Paint.Style.STROKE); p.setAntiAlias(true);
        Path path = new Path(); path.moveTo(80, 260);
        Random r = new Random(3);
        for (int i = 1; i < 60; i++) path.lineTo(80 + i * 21, 260 + (r.nextInt(220) - 110));
        c.drawPath(path, p);
        return b;
    }

    @Test public void engineExactKbAllPresets() {
        Bitmap photo = samplePhoto(), sig = sampleSignature();
        int pass = 0;
        for (Preset preset : Presets.INSTANCE.getAll()) {
            if (preset.getCustom()) continue;
            Bitmap src = preset.getDoc() == DocType.PHOTO ? photo : sig;
            MakeOptions opt = new MakeOptions(0f, 0f, false,
                preset.getDoc() != DocType.PHOTO, 170, false);
            MadeFile made = ImageEngine.INSTANCE.make(src, preset, opt);
            Bitmap decoded = BitmapFactory.decodeByteArray(made.getBytes(), 0, made.getBytes().length);
            assertNotNull(preset.getId() + " decode", decoded);
            assertEquals(preset.getId() + " width", preset.getWidth(), decoded.getWidth());
            assertEquals(preset.getId() + " height", preset.getHeight(), decoded.getHeight());
            assertTrue(preset.getId() + " size " + made.getBytes().length +
                    " not in " + preset.getMinBytes() + ".." + preset.getMaxBytes(),
                made.getBytes().length >= preset.getMinBytes() &&
                made.getBytes().length <= preset.getMaxBytes());
            System.out.printf("PASS %-14s %dx%d %.1f KB q=%d%n", preset.getId(),
                made.getWidth(), made.getHeight(), made.getSizeKb(), made.getQuality());
            pass++;
        }
        System.out.println("ENGINE_PRESETS_PASS=" + pass);
    }

    @Test public void enginePngExactKb() {
        Preset p = null;
        for (Preset x : Presets.INSTANCE.getAll()) if (x.getId().equals("ibps-sig")) p = x;
        MadeFile made = ImageEngine.INSTANCE.make(sampleSignature(), p,
            new MakeOptions(0f, 0f, false, true, 170, true));
        Bitmap d = BitmapFactory.decodeByteArray(made.getBytes(), 0, made.getBytes().length);
        assertNotNull(d);
        assertEquals(140, d.getWidth()); assertEquals(60, d.getHeight());
        assertTrue(made.getBytes().length >= p.getMinBytes() &&
                   made.getBytes().length <= p.getMaxBytes());
        System.out.println("PNG_PASS " + made.getBytes().length + " bytes");
    }
}
