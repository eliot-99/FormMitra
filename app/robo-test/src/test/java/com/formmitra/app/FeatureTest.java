package com.formmitra.app;
import android.content.Intent;
import android.graphics.*;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.io.File;
import java.lang.reflect.*;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class FeatureTest {

    private Object call(Object o, String name, Class<?>[] types, Object... args) throws Exception {
        Method m = o.getClass().getDeclaredMethod(name, types);
        m.setAccessible(true); return m.invoke(o, args);
    }
    private Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(o);
    }
    private void setField(Object o, String name, Object v) throws Exception {
        Field f = o.getClass().getDeclaredField(name); f.setAccessible(true); f.set(o, v);
    }
    private List<View> allViews(View v) {
        List<View> out = new ArrayList<>(); out.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) out.addAll(allViews(g.getChildAt(i)));
        }
        return out;
    }
    private Bitmap photo() {
        Bitmap b = Bitmap.createBitmap(900, 1100, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Color.rgb(220,228,236));
        Paint p = new Paint(); Random r = new Random(11);
        for (int i=0;i<8000;i++){p.setColor(Color.rgb(r.nextInt(256),r.nextInt(256),r.nextInt(256)));
            c.drawPoint(r.nextInt(900),r.nextInt(1100),p);}
        p.setColor(Color.rgb(198,150,118)); c.drawOval(new RectF(270,130,630,570),p);
        p.setColor(Color.rgb(40,70,120)); c.drawRect(160,640,740,1100,p);
        return b;
    }
    private Bitmap signature() {
        Bitmap b = Bitmap.createBitmap(1400,500,Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Color.rgb(238,236,228));
        Paint p = new Paint(); p.setColor(Color.rgb(25,25,70)); p.setStrokeWidth(8f);
        p.setStyle(Paint.Style.STROKE); p.setAntiAlias(true);
        Path path=new Path(); path.moveTo(80,260); Random r=new Random(5);
        for(int i=1;i<60;i++) path.lineTo(80+i*21,260+(r.nextInt(220)-110));
        c.drawPath(path,p); return b;
    }
    private Preset preset(String id){ for(Preset p:Presets.INSTANCE.getAll()) if(p.getId().equals(id)) return p; return null; }

    @Test public void homeSearchFiltersPresets() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).create().start().resume().get();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(2, java.util.concurrent.TimeUnit.SECONDS);
        for(View v: allViews(a.getWindow().getDecorView()))
            if("permission_later".equals(String.valueOf(v.getTag()))) v.performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        EditText search=null;
        for(View v: allViews(a.getWindow().getDecorView())) if(v instanceof EditText) search=(EditText)v;
        assertNotNull(search);
        search.setText("WBPSC");
        int cards=0;
        for(View v: allViews(a.getWindow().getDecorView()))
            if(v instanceof TextView && ((TextView)v).getText().toString().contains("138 × 177")) cards++;
        assertTrue("WBPSC preset visible after search", cards>=1);
        search.setText("zzzznope");
        boolean empty=false;
        for(View v: allViews(a.getWindow().getDecorView()))
            if(v instanceof TextView && ((TextView)v).getText().toString().contains("No matching preset was found")) empty=true;
        assertTrue(empty);
        System.out.println("SEARCH_OK");
    }

    @Test public void cropExportExactAspectAndRotate() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).create().start().resume().get();
        CropView crop = new CropView(a);
        crop.setAspectW(200f); crop.setAspectH(230f); crop.setShowFaceGuide(true);
        crop.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),
                     View.MeasureSpec.makeMeasureSpec(1000,View.MeasureSpec.EXACTLY));
        crop.layout(0,0,1080,1000);
        crop.setBitmap(photo());
        Bitmap out = crop.exportCrop(600,690);
        assertNotNull(out); assertEquals(600,out.getWidth()); assertEquals(690,out.getHeight());
        crop.setRotationDeg(90f); crop.resetTransform();
        Bitmap out2 = crop.exportCrop(600,690);
        assertNotNull(out2); assertEquals(600,out2.getWidth());
        // draw must not crash
        Bitmap canvasBmp = Bitmap.createBitmap(1080,1000,Bitmap.Config.ARGB_8888);
        crop.draw(new Canvas(canvasBmp));
        System.out.println("CROP_OK");
    }

    @Test public void signatureCleanWhitensPaper() {
        Bitmap cleaned = ImageEngine.INSTANCE.thresholdClean(signature(),170);
        int corner = cleaned.getPixel(5,5);
        assertEquals(255, Color.red(corner));
        assertEquals(255, Color.green(corner));
        System.out.println("SIG_CLEAN_OK");
    }

    @Test public void whitenBackgroundLightens() {
        Bitmap b = Bitmap.createBitmap(100,100,Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.rgb(200,205,210));
        Bitmap out = ImageEngine.INSTANCE.whiten(b);
        assertTrue(Color.red(out.getPixel(50,50)) > 220);
        System.out.println("WHITEN_OK");
    }

    @Test public void editorFieldsPrefilledAndMakeResultFlow() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).create().start().resume().get();
        call(a,"openPreset",new Class[]{Preset.class},preset("ibps-photo"));
        setField(a,"sourceBitmap",photo());
        call(a,"showEditor",new Class[]{});
        List<String> nums=new ArrayList<>();
        for(View v: allViews(a.getWindow().getDecorView()))
            if(v instanceof EditText) nums.add(((EditText)v).getText().toString());
        assertTrue("editor fields prefilled: "+nums,
            nums.contains("200")&&nums.contains("230")&&nums.contains("20")&&nums.contains("50"));
        // make file (async thread) then wait for result screen state
        call(a,"makeFile",new Class[]{});
        MadeFile made=null;
        for(int i=0;i<60;i++){ Thread.sleep(200);
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            made=(MadeFile)field(a,"lastMade"); if(made!=null) break; }
        assertNotNull("made file",made);
        assertEquals(200,made.getWidth()); assertEquals(230,made.getHeight());
        assertTrue(made.getBytes().length>=20*1024 && made.getBytes().length<=50*1000);
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        boolean pass=false;
        for(View v: allViews(a.getWindow().getDecorView()))
            if(v instanceof TextView && ((TextView)v).getText().toString().contains("Ready to upload")) pass=true;
        assertTrue("result ready screen",pass);
        System.out.println("MAKE_FLOW_OK "+made.getBytes().length+" bytes");
    }

    @Test public void historySaveAndShareIntent() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).create().start().resume().get();
        call(a,"openPreset",new Class[]{Preset.class},preset("ssc-sig"));
        MadeFile made = ImageEngine.INSTANCE.make(signature(),preset("ssc-sig"),
            new MakeOptions(0f,0f,false,true,170,false));
        setField(a,"lastFileName","ssc_signature.jpg");
        call(a,"saveToHistory",new Class[]{MadeFile.class,Preset.class},made,preset("ssc-sig"));
        File dir=(File)call(a,"historyDir",new Class[]{});
        assertTrue(dir.listFiles()!=null && dir.listFiles().length>=1);
        call(a,"showHistory",new Class[]{});
        boolean shown=false;
        for(View v: allViews(a.getWindow().getDecorView()))
            if(v instanceof TextView && ((TextView)v).getText().toString().contains("ssc_signature")) shown=true;
        assertTrue("history lists file",shown);
        call(a,"shareMade",new Class[]{MadeFile.class},made);
        Intent chooser = Shadows.shadowOf(a).getNextStartedActivity();
        assertNotNull("share chooser started",chooser);
        System.out.println("HISTORY_SHARE_OK");
    }

    @Test public void saveToGalleryNoCrash() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).create().start().resume().get();
        MadeFile made = ImageEngine.INSTANCE.make(photo(),preset("ibps-photo"),
            new MakeOptions(0f,0f,false,false,170,false));
        setField(a,"lastFileName","ibps_photo.jpg");
        call(a,"saveToGallery",new Class[]{MadeFile.class},made);
        System.out.println("SAVE_GALLERY_OK (robolectric provider)");
    }

    @Test public void customPresetEditableSpec() throws Exception {
        Preset custom = preset("custom").copy("custom","Custom size",DocType.DOCUMENT,
            413,531,15,45,300,"x",null,true);
        MadeFile made = ImageEngine.INSTANCE.make(photo(),custom,
            new MakeOptions(10f,10f,true,false,170,false));
        assertEquals(413,made.getWidth()); assertEquals(531,made.getHeight());
        assertTrue(made.getBytes().length>=15*1024 && made.getBytes().length<=45*1000);
        System.out.println("CUSTOM_OK "+made.getBytes().length);
    }

    @Test public void impossibleSpecFailsHonestlyNotCrash() {
        Preset hard = new Preset("hard","Hard",DocType.PHOTO,2000,2000,1,2,200,"x",null,false);
        MadeFile made = ImageEngine.INSTANCE.make(photo(),hard,
            new MakeOptions(0f,0f,false,false,170,false));
        // cannot fit 2000x2000 photo in 2KB: engine returns smallest, UI shows FAIL check
        assertNotNull(made);
        System.out.println("IMPOSSIBLE_SPEC bytes="+made.getBytes().length+" (UI will show check)");
    }
}
