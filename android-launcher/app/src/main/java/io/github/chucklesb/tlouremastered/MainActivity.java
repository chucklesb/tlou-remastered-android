package io.github.chucklesb.tlouremastered;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import org.json.JSONObject;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.Executors;

/** TLOU launcher: PKG or extracted game -> automatic on-device preparation. */
public final class MainActivity extends Activity {
    private static final int PICK_GAME=501, PICK_DRIVER=502, PICK_PKG=503, PICK_DEST=504, SAVE_LOGS=505, IMPORT_SAVES=506, EXPORT_SAVES=507,
        PICK_UPDATE_PKG=508, PICK_UPDATE_FOLDER=509;
    private static final int BACKGROUND=0xff101613, PANEL=0xff1b2520, TEXT=0xffe7e9df, MUTED=0xffa6b0a4, ACCENT=0xffc2cf96;
    private SharedPreferences prefs;
    private TextView gameInfo, driverInfo, status, permission;
    private ProgressBar progress;
    private final List<Button> buttons=new ArrayList<>();
    private final java.util.concurrent.ExecutorService worker=Executors.newSingleThreadExecutor();
    private boolean busy;
    private String currentTab="home";
    private Runnable afterPermission;
    private Uri pendingPkg;
    private InstallTools tools;
    private boolean directLaunchConsumed;
    private boolean firstRunDialogShown;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs=getSharedPreferences("tlou",MODE_PRIVATE);
        PortSettings.retireTestPreferences(this);
        // Log 32 actually ran at 720p with six effect-disabling patches.
        // Only set these on a fresh install; never overwrite earlier choices.
        SharedPreferences.Editor initial=prefs.edit();
        if(!prefs.contains("resolution"))initial.putString("resolution","720");
        for(String effect:PortSettings.EFFECTS)
            if(!prefs.contains(effect))
                initial.putBoolean(effect,
                    !effect.equals("omni_light_shadows") && !effect.equals("spot_light_shadows") &&
                    !effect.equals("distant_geometry_lod") && !effect.equals("ssr"));
        // Preserve every previously selected shadow patch on upgrades. The
        // old one-time migration reset flags AFTER code was already compiled
        // into ARM64, causing an AOT launch failure. Fresh installs get OFF
        // defaults above; stored choices are never silently overwritten.
        if(!prefs.getBoolean("shadow_experimental_defaults_fixed_v1",false))
            initial.putBoolean("shadow_experimental_defaults_fixed_v1",true);
        initial.apply();
        // Keep paths chosen in the first experimental APK.
        if (!prefs.contains("game_path")) prefs.edit().putString("game_path",getPreferences(0).getString("prepared_path","")).apply();
        if (saved!=null && saved.getString("pending_pkg")!=null) pendingPkg=Uri.parse(saved.getString("pending_pkg"));
        tools=new InstallTools(this);
        getWindow().setStatusBarColor(BACKGROUND);
        getWindow().setNavigationBarColor(BACKGROUND);
        buildHome();
        // Storage authorization is the first onboarding interaction, before
        // game selection and before any optional driver setup.
        if(!prefs.getBoolean("onboarding_seen",false)) {
            if(!access())withAccess(this::showFirstRunSetup);
            else showFirstRunSetup();
        } else scheduleDirectLaunch();
        // Optional packaged driver installation runs off the main/UI thread.
        worker.execute(()->{
            try { BuiltinDrivers.ensureDefault(this); }
            catch(Exception e) { android.util.Log.w("TLOU", "Bundled Turnip auto-select unavailable", e); }
            runOnUiThread(()->{if(!isDestroyed())refresh();});
        });
    }
    private void showFirstRunSetup() {
        if(firstRunDialogShown || isFinishing())return;
        firstRunDialogShown=true;
        GameSetupDialog.show(this,selection->{
            prefs.edit().putBoolean("onboarding_seen",true).apply();
            if(selection==0)pickFile(PICK_PKG);
            else if(selection==1)pickFolder(PICK_GAME);
            else scheduleDirectLaunch();
        });
    }

    private void scheduleDirectLaunch() {
        if(directLaunchConsumed || !prefs.getBoolean("launch_direct",false) ||
            prefs.getString("game_path","").isEmpty())return;
        directLaunchConsumed=true;
        new android.os.Handler(android.os.Looper.getMainLooper()).post(
            ()->withAccess(()->prepareSelected(true)));
    }
    private void selectTab(String tab) {
        if(busy)return;
        currentTab=tab;buildHome();
    }
    private void addTab(LinearLayout tabs,String title,String tab) {
        TextView label=text(title,12,currentTab.equals(tab)?0xffe9efd9:MUTED);
        label.setGravity(Gravity.CENTER);label.setTypeface(null,
            currentTab.equals(tab)?Typeface.BOLD:Typeface.NORMAL);
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(currentTab.equals(tab)?0xff3e4e36:0xff1b2520);
        shape.setCornerRadius(dp(8));label.setBackground(shape);
        label.setOnClickListener(v->selectTab(tab));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(45),1);
        lp.setMargins(dp(2),0,dp(2),0);tabs.addView(label,lp);
    }
    private void choice(LinearLayout parent,String key,String heading,
                        String[] names,String[] values,String fallback) {
        parent.addView(text(heading,13,ACCENT));
        Spinner spinner=new Spinner(this,Spinner.MODE_DROPDOWN);
        String[] translated=new String[names.length];
        for(int i=0;i<names.length;i++)translated[i]=TlouLanguage.t(this,names[i]);
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,
            android.R.layout.simple_spinner_dropdown_item,translated);
        spinner.setAdapter(adapter);
        String value=prefs.getString(key,fallback);int initial=0;
        for(int i=0;i<values.length;i++)if(values[i].equals(value))initial=i;
        spinner.setSelection(initial);spinner.setTag(initial);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> parent){}
            public void onItemSelected(AdapterView<?> parent,View view,int index,long id){
                if((Integer)spinner.getTag()==index)return;
                spinner.setTag(index);prefs.edit().putString(key,values[index]).apply();
                refresh();
            }
        });parent.addView(spinner,new LinearLayout.LayoutParams(-1,dp(46)));
    }
    private void toggleSetting(LinearLayout parent,String key,String label,boolean fallback) {
        Switch sw=new Switch(this);sw.setText(TlouLanguage.t(this,label));sw.setTextSize(14);
        sw.setTextColor(TEXT);sw.setPadding(0,dp(8),0,dp(8));
        sw.setChecked(prefs.getBoolean(key,fallback));
        sw.setOnCheckedChangeListener((v,checked)->prefs.edit().putBoolean(key,checked).apply());
        parent.addView(sw);
    }
    /** Resize all on-screen buttons and their touch targets, preserving the saved layout. */
    private void controlSizeSetting(LinearLayout parent) {
        final int minPercent=75, maxPercent=160;
        final int initial=Math.max(minPercent,Math.min(maxPercent,prefs.getInt("control_size","classic".equals(prefs.getString("control_style","action"))?120:100)));
        TextView label=text(TlouLanguage.t(this,"Tamanho dos controles (%)")+": "+initial+"%",13,ACCENT);
        parent.addView(label);
        SeekBar seek=new SeekBar(this);
        seek.setMax(maxPercent-minPercent);
        seek.setProgress(initial-minPercent);
        seek.setContentDescription(TlouLanguage.t(this,"Tamanho dos controles (%)"));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar,int value,boolean user) {
                final int percent=minPercent+value;
                label.setText(TlouLanguage.t(MainActivity.this,"Tamanho dos controles (%)")+": "+percent+"%");
                if(user)prefs.edit().putInt("control_size",percent).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        parent.addView(seek,new LinearLayout.LayoutParams(-1,dp(42)));
    }
    private void languageChoice(LinearLayout parent) {
        parent.addView(text("Idioma do aplicativo",13,ACCENT));
        Spinner spinner=new Spinner(this,Spinner.MODE_DROPDOWN);
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,
            android.R.layout.simple_spinner_dropdown_item,TlouLanguage.options(this));
        spinner.setAdapter(adapter);
        int initial=TlouLanguage.selectedOption(this);spinner.setSelection(initial);spinner.setTag(initial);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> parent){}
            public void onItemSelected(AdapterView<?> parent,View view,int index,long id){
                if((Integer)spinner.getTag()==index)return;
                spinner.setTag(index);prefs.edit().putString("ui_language",TlouLanguage.selectedCode(index)).apply();
                buildHome(); // app language is immediate and never changes guest/game language
            }
        });parent.addView(spinner,new LinearLayout.LayoutParams(-1,dp(48)));
    }
    private void screenChoice(LinearLayout parent) {
        parent.addView(text("Tela",13,ACCENT));
        Spinner spinner=new Spinner(this,Spinner.MODE_DROPDOWN);
        String[] labels={
            TlouLanguage.t(this,"Ajustar à tela (proporção original)"),
            TlouLanguage.t(this,"Preencher tela (sem barras)")};
        spinner.setAdapter(new ArrayAdapter<>(this,
            android.R.layout.simple_spinner_dropdown_item,labels));
        int initial=prefs.getBoolean("fullscreen",false)?1:0;
        spinner.setSelection(initial);spinner.setTag(initial);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> parent){}
            public void onItemSelected(AdapterView<?> parent,View view,int index,long id){
                if((Integer)spinner.getTag()==index)return;
                spinner.setTag(index);prefs.edit().putBoolean("fullscreen",index==1).apply();
            }
        });parent.addView(spinner,new LinearLayout.LayoutParams(-1,dp(46)));
    }
    private void buildHome() {
        gameInfo=null;driverInfo=null;permission=null;
        buttons.clear();
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
        scroll.setBackgroundColor(BACKGROUND);
        LinearLayout root=column();root.setPadding(dp(18),dp(18),dp(18),dp(22));
        scroll.addView(root);
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        TextView brand=text("DAEDALUS  /  ANDROID",12,ACCENT);brand.setLetterSpacing(.14f);
        header.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        TextView version=text("v"+TlouDialogs.version(this),13,ACCENT);
        version.setGravity(Gravity.RIGHT);header.addView(version,new LinearLayout.LayoutParams(dp(60),-2));
        root.addView(header);
        if(currentTab.equals("home")) {
            // The hero is bundled with the APK: shown immediately and offline,
            // like the other Daedalus game launchers.
            // Keep the original hero image but cover its legacy "v0.1" mark with
            // the actual installed APK version (prevents mismatches on upgrades).
            FrameLayout artFrame=new FrameLayout(this);
            artFrame.setBackground(background(PANEL));
            artFrame.setClipToOutline(true);
            ImageView hero=new ImageView(this);
            hero.setImageResource(R.drawable.tlou_hero);
            hero.setContentDescription("The Last of Us Remastered");
            hero.setScaleType(ImageView.ScaleType.CENTER_CROP);
            artFrame.addView(hero,new FrameLayout.LayoutParams(-1,-1));
            TextView artVersion=text("v"+TlouDialogs.version(this),11,TEXT);
            artVersion.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));
            artVersion.setBackgroundColor(0xff101613);
            artVersion.setPadding(dp(9),dp(2),dp(9),dp(4));
            FrameLayout.LayoutParams artBadge=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.RIGHT);
            artBadge.setMargins(0,dp(4),dp(5),0);
            artFrame.addView(artVersion,artBadge);
            LinearLayout.LayoutParams art=new LinearLayout.LayoutParams(-1,dp(210));
            art.topMargin=dp(8);art.bottomMargin=dp(13);
            root.addView(artFrame,art);
        } else {
            TextView title=text("THE LAST OF US",34,TEXT);
            title.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));root.addView(title);
            TextView subtitle=text("R E M A S T E R E D",12,ACCENT);
            subtitle.setPadding(0,0,0,dp(14));root.addView(subtitle);
        }

        LinearLayout tabs=new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        addTab(tabs,"Início","home");addTab(tabs,"Patches","patches");
        addTab(tabs,"Ajustes","settings");addTab(tabs,"Sobre","about");
        LinearLayout.LayoutParams tabLP=new LinearLayout.LayoutParams(-1,dp(45));
        tabLP.bottomMargin=dp(18);root.addView(tabs,tabLP);

        if(currentTab.equals("home")) {
            LinearLayout game=card(root,"SEU JOGO");
            gameInfo=text("",13,TEXT);gameInfo.setMaxLines(3);game.addView(gameInfo);
            add(game,"JOGAR",true,()->withAccess(()->prepareSelected(true)));
            add(game,"Escolher pasta do jogo",false,()->withAccess(()->pickFolder(PICK_GAME)));
            add(game,"Instalar por PKG",false,()->withAccess(()->pickFile(PICK_PKG)));
            TextView manual=text("Informar caminho da pasta",12,ACCENT);
            manual.setOnClickListener(v->{if(!busy)manualPath();});game.addView(manual);
            toggleSetting(game,"launch_direct","Entrar direto no jogo",false);
            LinearLayout updates=card(root,"ATUALIZAÇÃO DO JOGO");
            updates.addView(text("A atualização substitui arquivos do jogo. Faça backup antes.",12,MUTED));
            add(updates,"Atualizar por PKG",false,()->withAccess(()->pickFile(PICK_UPDATE_PKG)));
            add(updates,"Atualizar por pasta",false,()->withAccess(()->pickFolder(PICK_UPDATE_FOLDER)));
            add(game,"Sair do aplicativo",false,this::finishAffinity);
        } else if(currentTab.equals("patches")) {
            LinearLayout box=card(root,"PATCHES");
            choice(box,"resolution","Resolução interna",
                new String[]{"Original (1080p)","1280 × 720","960 × 540","640 × 360"},
                new String[]{"original","720","540","360"},"original");
            toggleSetting(box,"ssao","Desativar SSAO",true);
            toggleSetting(box,"motion_blur","Desativar desfoque de movimento",true);
            toggleSetting(box,"depth_of_field","Desativar profundidade de campo",true);
            toggleSetting(box,"bloom","Desativar bloom",true);
            toggleSetting(box,"sunlight_shadows","Desativar sombras solares",true);
            toggleSetting(box,"subsurface","Desativar subsurface",true);
            toggleSetting(box,"omni_light_shadows","Desativar sombras de luzes omni (1.11)",false);
            toggleSetting(box,"spot_light_shadows","Desativar sombras de holofotes (1.11)",false);
            toggleSetting(box,"distant_geometry_lod","Reduzir LOD da geometria distante (1.11)",false);
            toggleSetting(box,"ssr","Desativar SSR (1.11)",false);
            LinearLayout cheats=card(root,"CHEATS (1.11)");
            toggleSetting(cheats,"cheat_ammo","Munição infinita",false);
            toggleSetting(cheats,"cheat_flashlight","Lanterna infinita",false);
            cheats.addView(text("Somente campanha. Pode exigir recompilar a CPU ARM64 uma vez. Reinicie o jogo para aplicar.",12,MUTED));
            add(cheats,"Desativar cheats",false,()->{
                SharedPreferences.Editor edit=prefs.edit();
                for(String key:PortSettings.CHEATS)edit.putBoolean(key,false);
                edit.apply();buildHome();
            });
            add(box,"Restaurar patches e resolução",false,()->{
                SharedPreferences.Editor edit=prefs.edit().putString("resolution","original");
                for(String key:PortSettings.EFFECTS)edit.putBoolean(key,false);
                edit.apply();buildHome();
            });
        } else if(currentTab.equals("settings")) {
            LinearLayout video=card(root,"VÍDEO E TELA");
            screenChoice(video);
            choice(video,"game_orientation_v3","Orientação da tela",
                new String[]{"Paisagem","Paisagem invertida","Automática (sensor)"},
                new String[]{"landscape","reverse","sensor"},"landscape");
            choice(video,"fps_limit","Limite de FPS",
                new String[]{"30 FPS","60 FPS","120 FPS"},
                new String[]{"30","60","120"},"60");
            toggleSetting(video,"vsync","VSync",true);
            LinearLayout drivers=card(root,"DRIVER VULKAN");
            driverInfo=text("",12,MUTED);drivers.addView(driverInfo);
            add(drivers,"Selecionar driver Vulkan",false,this::selectDriver);
            add(drivers,"Importar driver ZIP ou SO",false,()->pickFile(PICK_DRIVER));
            choice(drivers,"turnip_ubwc_hint_mode",
                "Correção UBWC do Turnip (tela/DeX)",
                new String[]{"Automático (somente Adreno 740)","Forçar para Turnip (teste)","Desativado"},
                new String[]{"auto","on","off"},"auto");
            toggleSetting(drivers,"gpu_turbo","Adreno Turbo (sem root)",false);
            LinearLayout cpu=card(root,"CPU E DESEMPENHO");
            toggleSetting(cpu,"adpf","ADPF — ajuste dinâmico de desempenho",false);
            boolean nativeCompiled=RuntimeAot.hasCompletedVariantBuild(this);
            boolean needsRepair=RuntimeAot.needs100EntryRepair(
                this,new File(getFilesDir(),"tlou-prepared"));
            cpu.addView(text(TlouLanguage.t(this,"CPU ARM64: ")+TlouLanguage.t(this,
                needsRepair?"reparo de entradas pendente":
                nativeCompiled?"já compilada":"ainda não compilada"),12,MUTED));
            add(cpu,"Compilar CPU ARM64",false,
                ()->withAccess(this::buildSelectedAot));
            LinearLayout app=card(root,"IDIOMA E INTERFACE");
            languageChoice(app);
            LinearLayout controls=card(root,"CONTROLES E HUD");
            toggleSetting(controls,"hud_visible","Mostrar FPS",true);
            choice(controls,"hud_mode","Estilo do HUD",
                new String[]{"Completa (FPS / GPU / CPU)","FPS + tempo de frame","Apenas FPS"},
                new String[]{"full","compact","minimal"},"full");
            choice(controls,"hud_corner","Posição do HUD",
                new String[]{"Superior esquerdo","Superior direito","Inferior esquerdo",
                    "Inferior direito","Superior central","Centro da tela",
                    "Inferior central","Central esquerdo","Central direito",
                    "Personalizada (arrastar)"},
                new String[]{"0","1","2","3","4","5","6","7","8","-1"},"0");
            // The HUD style controls whether GPU/CPU are displayed; no duplicate toggles.
            choice(controls,"touch_mode","Controles na tela",
                new String[]{"Automático (ocultar com controle conectado)","Sempre mostrar","Desligado"},
                new String[]{"auto","on","off"},"auto");
            choice(controls,"control_color","Cor dos controles",
                new String[]{"Verde oliva","Âmbar","Branco","Vermelho","Azul"},
                new String[]{"olive","amber","white","red","blue"},"olive");
            choice(controls,"control_style","Estilo dos controles",
                new String[]{"Ação TLOU","PlayStation clássico"},
                new String[]{"action","classic"},"action");
            controlSizeSetting(controls);
            controls.addView(text("Para mover botões, abra o menu durante o jogo.",12,MUTED));
            toggleSetting(app,"launch_direct","Entrar direto no jogo",false);
            LinearLayout data=card(root,"SAVES");
            add(data,"Exportar saves ZIP",false,this::exportSaves);
            add(data,"Importar saves ZIP",false,()->pickFile(IMPORT_SAVES));
        } else {
            root.addView(AboutPanel.create(this,this::showLog,this::exportLogs));

        }

        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);progress.setVisibility(View.GONE);root.addView(progress);
        status=text("",12,MUTED);status.setVisibility(View.GONE);root.addView(status);
        permission=text("Permitir acesso aos arquivos",12,ACCENT);
        permission.setPadding(0,dp(10),0,dp(10));
        permission.setOnClickListener(v->withAccess(this::refresh));root.addView(permission);
        setContentView(scroll);refresh();
    }
    /** Updates belong to the selected game's CUSA, never to the Android APK. */
    private File baseForUpdate() throws Exception {
        String configured=prefs.getString("game_path","");
        if(configured.isEmpty())throw new IOException("Selecione a pasta do jogo base antes de instalar a atualização.");
        return GameInstallState.base(new File(configured));
    }

    private File updateFolder(File folder) throws Exception {
        File root=folder.getCanonicalFile();
        if(new File(root,"sce_sys/param.sfo").isFile())return root;
        File app0=new File(root,"app0");
        if(new File(app0,"sce_sys/param.sfo").isFile())return app0.getCanonicalFile();
        File[] children=root.listFiles(File::isDirectory);
        if(children!=null && children.length==1){
            File child=children[0];
            if(new File(child,"sce_sys/param.sfo").isFile())return child.getCanonicalFile();
            File nested=new File(child,"app0");
            if(new File(nested,"sce_sys/param.sfo").isFile())return nested.getCanonicalFile();
        }
        throw new IOException("Selecione a pasta extraída da atualização que contém sce_sys/param.sfo.");
    }

    private void applyGameUpdate(File chosenFolder) {
        task("Instalando atualização diretamente na pasta do jogo…",()->{
            File game=baseForUpdate();
            File patch=updateFolder(chosenFolder);
            installPhysicalUpdate(game,patch);
            update("Atualização instalada na pasta do jogo. Recompile a CPU ARM64 antes de jogar.");
        });
    }

    /** Every update source (PKG or folder) converges on one transactional physical install.
     * The extracted PKG is only a temporary staging source, NEVER a persisted overlay.
     */
    private static String bootSha256(File boot) throws Exception {
        java.security.MessageDigest digest=java.security.MessageDigest.getInstance("SHA-256");
        try(java.io.InputStream stream=new java.io.BufferedInputStream(
                new java.io.FileInputStream(boot))) {
            byte[] bytes=new byte[1024*1024];
            int length;
            while((length=stream.read(bytes))!=-1)digest.update(bytes,0,length);
        }
        StringBuilder hash=new StringBuilder(64);
        for(byte value:digest.digest())
            hash.append(String.format(java.util.Locale.ROOT,"%02x",value&255));
        return hash.toString();
    }

    private static final class MigrationWouldInvalidateAot extends IOException {
        MigrationWouldInvalidateAot(String message) { super(message); }
    }

    private void installPhysicalUpdate(File game,File patch) throws Exception {
        installPhysicalUpdate(game,patch,false);
    }

    private void installPhysicalUpdate(File game,File patch,
                                       boolean preserveExistingAot) throws Exception {
        if(game.getCanonicalFile().equals(patch.getCanonicalFile()))
            throw new IOException("A atualização deve ser diferente da pasta do jogo.");
        // Validate title, update and game assets BEFORE mutating the base.
        // After copying, re-prepare using the physically updated BASE alone.
        File preview=tools.prepare(game,patch,this::update);
        org.json.JSONObject source=GameInstallState.marker(preview);
        String expected=source==null?"":source.optString("update_version","");
        if(expected.isEmpty() || "null".equals(expected))
            throw new IOException("Atualização não reconhecida; pasta do jogo preservada.");
        String compiledBootHash="";
        if(preserveExistingAot) {
            // A previous 1.11 native compilation was created from the
            // combined base + update. Moving the files must not invalidate it.
            File report=new File(TsoProfile.work(this),"aot-report.json");
            if(report.isFile()) {
                org.json.JSONObject aotReport=new org.json.JSONObject(
                    new String(java.nio.file.Files.readAllBytes(report.toPath()),
                        java.nio.charset.StandardCharsets.UTF_8));
                if("1.11".equals(aotReport.optString("version")) &&
                   "aarch64_generated_native_ready".equals(aotReport.optString("status")))
                    compiledBootHash=aotReport.optString("input_boot_sha256","");
            }
            if(compiledBootHash.length()==64 &&
               !compiledBootHash.equalsIgnoreCase(
                    bootSha256(new File(preview,"boot-linked.bin"))))
                throw new MigrationWouldInvalidateAot(
                    "A preparação 1.11 já difere da CPU ARM64 compilada. Mantendo o update separado.");
        }
        try(SaveArchive.Guard guard=SaveArchive.lock(new File(getFilesDir(),"tlou/user"))) {
            try(UpdateInPlace.Transaction transaction=UpdateInPlace.apply(game,patch,this::update)) {
                File prepared=tools.prepare(game,null,this::update);
                org.json.JSONObject record=GameInstallState.marker(prepared);
                if(record==null || !expected.equals(record.optString("version")))
                    throw new IOException("Versão instalada não corresponde ao update; alteração revertida.");
                if(preserveExistingAot && compiledBootHash.length()==64 &&
                   !compiledBootHash.equalsIgnoreCase(
                        bootSha256(new File(prepared,"boot-linked.bin"))))
                    throw new MigrationWouldInvalidateAot(
                        "A migração modificaria o executável usado pela CPU ARM64 1.11. Update mantido separado.");
                // Only commit after matching BOTH the installed version and
                // the existing ARM64 boot hash. Transaction close rolls back
                // every changed base-game file on any failure.
                transaction.commit();
                prefs.edit().remove("update_game").remove("update_path")
                    .putString("game_path",game.getAbsolutePath())
                    .putString("prepared_path",prepared.getAbsolutePath()).commit();
                RunLog.write(this,"Update instalado fisicamente: "+game.getAbsolutePath()
                    +" • versão="+expected+" • sem overlay separado");
            }
        }
    }

    private File automaticUpdateDestination(File game) throws IOException {
        // A large PKG may not fit the app's internal cache. Use an ephemeral
        // sibling next to the game, where the user already has write access.
        File parent=game.getCanonicalFile().getParentFile();
        if(parent!=null && parent.isDirectory() && parent.canWrite())return parent;
        throw new IOException("A pasta do jogo não permite extrair temporariamente o PKG. "
            +"Conceda acesso de escrita à pasta que contém o jogo.");
    }

    private void installGameUpdatePkg(File pkg) {
        task("Extraindo PKG e atualizando diretamente o jogo…",()->{
            File game=baseForUpdate();
            File parent=automaticUpdateDestination(game);
            File container=new File(parent,".tlou-update-extract-"+UUID.randomUUID()).getCanonicalFile();
            if(!container.mkdir())throw new IOException("Sem espaço ou permissão para extrair o PKG.");
            try {
                File patch=tools.extractUpdate(pkg,container,this::update);
                installPhysicalUpdate(game,patch);
                update("PKG integrado na pasta do jogo. Recompile a CPU ARM64 antes de jogar.");
            } finally {
                // Temporary extraction is not the installed update. Delete it
                // on success AND on failure; the transaction handles rollback.
                InstallTools.delete(container);
            }
        });
    }

    private File updateForGame(File game) throws Exception {
        return GameInstallState.update(game,selected(),new File(getFilesDir(),"tlou-prepared"),prefs);
    }

    /**
     * Automatic 1.11 migration is conditional on the actual PS4 param.sfo:
     * a folder already at 1.11 is never updated twice, while a 1.00 base
     * with a valid separate 1.11 update is migrated transactionally.
     * Existing ARM64 1.11 code is protected by comparing its original
     * boot-linked.bin SHA-256 before committing the physical update.
     */
    private File prepareForNativeAot(File game) throws Exception {
        String physicalVersion=Ps4SfoVersion.fromInstalledFolder(game);
        if("1.11".equals(physicalVersion)) {
            // Ignore a legacy update_path or stale .previous marker.
            // Physical 1.11 is already current and its compiled AOT stays put.
            File prepared=tools.prepare(game,null,this::update);
            RunLog.write(this,"Jogo já está em 1.11. Migração desnecessária; CPU ARM64 preservada.");
            return prepared;
        }
        if(!"1.00".equals(physicalVersion))
            throw new IOException("Versão PS4 não reconhecida: "+physicalVersion);
        File installedUpdate=updateForGame(game);
        if(installedUpdate==null) {
            File prepared=tools.prepare(game,null,this::update);
            RunLog.write(this,"Jogo 1.00 sem update 1.11: execução e compilação não suportadas.");
            return prepared;
        }
        if(!"1.11".equals(Ps4SfoVersion.fromFolder(installedUpdate)))
            throw new IOException("O update selecionado não é 1.11; pasta base 1.00 preservada.");
        update("Migrando automaticamente a atualização 1.11 para a pasta do jogo…");
        try {
            installPhysicalUpdate(game,installedUpdate,true);
            File prepared=tools.prepare(game,null,this::update);
            if(!"1.11".equals(Ps4SfoVersion.fromFolder(game)) ||
               !"111".equals(TsoProfile.gameCode(GameInstallState.marker(prepared))))
                throw new IOException("Migração 1.11 não confirmada após instalação.");
            RunLog.write(this,"Migração automática 1.00 → 1.11 concluída, CPU ARM64 preservada.");
            return prepared;
        } catch(MigrationWouldInvalidateAot unsafe) {
            // Do not make the user recompile 75k ARM64 units just because the
            // physical update maps the executable differently. Keep playing
            // via the established 1.11 overlay and retry migration only if safe.
            RunLog.write(this,"Migração física adiada: "+unsafe.getMessage());
            update("Atualização 1.11 mantida separada para preservar a CPU ARM64 compilada.");
            File prepared=tools.prepare(game,installedUpdate,this::update);
            if(!"111".equals(TsoProfile.gameCode(GameInstallState.marker(prepared))))
                throw new IOException("O update 1.11 não está ativo.");
            return prepared;
        }
    }

    private void exportLogs() {
        Intent save=new Intent(Intent.ACTION_CREATE_DOCUMENT);save.setType("application/zip");save.addCategory(Intent.CATEGORY_OPENABLE);
        save.putExtra(Intent.EXTRA_TITLE,"TLOU-Android-Logs.zip");startActivityForResult(save,SAVE_LOGS);
    }
    private File saveUser(){return new File(getFilesDir(),"tlou/user");}
    private void exportSaves() {
        Intent save=new Intent(Intent.ACTION_CREATE_DOCUMENT);save.setType("application/zip");save.addCategory(Intent.CATEGORY_OPENABLE);
        save.putExtra(Intent.EXTRA_TITLE,"TLOU-Saves-"+new java.text.SimpleDateFormat("yyyyMMdd-HHmmss",java.util.Locale.ROOT).format(new Date())+".zip");
        startActivityForResult(save,EXPORT_SAVES);
    }
    private void openReference(String url) {
        startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));
    }
    private int dp(int value) { return Math.round(value*getResources().getDisplayMetrics().density); }
    private LinearLayout column() { LinearLayout l=new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private TextView text(String message,int size,int color) {
        TextView t=new TextView(this); t.setText(TlouLanguage.t(this,message)); t.setTextSize(size); t.setTextColor(color); t.setPadding(0,dp(5),0,dp(7)); return t;
    }
    private GradientDrawable background(int color) { GradientDrawable d=new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(12)); return d; }
    private LinearLayout card(LinearLayout root,String title) {
        LinearLayout c=column(); c.setPadding(dp(16),dp(12),dp(16),dp(12)); c.setBackground(background(PANEL));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2); lp.bottomMargin=dp(14); root.addView(c,lp);
        TextView heading=text(title,11,ACCENT); heading.setLetterSpacing(0.12f); c.addView(heading); return c;
    }
    private void add(LinearLayout parent,String label,boolean primary,Runnable action) {
        Button b=new Button(this); b.setText(TlouLanguage.t(this,label)); b.setTextSize(14); b.setAllCaps(false); b.setMinHeight(dp(48));
        b.setTextColor(primary?BACKGROUND:TEXT); b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(primary?ACCENT:0xff303c33));
        b.setOnClickListener(v->{if(!busy)action.run();}); LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(50)); p.topMargin=dp(8); parent.addView(b,p); buttons.add(b);
    }
    private void alert(String title,String message) { if(!isFinishing()&&!isDestroyed())TlouDialogs.show(this,new AlertDialog.Builder(this).setTitle(TlouLanguage.t(this,title)).setMessage(TlouLanguage.t(this,message)).setPositiveButton("OK",null)); }
    private void update(String message) {
        runOnUiThread(()->{if(!isDestroyed() && status!=null)
            {status.setText(TlouLanguage.t(this,message));status.setVisibility(View.VISIBLE);}});
    }
    private boolean access() { return Build.VERSION.SDK_INT<30 || Environment.isExternalStorageManager(); }
    private void withAccess(Runnable action) {
        if(access()){action.run();return;}
        afterPermission=action;
        try { startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,Uri.parse("package:"+getPackageName()))); }
        catch(Exception e){startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));}
    }
    private void pickFile(int code) { Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT); i.setType("*/*"); i.addCategory(Intent.CATEGORY_OPENABLE); i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION); startActivityForResult(i,code); }
    private void pickFolder(int code) { Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE); i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION); startActivityForResult(i,code); }
    private void refresh() {
        if(gameInfo==null && driverInfo==null && permission==null)return;
        String folder=prefs.getString("game_path","");
        if(gameInfo!=null)gameInfo.setText(folder.isEmpty()?TlouLanguage.t(this,"Nenhum jogo selecionado"):folder);
        if(driverInfo!=null)driverInfo.setText(PortSettings.summary(this)+"\n"+prefs.getString("driver_name",TlouLanguage.t(this,"Driver do sistema")));
        if(permission!=null)permission.setVisibility(access()?View.GONE:View.VISIBLE);
    }
    private void task(String message, Work work) {
        if(busy)return; busy=true; for(Button b:buttons)b.setEnabled(false); progress.setVisibility(View.VISIBLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); update(message);
        worker.execute(()->{try{work.run();}catch(Exception e){RunLog.failure(this,"Operação do launcher",e);update("A operação não foi concluída."); runOnUiThread(()->alert("Não foi possível concluir",e.getMessage()==null?e.toString():e.getMessage()));}
            finally{runOnUiThread(()->{busy=false;if(isDestroyed())return;for(Button b:buttons)b.setEnabled(true);progress.setVisibility(View.GONE);getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);refresh();});}});
    }
    private interface Work { void run() throws Exception; }
    private File selected() { return new File(prefs.getString("game_path","")); }
    private void chooseGame(File folder) {
        if(!InstallTools.prepared(folder)&&!new File(folder,"eboot.bin").isFile()) {alert("Pasta do jogo","Escolha a pasta que contém eboot.bin e sce_sys, ou uma pasta já preparada.");return;}
        prefs.edit().putString("game_path",folder.getAbsolutePath()).apply(); refresh(); prepareSelected(false);
    }
    private void prepareSelected(boolean launch) {
        if(busy)return;
        if(launch){RunLog.begin(this);RunLog.write(this,"Jogo selecionado: "+prefs.getString("game_path","")+" • driver="+prefs.getString("driver_name","Sistema"));}
        if(prefs.getString("game_path","").isEmpty()){alert("Selecione o jogo","Instale um PKG ou escolha a pasta do jogo.");return;}
        task("Verificando e preparando jogo…",()->{
            // Finish first-run Adreno 6xx/7xx driver setup before the game
            // captures its launch environment, without overriding user choice.
            try { BuiltinDrivers.ensureDefault(this); }
            catch(Exception e) { android.util.Log.w("TLOU", "Default Turnip unavailable", e); }
            // Older APKs may have a previously selected update overlay; keep
            // those installed games bootable until the user installs an update
            // physically using the new buttons. Newly installed updates never
            // store a separate update_path.
            File base=GameInstallState.base(selected());
            File prepared=launch?prepareForNativeAot(base):
                tools.prepare(base,"1.11".equals(Ps4SfoVersion.fromInstalledFolder(base)) ? null : updateForGame(base),this::update);
            SharedPreferences.Editor saved=prefs.edit()
                .putString("game_path",base.getAbsolutePath())
                .putString("prepared_path",prepared.getAbsolutePath());
            saved.apply();
            // A 1.00 base with an installed 1.11 update was already
            // resolved/migrated by prepareForNativeAot(). Only the effective
            // unsupported 1.00 image is blocked, before any AOT work.
            if(blockUnsupported100Prepared(prepared))return;
            update("Pronto para jogar.");
            if(launch) {
                try {
                    RuntimeAot.Ready check=RuntimeAot.prepare(this,prepared);
                    if(!check.pendingCodePatches.isEmpty())
                        throw new IOException("Biblioteca ARM64 desatualizada.");
                } catch(Exception aotProblem) {
                    RunLog.failure(this,"AOT 1.11 não pronto",aotProblem);
                    prefs.edit().putBoolean("launch_direct",false).apply();
                    runOnUiThread(()->{
                        if(!isDestroyed())showAotUnavailable(prepared,aotProblem);
                    });
                    return;
                }
                startPreparedGame(prepared);
            }
        });
    }
    private boolean blockUnsupported100Prepared(File prepared) throws Exception {
        // The effective version includes valid 1.11 update overlays, so
        // choosing an original 1.00 base with the 1.11 update remains valid.
        if(!"100".equals(TsoProfile.gameCode(GameInstallState.marker(prepared))))
            return false;
        prefs.edit().putBoolean("launch_direct",false).apply();
        RunLog.write(this,"Jogo 1.00 não suportado: atualize para 1.11. "+
            "Bloqueados o lançamento, a recompilação e o reparo AOT 1.00.");
        update("Versão 1.00 não suportada");
        runOnUiThread(()->{
            if(isFinishing()||isDestroyed())return;
            TlouDialogs.show(this,new AlertDialog.Builder(this)
                .setTitle(TlouLanguage.t(this,"Versão 1.00 não suportada"))
                .setMessage(TlouLanguage.t(this,
                    "The Last of Us Remastered 1.00 não é suportado nesta versão do aplicativo. Atualize o jogo para a versão 1.11 para poder jogar."))
                .setPositiveButton(TlouLanguage.t(this,"OK"),null));
        });
        return true;
    }

    private void startPreparedGame(File prepared) {
        runOnUiThread(()->{
            if(isDestroyed())return;
            try {
                if(blockUnsupported100Prepared(prepared))return;
                TsoProfile.requireSupported111(prepared);
                RunLog.write(this,"Preparação verificada. Abrindo GameActivity: "+prepared);
                Intent i=new Intent(this,GameActivity.class);
                i.putExtra("prepared_path",prepared.getAbsolutePath());
                startActivity(i);
            } catch(Throwable error) {
                RunLog.failure(this,"Falha ao abrir GameActivity",error);
                alert("Inicialização",error.toString());
            }
        });
    }

    private void showAotUnavailable(File prepared,Exception reason) {
        if(isFinishing()||isDestroyed())return;
        final String message=TlouLanguage.t(this,
            "A CPU ARM64 ainda não está pronta para este jogo. É obrigatório compilar o jogo antes de iniciar.")+
            "\n\n"+TlouLanguage.t(this,
            "Motivo técnico (veja o log para detalhes):")+" "+reason.getMessage();
        TlouDialogs.show(this,new AlertDialog.Builder(this)
            .setTitle(TlouLanguage.t(this,"CPU ARM64 não disponível"))
            .setMessage(message)
            .setNegativeButton(TlouLanguage.t(this,"Cancelar"),null)
            .setPositiveButton(TlouLanguage.t(this,"Compilar CPU ARM64"),(d,w)->
                withAccess(()->compileSelectedAot(true))));
    }

    private void showPendingAotPatches(String changed) {
        TlouDialogs.show(this,new AlertDialog.Builder(this)
            .setTitle(TlouLanguage.t(this,"Patches ARM64 ainda não aplicados"))
            .setMessage(TlouLanguage.t(this,"Estas alterações não estão na CPU ARM64 compilada: ")+
                changed+".\n\n"+
                TlouLanguage.t(this,"Para usá-las é preciso recompilar o código do jogo.")+" "+
                TlouLanguage.t(this,"A compilação pode consumir bastante RAM e armazenamento.")+" "+
                TlouLanguage.t(this,"O jogo não será iniciado com patches diferentes dos escolhidos."))
            .setNegativeButton(TlouLanguage.t(this,"Cancelar"),null)
            .setPositiveButton(TlouLanguage.t(this,"Compilar e jogar"),(d,w)->
                withAccess(()->compileSelectedAot(true))));
    }

    private void compileSelectedAot(boolean launchAfterCompile) {
        if(busy)return;
        if(prefs.getString("game_path","").isEmpty()){
            alert("Selecione o jogo","Escolha a pasta do jogo antes de compilar.");
            return;
        }
        task("Compilando patches e CPU ARM64…",()->{
            File base=GameInstallState.base(selected());
            File prepared=prepareForNativeAot(base);
            if(blockUnsupported100Prepared(prepared))return;
            TsoProfile.requireSupported111(prepared);
            update("Compilando a CPU ARM64 com todos os patches disponíveis…");
            File result=tools.buildExperimentalAot(prepared,this::update);
            File coverageFile=new File(TsoProfile.workForPrepared(this,prepared),"aot-report.json");
            org.json.JSONObject coverageReport=new org.json.JSONObject(
                new String(Files.readAllBytes(coverageFile.toPath()),
                    java.nio.charset.StandardCharsets.UTF_8));
            org.json.JSONObject coverage=coverageReport.getJSONObject("coverage");
            int valid=coverage.getInt("estimated_usable_units");
            int unsupported=coverage.getInt("unsupported_units");
            // Never advertise or launch a stale library after a recompilation.
            String pending=RuntimeAot.pendingSelectedPatches(this,prepared);
            if(!pending.isEmpty())throw new IOException(
                "A recompilação não aplicou todos os patches: "+pending+
                ". Verifique o relatório antes de jogar.");
            RuntimeAot.Ready ready=RuntimeAot.prepare(this,prepared);
            if(!ready.pendingCodePatches.isEmpty())
                throw new IOException("Patches ARM64 continuam pendentes. Não iniciando o jogo.");
            prefs.edit().putString("prepared_path",prepared.getAbsolutePath()).apply();
            String message=TlouLanguage.t(this,"CPU ARM64 atualizada: ")+valid+
                TlouLanguage.t(this," unidades válidas, ")+unsupported+
                TlouLanguage.t(this," ainda não suportadas. Variantes de patches da versão do jogo disponíveis.");
            RunLog.write(this,"CPU ARM64 recompilada e patches conferidos: "+
                message+" biblioteca="+result);
            update(message);
            if(launchAfterCompile)startPreparedGame(prepared);
        });
    }

    private void buildSelectedAot() {
        compileSelectedAot(false);
    }

    private void manualPath() {
        EditText input=new EditText(this); input.setSingleLine(true); input.setText(prefs.getString("game_path",""));input.setHint("/storage/emulated/0/Jogos/CUSA00552");
        TlouDialogs.show(this,new AlertDialog.Builder(this).setTitle(TlouLanguage.t(this,"Pasta do jogo")).setView(input).setNegativeButton(TlouLanguage.t(this,"Cancelar"),null).setPositiveButton(TlouLanguage.t(this,"Selecionar"),(d,w)->withAccess(()->chooseGame(new File(input.getText().toString().trim())))));
    }
    private void installPkg(File pkg,File parent) {
        task("Instalando PKG…",()->{
            File extracted=tools.extract(pkg,parent,this::update);
            // Save extracted folder even if preparation fails; never force another extraction.
            prefs.edit().putString("game_path",extracted.getAbsolutePath())
                .remove("update_path").remove("update_game").apply();
            File prepared=tools.prepare(extracted,this::update);
            prefs.edit().putString("prepared_path",prepared.getAbsolutePath()).apply(); update("Jogo instalado e preparado. Toque em JOGAR.");
        });
    }
    private String displayName(Uri uri) {
        try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)) {if(c!=null&&c.moveToFirst())return c.getString(0);}catch(Exception ignored){}
        return "Driver importado";
    }
    private void importDriver(Uri uri) {
        String name=displayName(uri);
        task("Importando driver…",()->{
            File drivers=new File(getFilesDir(),"drivers");
            try(BufferedInputStream in=new BufferedInputStream(Objects.requireNonNull(getContentResolver().openInputStream(uri)))) {
                in.mark(4); int a=in.read(),b=in.read();in.reset();
                if(a=='P'&&b=='K') {
                    DriverArchive.Installed driver=DriverArchive.install(drivers,in,Build.VERSION.SDK_INT,file->{
                        JSONObject j=new JSONObject(new String(Files.readAllBytes(file.toPath()),java.nio.charset.StandardCharsets.UTF_8));
                        return new DriverArchive.Metadata(j.getString("name"),j.getString("libraryName"),j.getInt("minApi"));
                    });
                    prefs.edit().putString("driver_path",driver.library.getAbsolutePath()).putString("driver_name",driver.name).apply();
                } else {
                    File raw=new File(drivers,"raw");if(!raw.isDirectory()&&!raw.mkdirs())throw new IOException("Falha ao criar pasta de drivers");
                    File staged=File.createTempFile("driver-",".so",raw);
                    try {
                        try(OutputStream out=new FileOutputStream(staged)){byte[] bytes=new byte[65536];long total=0;int n;while((n=in.read(bytes))!=-1){total+=n;if(total>256L*1024*1024)throw new IOException("Driver grande demais");out.write(bytes,0,n);}}
                        DriverArchive.validateLibrary(staged);
                        Files.write(new File(staged.getPath()+".name").toPath(),name.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        prefs.edit().putString("driver_path",staged.getAbsolutePath()).putString("driver_name",name).apply();
                    }catch(Exception e){Files.deleteIfExists(staged.toPath());throw e;}
                }
            }catch(DriverArchive.Rejected e){throw new IOException(e.reason==DriverArchive.Reason.NEWER_ANDROID?"Este driver exige uma versão mais recente do Android":"Pacote inválido. Use um driver Vulkan Android ARM64 com meta.json e biblioteca .so.",e);}
            update("Driver importado e selecionado.");
        });
    }
    private void selectDriver() {
        List<String> names=new ArrayList<>(),paths=new ArrayList<>();names.add(TlouLanguage.t(this,"Driver do sistema"));paths.add("");
        File root=new File(getFilesDir(),"drivers");File[] dirs=root.listFiles();
        if(dirs!=null)for(File d:dirs)try{
            if(d.getName().equals("raw")){
                File[] raw=d.listFiles((dir,name)->name.endsWith(".so"));if(raw!=null)for(File f:raw){File n=new File(f.getPath()+".name");names.add(n.isFile()?new String(Files.readAllBytes(n.toPath()),java.nio.charset.StandardCharsets.UTF_8):f.getName());paths.add(f.getAbsolutePath());}
            }else if(!d.getName().startsWith(".")){DriverArchive.Installed imported=DriverArchive.read(root,d.getName(),Build.VERSION.SDK_INT);names.add(imported.name);paths.add(imported.library.getAbsolutePath());}
        }catch(Exception ignored){}
        String current=prefs.getString("driver_path","");int checked=Math.max(0,paths.indexOf(current));
        TlouDialogs.show(this,new AlertDialog.Builder(this).setTitle(TlouLanguage.t(this,"Driver Vulkan")).setSingleChoiceItems(names.toArray(new String[0]),checked,(dialog,index)->{
            prefs.edit().putString("driver_path",paths.get(index)).putString("driver_name",names.get(index)).apply();refresh();dialog.dismiss();
        }).setNegativeButton(TlouLanguage.t(this,"Cancelar"),null));
    }
    private File local(Uri uri,boolean tree) throws Exception {
        String raw=null;
        if("com.android.externalstorage.documents".equals(uri.getAuthority())){
            String id=tree?DocumentsContract.getTreeDocumentId(uri):DocumentsContract.getDocumentId(uri);int colon=id.indexOf(':');if(colon<1)throw new IOException("Volume inválido");
            String volume=id.substring(0,colon);if(!volume.matches("[A-Za-z0-9_-]+"))throw new IOException("Volume inválido");
            File root=volume.equalsIgnoreCase("primary")?Environment.getExternalStorageDirectory():new File("/storage",volume);
            File result=new File(root,id.substring(colon+1)).getCanonicalFile();if(!result.toPath().startsWith(root.getCanonicalFile().toPath()))throw new IOException("Pasta inválida");return result;
        }
        if(!tree){
            try{String id=DocumentsContract.getDocumentId(uri);if(id.startsWith("raw:"))raw=id.substring(4);}catch(Exception ignored){}
            if(raw==null)try(Cursor c=getContentResolver().query(uri,new String[]{"_data"},null,null,null)){if(c!=null&&c.moveToFirst())raw=c.getString(0);}catch(Exception ignored){}
        }
        if(raw!=null){File f=new File(raw).getCanonicalFile();if(f.toPath().startsWith(new File("/storage").toPath()))return f;}
        throw new IOException("Escolha um arquivo ou pasta local pelo armazenamento interno/USB. Para pastas, você também pode informar o caminho.");
    }
    private void showLog() {
        TlouDialogs.showLogs(this,RunLog.summary(this),this::exportLogs);
    }
    @Override protected void onResume(){super.onResume();refresh();if(afterPermission!=null){Runnable action=afterPermission;afterPermission=null;if(access())action.run();}
        else if(access()&&!prefs.getBoolean("onboarding_seen",false)&&!firstRunDialogShown)showFirstRunSetup();}
    @Override protected void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);
        if(pendingPkg!=null)state.putString("pending_pkg",pendingPkg.toString());
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);if(result!=RESULT_OK||data==null||data.getData()==null){
            if(code==PICK_DEST)pendingPkg=null;
            return;
        }Uri uri=data.getData();
        try{getContentResolver().takePersistableUriPermission(uri,data.getFlags()&(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION));}catch(Exception ignored){}
        try{
            if(code==SAVE_LOGS){task("Exportando logs…",()->{java.io.OutputStream out=getContentResolver().openOutputStream(uri,"w");if(out==null)throw new IOException("Não foi possível abrir o destino");RunLog.export(this,out);update("Logs ZIP salvos.");});}
            else if(code==EXPORT_SAVES){task("Exportando saves…",()->{
                try(OutputStream out=getContentResolver().openOutputStream(uri,"w")){
                    if(out==null)throw new IOException("Não foi possível abrir o destino");
                    SaveArchive.exportZip(saveUser(),out);
                }update("Saves exportados com sucesso.");
            });}
            else if(code==IMPORT_SAVES){task("Importando saves…",()->{
                try(InputStream in=getContentResolver().openInputStream(uri)){
                    if(in==null)throw new IOException("Não foi possível abrir o ZIP");
                    File backup=SaveArchive.importZip(saveUser(),in);
                    RunLog.write(this,"Saves importados; backup anterior: "+(backup==null?"sem saves anteriores":backup.getAbsolutePath()));
                    update(backup==null?"Saves importados com sucesso.":"Saves importados. Os anteriores foram preservados em backup.");
                }
            });}
            else if(code==PICK_GAME)chooseGame(local(uri,true));
            else if(code==PICK_DRIVER)importDriver(uri);
            else if(code==PICK_PKG){pendingPkg=uri;TlouDialogs.show(this,new AlertDialog.Builder(this).setTitle(TlouLanguage.t(this,"Destino do jogo")).setMessage(TlouLanguage.t(this,"Escolha onde criar a pasta CUSA00552. O PKG será extraído diretamente para ela; depois o app prepara o jogo automaticamente.")).setPositiveButton(TlouLanguage.t(this,"Escolher destino"),(d,w)->pickFolder(PICK_DEST)).setNegativeButton(TlouLanguage.t(this,"Cancelar"),(d,w)->pendingPkg=null));}
            else if(code==PICK_DEST&&pendingPkg!=null){Uri pkg=pendingPkg;pendingPkg=null;installPkg(local(pkg,false),local(uri,true));}
            else if(code==PICK_UPDATE_FOLDER){baseForUpdate();applyGameUpdate(local(uri,true));}
            else if(code==PICK_UPDATE_PKG){
                baseForUpdate();
                installGameUpdatePkg(local(uri,false));
            }
        }catch(Exception e){alert("Seleção",e.getMessage());}
    }
    @Override protected void onDestroy(){worker.shutdown();super.onDestroy();}
}
