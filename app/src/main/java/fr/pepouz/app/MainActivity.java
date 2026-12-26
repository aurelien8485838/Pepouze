package fr.pepouz.app;

import android.app.Activity;
import android.app.Dialog;
import android.app.NotificationManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.List;

/** One main screen, one page of settings, and the few pages behind it. Presentation and explicit commands only. */
public final class MainActivity extends Activity {
    private static final String SUPPORT_EMAIL="pepouz.app@gmail.com";
    // The tip link lives on this site: it can change without a new version of the application.
    private static final String SITE="https://www.ledepanneurnumerique.fr/pepouz/";
    private static final SecurityChoiceCommand SECURITY_COMMAND=new SecurityChoiceCommand();
    // Its own command: a failure here says nothing about the two main protections.
    private static final SecurityChoiceCommand REINFORCED_COMMAND=new SecurityChoiceCommand();
    // Life of the face on Home: irregular, and calm again after a minute without a touch.
    private static final long REST_MIN_MS=3000L,REST_SPREAD_MS=5000L,LIVELY_MS=60_000L;

    private final Handler h=new Handler(Looper.getMainLooper());
    private boolean resumed,started,checkingInstall,diagnosticBusy,notificationsAllowed;
    private long fastUntil,appsRequest,installRequest,diagnosticRequest,nextMove,lastTouch;
    private long startRequestedUntil;
    private int displayedAction=R.string.welcome_activate;
    private MainTab selectedTab;
    private Dialog sheet,welcomeDialog;

    // Frame
    private FrameLayout host,footer;
    private final ScrollView[] pages=new ScrollView[MainTab.values().length];
    private VisageLook look,shownLook;
    private android.animation.ValueAnimator ground;
    private int shownGround;
    private float pauseShare;
    private FaceTravel travel;
    // Home
    private FaceView face;
    private TextView status,statusDetail,homeCountLabel,exceptionStatus;
    private AdaptiveCounterView homeAdvertisingCount;
    private Button toggle,install,quietPause,settingsLink,exclusionLink;
    private LinearLayout counterRow,homeBar;
    private long shownCount=Long.MIN_VALUE;
    private String painted="";
    private int shownExclusions=-1;
    // Settings and its pages
    private Switch settingsAds,settingsReinforced,settingsThreats;
    private TextView settingsAdsStatus,settingsReinforcedStatus,settingsThreatsStatus,details,appExclusionStatus;
    private Button versionRow;
    private LinearLayout noticeRows,allowedRows,excludedRows;

    private final Runnable tick=new Runnable(){public void run(){
        if(!resumed)return;
        render();
        // The existing refresh carries the life of the face: no timer of its own, nothing while the page is hidden.
        long now=SystemClock.elapsedRealtime();
        if(selectedTab==MainTab.HOME&&now>=nextMove){
            if(now-lastTouch<LIVELY_MS)face.live((float)Math.random());
            // Asleep, one breath follows the other after a short silence.
            nextMove=now+(look==VisageLook.PAUSED?FaceView.DOZE_MS+800L:REST_MIN_MS)+(long)((look==VisageLook.PAUSED?1500L:REST_SPREAD_MS)*Math.random());
        }
        long wait=UiRefresh.interval(DnsVpn.active,DnsVpn.recovering||DnsVpn.tcpHealth.state()==TcpHealth.State.STARTING||now<fastUntil);
        // The next movement falls at its own moment, not on the beat of the refresh.
        if(selectedTab==MainTab.HOME&&now-lastTouch<LIVELY_MS)wait=Math.min(wait,Math.max(50L,nextMove-now));
        h.postDelayed(this,wait);
    }};
    private void refreshSoon(){fastUntil=SystemClock.elapsedRealtime()+5000;if(resumed){h.removeCallbacks(tick);h.post(tick);}}
    private static void setIfChanged(TextView v,CharSequence value){if(!android.text.TextUtils.equals(v.getText(),value))v.setText(value);}
    private void setIfChanged(TextView v,int resource){setIfChanged(v,getText(resource));}
    private static void show(View view,boolean visible){
        int wanted=visible?View.VISIBLE:View.GONE;if(view.getVisibility()!=wanted)view.setVisibility(wanted);
    }
    private boolean usable(){return resumed&&!isFinishing()&&!isDestroyed();}
    /** Opens one Android settings page, or the settings home when the phone does not offer it. */
    private void openSetting(Intent wanted){
        if(!usable())return;
        try{startActivity(wanted);return;}catch(RuntimeException unavailable){/* general settings below */}
        try{startActivity(new Intent(Settings.ACTION_SETTINGS));}catch(RuntimeException e){toast(R.string.ui_security_settings_unavailable);}
    }
    private void toast(int message){Toast.makeText(this,message,Toast.LENGTH_LONG).show();}
    private int dp(int x){return BrandUi.dp(this,x);}
    private TextView words(CharSequence s,int size){return BrandUi.text(this,s,size,Gravity.START);}
    private void bold(TextView v){v.setTypeface(BrandUi.font(this,true));}
    private TextView paragraph(LinearLayout parent,int resource){
        TextView v=words(getText(resource),18);v.setLineSpacing(0,1.12f);parent.addView(v,spaced(8));return v;
    }
    private TextView note(LinearLayout parent,int resource){
        TextView v=words(getText(resource),16);v.setLineSpacing(0,1.1f);v.setTextColor(getColor(R.color.pepouz_onsurfacevariant));parent.addView(v,spaced(12));return v;
    }
    private TextView warning(LinearLayout parent){
        TextView v=words("",16);v.setTextColor(getColor(R.color.pepouz_error));
        v.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);v.setVisibility(View.GONE);parent.addView(v);return v;
    }
    private LinearLayout.LayoutParams spaced(int above){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(above);return lp;
    }
    private Button row(LinearLayout parent,int label,Runnable action){return BrandUi.button(parent,getString(label),action,R.drawable.ic_pepouz_chevron,false);}
    private Button pill(LinearLayout parent,int label,Runnable action){return BrandUi.button(parent,getString(label),action,0,false);}
    private Button primary(LinearLayout parent,int label,Runnable action){return BrandUi.button(parent,getString(label),action,0,true);}
    private void ask(int title,CharSequence message,View body,int yes,Runnable accept,int no,Runnable refuse){
        if(!usable()||sheet!=null&&sheet.isShowing())return;
        sheet=Sheet.show(this,getText(title),message,body,yes,accept==null?null:()->{if(!isFinishing()&&!isDestroyed())accept.run();},no,refuse==null?null:()->{if(!isFinishing()&&!isDestroyed())refuse.run();});
    }

    // ---- Life cycle
    // Pépouz’ has no options menu. On Android 10, the Menu key would otherwise put an empty, invisible one in front of the page.
    @Override public boolean onCreateOptionsMenu(android.view.Menu menu){return false;}
    @Override public void onCreate(Bundle b){
        // The system owns the starting window. Restore the normal theme before inflating UI.
        setTheme(R.style.AppTheme);super.onCreate(b);
        if(Build.VERSION.SDK_INT>=33)setRecentsScreenshotEnabled(false);
        Notifications.channels(this);forgetOldWording();RefreshJob.schedule(this);Updates.cleanupAsync(this);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.pepouz_background));
        host=new FrameLayout(this);root.addView(host,new LinearLayout.LayoutParams(-1,0,1f));
        footer=new FrameLayout(this);footer.setPadding(BrandUi.side(this),0,BrandUi.side(this),dp(8));footer.setVisibility(View.GONE);root.addView(footer,new LinearLayout.LayoutParams(-1,-2));
        // The main action never scrolls away, even on a small phone with very large text.
        homeBar=new LinearLayout(this);homeBar.setOrientation(LinearLayout.VERTICAL);homeBar.setVisibility(View.GONE);
        homeBar.setPadding(BrandUi.side(this),0,BrandUi.side(this),dp(8));root.addView(homeBar,new LinearLayout.LayoutParams(-1,-2));
        setContentView(root);
        buildHome(page(MainTab.HOME));
        Object retained=getLastNonConfigurationInstance();
        if(retained instanceof ExceptionInput.EditorTransfer)retainedSites=((ExceptionInput.EditorTransfer)retained).take();
        selectTab(MainTab.restore(b==null?null:b.getString("main_tab")));
        if(b==null&&selectedTab==MainTab.HOME&&welcomeSeen()&&UiMotion.possible(this))openFromIcon();
    }
    /** The icon shown by Android becomes the face of the page. Nothing waits for it: the page is already there. */
    private void openFromIcon(){
        FaceTravel opening=new FaceTravel(this,face,()->shownGround);
        if(Build.VERSION.SDK_INT<31){beginOpening(opening,null);return;}
        // The still icon is already in place underneath. If Android never hands its own over, the movement starts alone.
        opening.hold();beginOpening(opening,()->opening.postDelayed(opening::release,UiMotion.HANDOVER_MS));
        getSplashScreen().setOnExitAnimationListener(splash->{
            View icon=splash.getIconView();
            if(icon!=null&&icon.getWidth()!=0){int[] at=new int[2];icon.getLocationInWindow(at);opening.release(at,icon.getWidth());}
            else opening.release();
            splash.remove();
        });
    }
    private void beginOpening(FaceTravel opening,Runnable begun){
        travel=opening;face.away(true);
        ((ViewGroup)findViewById(android.R.id.content)).addView(opening,new ViewGroup.LayoutParams(-1,-1));
        final int launch=getColor(R.color.pepouz_primary);final android.animation.ArgbEvaluator mix=new android.animation.ArgbEvaluator();
        opening.start(UiMotion.OPEN_MS,t->{int bar=(Integer)mix.evaluate(UiMotion.clamp((t-0.55f)/0.2f),launch,shownGround);paintBars(bar,bar);},begun,()->{
            if(travel==opening)travel=null;
            face.away(false);refreshBars();face.cheer();
        });
    }
    /** Interrupts any movement and puts every view in its final place. */
    private void endTravel(){FaceTravel moving=travel;travel=null;if(moving!=null)moving.finish();}
    /** Status sentences written by an older version are replaced at the next check. */
    private void forgetOldWording(){
        SharedPreferences prefs=getSharedPreferences("bp",0);
        // Also true of "new version ready", once that version is the one running.
        if(prefs.getInt("wording",0)==BuildConfig.VERSION_CODE)return;
        prefs.edit().putInt("wording",BuildConfig.VERSION_CODE).remove("refresh_status").remove("filter_status").remove("apk_status").remove("motion").remove("news").apply();
    }
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putString("main_tab",selectedTab.name());}
    @Override public Object onRetainNonConfigurationInstance(){
        // Unsaved sites stay in memory across a rotation; they are never written to a Bundle.
        return isChangingConfigurations()&&selectedTab==MainTab.SITES&&sitesDirty()?new ExceptionInput.EditorTransfer(sitesSnapshot()):null;
    }
    @Override protected void onStart(){super.onStart();started=true;render();}
    @Override protected void onResume(){super.onResume();resumed=true;
        // The protection was left on but Android ended it: put it back. A recorded failure keeps its "retry" button.
        if((AutoStart.hasPause(this)||getSharedPreferences("bp",0).getString("vpn_error","").isEmpty())&&AutoStart.restore(this))
            startRequestedUntil=SystemClock.elapsedRealtime()+4000;
        NotificationManager notifications=getSystemService(NotificationManager.class);
        boolean allowed=notifications!=null&&notifications.areNotificationsEnabled();
        if(allowed&&!notificationsAllowed)DnsVpn.showNotificationAgain();
        notificationsAllowed=allowed;
        lastTouch=SystemClock.elapsedRealtime();nextMove=lastTouch+REST_MIN_MS;
        refreshSoon();
        // A list still loading when the page was left is discarded: ask for it again, never wait forever.
        if(selectedTab==MainTab.APPS&&appChoices==null||selectedTab==MainTab.EXCEPTIONS)loadApps();
        showWelcome();
    }
    @Override protected void onPause(){keepApps();resumed=false;appsRequest++;installRequest++;diagnosticRequest++;h.removeCallbacks(tick);
        for(ScrollView page:pages)if(page!=null)UiMotion.reset(page);
        stopMotion();super.onPause();}
    @Override public void onUserInteraction(){super.onUserInteraction();lastTouch=SystemClock.elapsedRealtime();}
    @Override protected void onStop(){started=false;super.onStop();}
    @Override protected void onDestroy(){
        if(welcomeDialog!=null)welcomeDialog.dismiss();
        if(sheet!=null)sheet.dismiss();
        super.onDestroy();
    }
    @Override protected void onActivityResult(int request,int code,Intent data){
        super.onActivityResult(request,code,data);
        if(request==10&&code==RESULT_OK&&!isFinishing()&&!isDestroyed()&&!DnsVpn.active&&!DnsVpn.recovering)startVpn();
    }

    // ---- Pages and navigation
    private ScrollView scroll(MainTab tab){return pages[tab.ordinal()];}
    private int titleOf(MainTab tab){
        switch(tab){
            case HOME:return R.string.ui_tab_home;
            case EXCEPTIONS:return R.string.ui_exceptions;
            case SITES:return R.string.ui_domains;
            case APPS:return R.string.ui_apps;
            case ABOUT:return R.string.ui_settings_about_title;
            case SOURCES:return R.string.about_sources;
            case NOTICES:return R.string.about_notices;
            default:return R.string.ui_tab_settings;
        }
    }
    private LinearLayout page(MainTab tab){
        ScrollView scroll=new BrandUi.Page(this,tab==MainTab.HOME);
        LinearLayout content=BrandUi.content(scroll);
        scroll.setId(tab==MainTab.HOME?R.id.ui_scroll:tab==MainTab.SETTINGS?R.id.ui_scroll_settings:View.NO_ID);
        if(Build.VERSION.SDK_INT>=28)scroll.setAccessibilityPaneTitle(getText(titleOf(tab)));
        if(tab!=MainTab.HOME){
            MainTab parent=tab.backTarget();
            Button back=BrandUi.button(content,getString(titleOf(parent)),()->selectTab(parent),R.drawable.ic_pepouz_back,false);
            back.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_pepouz_back,0,0,0);back.setCompoundDrawablePadding(dp(4));back.setTextSize(18);
            back.setContentDescription(getString(R.string.ui_back_to,getString(titleOf(parent))));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMarginStart(-dp(8));lp.topMargin=-dp(8);back.setLayoutParams(lp);
            BrandUi.title(content,titleOf(tab));
        }
        scroll.setVisibility(View.GONE);pages[tab.ordinal()]=scroll;
        host.addView(scroll,new FrameLayout.LayoutParams(-1,-1));
        return content;
    }
    /** Pages are built on first access, never during a normal launch. */
    private void ensurePage(MainTab tab){
        if(scroll(tab)!=null)return;
        LinearLayout content=page(tab);
        switch(tab){
            case SETTINGS:buildSettings(content);break;
            case EXCEPTIONS:buildExceptions(content);break;
            case SITES:buildSites(content);break;
            case APPS:buildApps(content);break;
            case ABOUT:buildAbout(content);break;
            case SOURCES:buildSources(content);break;
            case NOTICES:buildNotices(content);break;
            default:break;
        }
    }
    /** These pages show a fresh reading each time; an abandoned draft must not come back. */
    private static boolean fresh(MainTab tab){return tab!=MainTab.HOME&&tab!=MainTab.SETTINGS;}
    private void drop(MainTab tab){
        host.removeView(scroll(tab));pages[tab.ordinal()]=null;
        if(tab==MainTab.SITES){siteLegacy=null;siteError=null;}
        if(tab==MainTab.APPS){appChoices=null;appChosen=null;appRows=null;}
        if(tab==MainTab.NOTICES)noticeRows=null;
        if(tab==MainTab.EXCEPTIONS)allowedRows=excludedRows=null;
        if(tab==MainTab.ABOUT){versionRow=null;details=null;}
    }
    private boolean dirty(){return selectedTab==MainTab.SITES&&sitesDirty();}
    private void selectTab(MainTab next){
        if(next==selectedTab)return;
        if(selectedTab!=null&&dirty()){
            ask(R.string.ui_domain_discard_title,getText(R.string.ui_domain_discard_detail),null,R.string.ui_domain_discard,()->openTab(next),R.string.ui_domain_keep_editing,null);return;
        }
        openTab(next);
    }
    private void openTab(MainTab next){
        MainTab previous=selectedTab;
        endTravel();
        if(previous==MainTab.APPS)keepApps();
        ensurePage(next);
        // Leaving a page invalidates its pending deliveries even if the user later returns.
        if(previous!=null){
            appsRequest++;installRequest++;diagnosticRequest++;
            UiMotion.reset(scroll(previous));face.stop();
            scroll(previous).setVisibility(View.GONE);
            hideKeyboard();
        }
        selectedTab=next;
        if(previous!=null&&previous!=next&&fresh(previous))drop(previous);
        refreshBars();refreshFooter();show(homeBar,next==MainTab.HOME);
        if(started)render();
        scroll(next).setVisibility(View.VISIBLE);
        if(resumed)UiMotion.enterPage(scroll(next));
        if(next==MainTab.APPS||next==MainTab.EXCEPTIONS)loadApps();
    }
    private void hideKeyboard(){
        View focus=getCurrentFocus();if(focus==null)return;
        android.view.inputmethod.InputMethodManager keyboard=getSystemService(android.view.inputmethod.InputMethodManager.class);
        if(keyboard!=null)keyboard.hideSoftInputFromWindow(focus.getWindowToken(),0);
    }
    @Override public void onBackPressed(){
        MainTab target=selectedTab==null?null:selectedTab.backTarget();
        if(target!=null)selectTab(target);else super.onBackPressed();
    }
    /** Home is entirely in the colour of the state; every other page is white, up to the system bars. */
    private void refreshBars(){
        int bar=selectedTab==MainTab.HOME&&shownLook!=null?shownGround:getColor(R.color.pepouz_background);
        systemBars(bar,bar);
    }
    /** Only the very long list of sites, typed by hand, is saved with a button. */
    private void refreshFooter(){
        if(!dirty()){footer.removeAllViews();footer.setVisibility(View.GONE);return;}
        if(footer.getChildCount()!=0)return;
        LinearLayout holder=new LinearLayout(this);holder.setOrientation(LinearLayout.VERTICAL);
        primary(holder,R.string.ui_domain_apply,this::saveSites);
        footer.addView(holder);footer.setVisibility(View.VISIBLE);
    }
    private static boolean light(int color){return android.graphics.Color.luminance(color)>0.3f;}
    private void systemBars(int top,int bottom){
        // During the opening the bars follow the icon, not the page still hidden behind it.
        if(travel==null)paintBars(top,bottom);
    }
    private void paintBars(int top,int bottom){
        Window window=getWindow();window.setStatusBarColor(top);window.setNavigationBarColor(bottom);
        View decor=window.getDecorView();int flags=decor.getSystemUiVisibility(),wanted=flags;
        wanted=light(top)?wanted|View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR:wanted&~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        wanted=light(bottom)?wanted|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:wanted&~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        if(wanted!=flags)decor.setSystemUiVisibility(wanted);
    }
    /** Colour and expression only. Words and actions are decided separately in render(). */
    private void applyLook(){
        boolean changed=shownLook!=null&&shownLook!=look;shownLook=look;
        int target=getColor(look.bg),ink=getColor(look.ink);
        for(TextView v:new TextView[]{status,statusDetail,homeAdvertisingCount,homeCountLabel,exceptionStatus,exclusionLink})v.setTextColor(ink);
        BrandUi.quiet(settingsLink,ink);BrandUi.quiet(exclusionLink,ink);exclusionLink.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(ink));
        face.show(look,resumed&&changed,look==VisageLook.PAUSED?pauseShare:1f);
        if(ground!=null)ground.cancel();
        if(!changed||!resumed||selectedTab!=MainTab.HOME||!UiMotion.allowed(face)){paintGround(target);refreshBars();return;}
        // Finite: the page changes colour once, together with the expression. The new words appear on a ground
        // that already suits them: never dark on dark, never a hard cut.
        ground=android.animation.ValueAnimator.ofArgb(shownGround,target);ground.setDuration(UiMotion.GROUND_MS);
        ground.addListener(new android.animation.AnimatorListenerAdapter(){@Override public void onAnimationEnd(android.animation.Animator done){presence(1f);}});
        if(look==VisageLook.ACTIVE||look==VisageLook.PAUSED)UiMotion.felt(face);
        presence(0f);
        ground.addUpdateListener(a->{presence((a.getAnimatedFraction()-0.4f)/0.6f);paintGround((Integer)a.getAnimatedValue());if(selectedTab==MainTab.HOME)systemBars(shownGround,shownGround);});
        refreshBars();ground.start();
    }
    /** Opacity of everything written on the coloured page; the face keeps its own movement. */
    private void presence(float value){
        float alpha=Math.max(0f,Math.min(1f,value));
        for(View v:new View[]{status,statusDetail,counterRow,exclusionLink,exceptionStatus,install,toggle,quietPause,settingsLink})v.setAlpha(alpha);
    }
    private void paintGround(int color){
        shownGround=color;
        BrandUi.Page home=(BrandUi.Page)scroll(MainTab.HOME);
        home.ground=color;home.setBackgroundColor(color);homeBar.setBackgroundColor(color);
    }
    private void stopMotion(){
        endTravel();
        if(ground!=null){ground.cancel();ground=null;if(shownLook!=null){paintGround(getColor(shownLook.bg));refreshBars();}}
        face.stop();
    }

    // ---- Home
    private void buildHome(LinearLayout l){
        l.setClipChildren(false);l.setPadding(l.getPaddingLeft(),BrandUi.shortScreen(this)?dp(4):l.getPaddingTop(),l.getPaddingRight(),dp(BrandUi.shortScreen(this)?4:8));
        face=new FaceView(this);face.setOnTouchListener((v,e)->{if(e.getActionMasked()==MotionEvent.ACTION_DOWN)face.touched();return false;});
        LinearLayout.LayoutParams faceSize=new LinearLayout.LayoutParams(-1,-2);faceSize.setMargins(-l.getPaddingLeft(),0,-l.getPaddingRight(),dp(4));l.addView(face,faceSize);
        status=words("",44);status.setIncludeFontPadding(false);
        // Large, but never wider than its longest word on a narrow screen or with enlarged text.
        android.content.res.Configuration screen=getResources().getConfiguration();
        status.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,Math.max(24f,Math.min((BrandUi.shortScreen(this)?36f:46f)*screen.fontScale,(Math.min(screen.screenWidthDp,680)-48)/6.4f)));
        BrandUi.heading(status);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);l.addView(status);
        statusDetail=words("",19);l.addView(statusDetail);
        // The figure and its words share one baseline.
        counterRow=new LinearLayout(this);counterRow.setBaselineAligned(true);
        homeAdvertisingCount=new AdaptiveCounterView(this);counterRow.addView(homeAdvertisingCount,new LinearLayout.LayoutParams(-2,-2));
        homeCountLabel=words("",18);homeCountLabel.setPadding(dp(10),0,0,0);
        counterRow.addView(homeCountLabel,new LinearLayout.LayoutParams(0,-2,1f));l.addView(counterRow);
        // "Protected" would be incomplete without this line when an application is left out.
        exclusionLink=row(l,R.string.ui_apps,()->selectTab(MainTab.EXCEPTIONS));exclusionLink.setTextSize(18);exclusionLink.setVisibility(View.GONE);
        exclusionLink.setLayoutParams(new LinearLayout.LayoutParams(-2,-2));exclusionLink.setPadding(0,dp(4),dp(4),dp(4));
        exceptionStatus=words(getText(R.string.ui_exceptions_unapplied),16);bold(exceptionStatus);
        exceptionStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);exceptionStatus.setVisibility(View.GONE);l.addView(exceptionStatus);
        ((HomeColumn)l).fit(face,homeAdvertisingCount,status,statusDetail,homeCountLabel,exclusionLink,exceptionStatus);
        install=primary(homeBar,R.string.ui_install,this::installUpdate);install.setVisibility(View.GONE);
        toggle=primary(homeBar,R.string.welcome_activate,this::primaryAction);
        quietPause=primary(homeBar,R.string.pause_protection,this::choosePause);quietPause.setVisibility(View.GONE);
        for(Button b:new Button[]{install,toggle,quietPause})((LinearLayout.LayoutParams)b.getLayoutParams()).topMargin=dp(8);
        settingsLink=pill(homeBar,R.string.ui_tab_settings,()->selectTab(MainTab.SETTINGS));((LinearLayout.LayoutParams)settingsLink.getLayoutParams()).topMargin=dp(4);
    }
    private boolean protectionActionAvailable(){return usable()&&selectedTab==MainTab.HOME;}
    private void primaryAction(){
        if(!protectionActionAvailable()||displayedAction==0)return;
        if(displayedAction==R.string.ui_install_open_settings){openSetting(new Intent(Settings.ACTION_WIRELESS_SETTINGS));return;}
        Rules.ChoiceView choice=Rules.choiceView(this);
        if(displayedAction==R.string.block_again||displayedAction==R.string.retry&&DnsVpn.active&&!choice.advertisingRequested&&!choice.securityRequested){
            // One press brings back what was switched off, one layer or both.
            blockAgain(!choice.advertisingRequested,!choice.securityRequested);return;
        }
        if(displayedAction==R.string.ui_verify_protection||displayedAction==R.string.retry&&DnsVpn.active){
            if(DnsVpn.active&&DnsVpn.tcpHealth.state()==TcpHealth.State.READY&&!DnsVpn.dnsOutage){
                // A healthy tunnel with incomplete filter coverage needs a filter check, not a reconstruction.
                toast(RefreshJob.retryFilters(this)?R.string.ui_filter_retry_scheduled:R.string.ui_filter_retry_failed);
                refreshSoon();return;
            }
            if(DnsVpn.active&&AutoStart.canResume(this)){
                try{startForegroundService(new Intent(this,DnsVpn.class).setAction(DnsVpn.RELOAD));}
                catch(RuntimeException failure){toast(R.string.ui_vpn_start_failed);}
                refreshSoon();return;
            }
            if(DnsVpn.recovering)return;
        }
        // Never reinterpret a stale retry/activate tap as a request to pause.
        if(displayedAction!=R.string.pause_protection&&(DnsVpn.active||DnsVpn.recovering)){refreshSoon();return;}
        if(displayedAction==R.string.pause_protection&&!DnsVpn.active&&!DnsVpn.recovering){refreshSoon();return;}
        toggleVpn();
    }
    private void toggleVpn(){
        if(!protectionActionAvailable())return;
        if(DnsVpn.active||DnsVpn.recovering)choosePause();
        else{
            Intent permission;
            // A few devices come without Android's VPN dialog, or refuse the question: say so instead of closing.
            try{permission=android.net.VpnService.prepare(this);}catch(RuntimeException unavailable){toast(R.string.ui_vpn_start_failed);return;}
            if(permission==null){startVpn();return;}
            ask(R.string.ui_protection_permission_title,getText(R.string.ui_protection_permission_detail),null,R.string.ui_protection_continue,()->{
                if(!protectionActionAvailable()||DnsVpn.active||DnsVpn.recovering)return;
                try{
                    Intent current=android.net.VpnService.prepare(this);
                    if(current!=null)startActivityForResult(current,10);else startVpn();
                }catch(RuntimeException unavailable){toast(R.string.ui_vpn_start_failed);}
            },R.string.later,null);
        }
        refreshSoon();
    }
    /** One gesture: the chosen duration is the confirmation. */
    private void choosePause(){
        if(!protectionActionAvailable()||!(DnsVpn.active||DnsVpn.recovering))return;
        if(DnsVpn.lockdownNow()){pauseRefused();return;}
        LinearLayout choices=new LinearLayout(this);choices.setOrientation(LinearLayout.VERTICAL);
        choice(choices,R.string.pause_15,()->pauseFor(15));choice(choices,R.string.pause_60,()->pauseFor(60));
        choice(choices,PauseText.sameMorning(java.time.ZonedDateTime.now())?R.string.pause_this_morning:R.string.pause_morning,()->pauseFor(0));
        choice(choices,R.string.ui_stop_durable,this::stopDurably);
        ask(R.string.pause_protection,null,choices,0,null,R.string.cancel,null);
    }
    private void choice(LinearLayout choices,int label,Runnable action){
        Button b=pill(choices,label,()->{if(sheet!=null)sheet.dismiss();action.run();});b.setMinHeight(dp(56));
    }
    /** Android was told to forbid any connection outside this VPN: only the user can lift that. */
    private void pauseRefused(){
        ask(R.string.lockdown_title,getText(R.string.lockdown_detail),null,R.string.ui_install_open_settings,()->openSetting(new Intent(Settings.ACTION_VPN_SETTINGS)),R.string.cancel,null);
    }
    /** Zero means until 8 a.m. */
    private void pauseFor(int minutes){
        if(!protectionActionAvailable()||!(DnsVpn.active||DnsVpn.recovering))return;
        if(DnsVpn.lockdownNow()){pauseRefused();return;}
        if(!(minutes==0?AutoStart.pauseUntilMorning(this):AutoStart.pause(this,minutes))){
            // AutoStart preserves confirmed activation on a failed pause.
            recordError("Choix de protection non enregistré");toast(R.string.ui_boot_choice_failed);
        }else if(!deliverChoice()){
            recordError("Reprise automatique indisponible");toast(R.string.ui_vpn_start_failed);
            // Cancel the pause request when delivery was not confirmed.
            AutoStart.finishPause(this);
        }
        refreshSoon();
    }
    private void stopDurably(){
        if(!protectionActionAvailable()||!(DnsVpn.active||DnsVpn.recovering))return;
        if(DnsVpn.lockdownNow()){pauseRefused();return;}
        boolean saved=AutoStart.remember(this,false);
        DnsVpn.stopNow(this);
        if(saved){getSharedPreferences("bp",0).edit().remove("vpn_error").apply();Notifications.protectionEvent(this,false,true);}
        else{recordError("Choix de protection non enregistré");toast(R.string.ui_boot_choice_failed);}
        refreshSoon();
    }

    private void recordError(String value){getSharedPreferences("bp",0).edit().putString("vpn_error",value).apply();}
    private boolean deliverChoice(){
        try{return startForegroundService(new Intent(this,DnsVpn.class).setAction(DnsVpn.USER_CHOICE))!=null;}
        catch(RuntimeException unavailable){return false;}
    }
    private void startVpn(){
        if(!AutoStart.remember(this,true)){recordError("Choix de protection non enregistré");toast(R.string.ui_boot_choice_failed);return;}
        if(!deliverChoice()){recordError("Démarrage automatique indisponible");toast(R.string.ui_vpn_start_failed);return;}
        startRequestedUntil=SystemClock.elapsedRealtime()+4000;
        Notifications.clearProtectionEvent(this);refreshSoon();maybeAskNotifications();
    }
    private void maybeAskNotifications(){
        SharedPreferences prefs=getSharedPreferences("bp",0);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=PackageManager.PERMISSION_GRANTED&&!prefs.getBoolean("notifications_prompted",false)){
            prefs.edit().putBoolean("notifications_prompted",true).apply();
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},11);
        }
    }

    // ---- Settings
    private void buildSettings(LinearLayout page){
        group(page,R.string.ui_group_block,12);
        settingsAds=protectionSwitch(page,R.string.experimental_advertising_heading,settingsAdsStatus=words("",16),on->requestLayer(SecurityChoiceCommand.Layer.ADVERTISING,on));
        settingsReinforced=protectionSwitch(page,R.string.reinforced_title,settingsReinforcedStatus=words("",16),this::chooseReinforced);
        settingsThreats=protectionSwitch(page,R.string.ui_security_status,settingsThreatsStatus=words("",16),on->requestLayer(SecurityChoiceCommand.Layer.SECURITY,on));
        ((LinearLayout.LayoutParams)row(page,R.string.ui_exceptions,()->selectTab(MainTab.EXCEPTIONS)).getLayoutParams()).topMargin=dp(20);
        row(page,R.string.problem_title,this::askProblem);
        row(page,R.string.ui_settings_about_title,()->selectTab(MainTab.ABOUT));
        if(BuildConfig.DEBUG)row(page,R.string.ui_test_center,this::openTests);
    }
    private void group(LinearLayout page,int title,int above){
        TextView v=words(getText(title),20);bold(v);v.setPadding(0,0,0,0);
        if(Build.VERSION.SDK_INT>=28)v.setAccessibilityHeading(true);page.addView(v,spaced(above));
    }
    /** The switch shows the saved choice; a line under its name appears only when the observed state differs from it. */
    private Switch protectionSwitch(LinearLayout parent,int title,TextView state,java.util.function.Consumer<Boolean> request){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(0,dp(2),0,dp(2));
        LinearLayout words=new LinearLayout(this);words.setOrientation(LinearLayout.VERTICAL);
        TextView name=words(getText(title),20);BrandUi.fit(name,20,BrandUi.column(this)-dp(76));name.setPadding(0,0,0,0);words.addView(name);
        state.setPadding(0,0,dp(12),0);state.setTextColor(getColor(R.color.pepouz_onsurfacevariant));words.addView(state);
        row.addView(words,new LinearLayout.LayoutParams(0,-2,1f));
        Switch control=new Switch(this);control.setContentDescription(getString(title));control.setSaveEnabled(false);
        control.setMinimumHeight(dp(56));control.setMinimumWidth(dp(64));BrandUi.paint(control);
        control.setGravity(Gravity.CENTER_VERTICAL|Gravity.END);
        control.setOnClickListener(v->request.accept(control.isChecked()));
        row.addView(control,new LinearLayout.LayoutParams(-2,-2));parent.addView(row,new LinearLayout.LayoutParams(-1,-2));
        return control;
    }
    private void requestLayer(SecurityChoiceCommand.Layer layer,boolean enabled){
        if(!usable()||selectedTab!=MainTab.SETTINGS)return;
        submitLayer(layer,enabled);refreshSoon();
    }
    private void submitLayer(SecurityChoiceCommand.Layer layer,boolean enabled){
        Context app=getApplicationContext();
        if(layer==SecurityChoiceCommand.Layer.SECURITY)SECURITY_COMMAND.submit(layer,enabled,value->Rules.setSecurityRequested(app,value),task->new Thread(task,"bp-security-choice").start());
        else SECURITY_COMMAND.submit(layer,enabled,value->Rules.setAdvertisingRequested(app,value),task->new Thread(task,"bp-advertising-choice").start());
    }
    private void blockAgain(boolean advertising,boolean security){
        if(advertising&&security){
            Context app=getApplicationContext();
            SECURITY_COMMAND.submit(SecurityChoiceCommand.Layer.SECURITY,true,value->{Rules.setSecurityRequested(app,value);Rules.setAdvertisingRequested(app,value);},task->new Thread(task,"bp-both-choices").start());
        }else if(advertising||security)submitLayer(advertising?SecurityChoiceCommand.Layer.ADVERTISING:SecurityChoiceCommand.Layer.SECURITY,true);
        refreshSoon();
    }
    /** Turning it on can take something away from a site: the consequence is said first. Turning it off is immediate. */
    private void chooseReinforced(boolean on){
        if(!usable()||selectedTab!=MainTab.SETTINGS)return;
        if(!on){requestReinforced(false);return;}
        settingsReinforced.setChecked(false);
        ask(R.string.reinforced_ask,getText(R.string.reinforced_detail),null,R.string.reinforced_enable,()->requestReinforced(true),R.string.cancel,null);
    }
    private void requestReinforced(boolean enabled){
        if(!usable()||selectedTab!=MainTab.SETTINGS)return;
        Context app=getApplicationContext();
        REINFORCED_COMMAND.submit(SecurityChoiceCommand.Layer.ADVERTISING,enabled,value->Rules.setReinforcedRequested(app,value),task->new Thread(task,"bp-reinforced-choice").start());
        refreshSoon();
    }
    /** Without the advertising filter this choice has no effect: it is shown off and kept for later. */
    private void renderReinforced(boolean advertising){
        SecurityChoiceCommand.Snapshot command=REINFORCED_COMMAND.snapshot();
        boolean idle=command.busy==null,on=advertising&&Rules.reinforcedRequested(this);
        settingsReinforced.setEnabled(idle&&advertising);
        if(idle&&settingsReinforced.isChecked()!=on)settingsReinforced.setChecked(on);
        setIfChanged(settingsReinforcedStatus,!idle?R.string.experimental_security_pending:command.advertisingFailed?R.string.experimental_security_failed:
                R.string.reinforced_note);
    }
    /** Zero: all is as the switch says, nothing to add. */
    private void say(TextView line,int message){if(message!=0)setIfChanged(line,message);show(line,message!=0);}
    private void renderSettingsChoices(Rules.ChoiceView view,int advertisingMessage,int securityMessage){
        SecurityChoiceCommand.Snapshot command=SECURITY_COMMAND.reconcile(SECURITY_COMMAND.snapshot(),view.available(),
                view.securityRequested,view.securityConfigured(),view.advertisingRequested,view.actual.advertisingEnabled,view.completedPublication);
        boolean idle=command.busy==null;
        settingsAds.setEnabled(idle);settingsThreats.setEnabled(idle);
        if(idle){
            if(settingsAds.isChecked()!=view.advertisingRequested)settingsAds.setChecked(view.advertisingRequested);
            if(settingsThreats.isChecked()!=view.securityRequested)settingsThreats.setChecked(view.securityRequested);
        }
        say(settingsAdsStatus,command.busy==SecurityChoiceCommand.Layer.ADVERTISING?R.string.experimental_security_pending:
                command.advertisingFailure!=null||idle&&view.advertisingMismatch()?R.string.experimental_security_failed:advertisingMessage);
        say(settingsThreatsStatus,command.busy==SecurityChoiceCommand.Layer.SECURITY?R.string.experimental_security_pending:
                command.securityFailure!=null||idle&&view.securityMismatch()?R.string.experimental_security_failed:securityMessage);
    }

    // ---- Allowed sites: adding or removing one is saved at once
    private static final int SITES_SHOWN=200;
    private ExceptionInput.EditorState retainedSites;
    private String siteSaved;
    private Object siteRevision;
    private EditText siteLegacy;
    private TextView siteError;
    private boolean sitesDirty(){return siteLegacy!=null&&!siteSaved.equals(siteLegacy.getText().toString());}
    private ExceptionInput.EditorState sitesSnapshot(){return new ExceptionInput.EditorState(siteSaved,siteRevision,siteLegacy.getText().toString(),"","",true);}
    private EditText field(LinearLayout parent,int label,LinearLayout.LayoutParams lp){
        EditText e=new EditText(this);e.setTextSize(19);e.setTypeface(BrandUi.font(this,false));e.setTextColor(getColor(R.color.pepouz_onsurface));
        e.setMinHeight(dp(60));e.setMinimumHeight(dp(60));e.setPadding(dp(22),dp(8),dp(22),dp(8));
        android.graphics.drawable.GradientDrawable box=BrandUi.shape(this,R.color.pepouz_surface,30);box.setStroke(dp(2),getColor(R.color.pepouz_onsurface));e.setBackground(box);
        e.setHint(label);e.setContentDescription(getString(label));PrivacyUi.privateInput(e);parent.addView(e,lp);return e;
    }
    /** The sheet stays open on a wrong address: nothing typed is lost. */
    private void askSite(){
        if(!usable()||selectedTab!=MainTab.EXCEPTIONS)return;
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        TextView label=words(getText(R.string.ui_domain_single_label),18);label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);body.addView(label);
        final EditText input=field(body,R.string.ui_domain_single_label,spaced(6));input.setHint(R.string.ui_domain_single_hint);input.setSingleLine(true);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(input.getImeOptions()|android.view.inputmethod.EditorInfo.IME_ACTION_DONE);input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(254)});
        final TextView problem=warning(body);
        input.setOnEditorActionListener((v,action,event)->{addSite(input,problem);return true;});
        primary(body,R.string.ui_domain_allow,()->addSite(input,problem));
        ask(R.string.ui_domains_open,null,body,0,null,R.string.cancel,null);
        Window window=sheet==null?null:sheet.getWindow();
        if(window!=null)window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        input.requestFocus();
    }
    private void addSite(EditText input,TextView problem){
        if(!usable()||selectedTab!=MainTab.EXCEPTIONS||sheet==null||!sheet.isShowing())return;
        // Read again now: the list may have changed while the sheet was open.
        ExceptionInput.Draft draft=new ExceptionInput.Draft(getSharedPreferences("bp",0).getString("exceptions",""));
        ExceptionInput.Draft.Add result=draft.add(input.getText().toString());
        if(result!=ExceptionInput.Draft.Add.OK){
            setIfChanged(problem,result==ExceptionInput.Draft.Add.DUPLICATE?R.string.ui_domain_duplicate:result==ExceptionInput.Draft.Add.TOO_LARGE?R.string.ui_domain_limit:R.string.ui_domain_invalid);
            show(problem,true);input.requestFocus();return;
        }
        ExceptionInput.Result validation=ExceptionInput.validate(draft.raw());
        if(validation!=ExceptionInput.Result.OK){setIfChanged(problem,validation==ExceptionInput.Result.TOO_LARGE?R.string.ui_domain_limit:R.string.ui_domain_invalid);show(problem,true);return;}
        sheet.dismiss();storeSites(draft.raw());listAllowed();
    }
    /** Only for a very long list kept from an old version: it stays editable, as plain text. */
    private void buildSites(LinearLayout page){
        ExceptionInput.EditorState restore=retainedSites;retainedSites=null;
        siteSaved=getSharedPreferences("bp",0).getString("exceptions","");siteRevision=Rules.currentExceptionEdit();
        if(restore!=null&&!restore.matches(siteSaved,siteRevision)){toast(R.string.ui_domain_restore_conflict);restore=null;}
        buildLongList(page,restore);
    }
    private void onEdit(EditText field,Runnable action){
        field.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            // The keyboard may still deliver a word after the page is gone. Seen on Android 8.
            public void onTextChanged(CharSequence s,int start,int before,int count){if(siteError!=null)action.run();}
            public void afterTextChanged(android.text.Editable s){}
        });
    }
    private void siteProblem(int message){if(siteError==null)return;setIfChanged(siteError,message);show(siteError,true);}
    private void buildLongList(LinearLayout page,ExceptionInput.EditorState restore){
        paragraph(page,R.string.ui_domain_help);
        siteLegacy=field(page,R.string.ui_domain_single_label,spaced(12));siteLegacy.setHint(R.string.ui_domain_single_hint);
        siteLegacy.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);siteLegacy.setMaxLines(10);
        siteError=warning(page);
        siteLegacy.setText(restore==null?siteSaved:restore.raw);
        // Reject an oversized edit instead of silently truncating a pasted domain.
        siteLegacy.setFilters(new android.text.InputFilter[]{(source,start,end,dest,dstart,dend)->{
            if(ExceptionInput.acceptsEdit(dest.length(),dend-dstart,end-start))return null;
            siteProblem(R.string.ui_domain_limit);return dest.subSequence(dstart,dend);
        }});
        onEdit(siteLegacy,()->{show(siteError,false);refreshFooter();});
    }
    private void saveSites(){
        if(!usable()||selectedTab!=MainTab.SITES)return;
        String raw=siteLegacy.getText().toString();
        ExceptionInput.Result validation=ExceptionInput.validate(raw);
        if(validation!=ExceptionInput.Result.OK){siteProblem(validation==ExceptionInput.Result.TOO_LARGE?R.string.ui_domain_limit:R.string.ui_domain_invalid);return;}
        if(!Rules.isCurrentExceptionEdit(siteRevision)){toast(R.string.ui_domain_restore_conflict);openTab(MainTab.EXCEPTIONS);return;}
        siteSaved=raw;siteRevision=storeSites(raw);hideKeyboard();refreshFooter();
    }
    private Object storeSites(String raw){
        Context app=getApplicationContext();final Object edit=Rules.saveExceptions(app,raw);refreshSoon();
        try{new Thread(()->{
            boolean success;try{Rules.load(app);success=true;}catch(Exception ignored){success=false;}
            final boolean applied=success;
            runOnUiThread(()->{if(usable()&&Rules.isCurrentExceptionEdit(edit))toast(applied&&!Rules.exceptionsPending()?R.string.ui_exceptions_saved:R.string.ui_exceptions_pending);});
        },"bp-exceptions").start();}catch(RuntimeException e){
            // The saved revision remains pending; never claim it was applied.
            toast(R.string.ui_exceptions_pending);
        }
        return edit;
    }

    // ---- Exceptions: what is let through. A cross removes at once; adding again takes two gestures.
    private void buildExceptions(LinearLayout page){
        group(page,R.string.ui_domains,16);
        // Said only while it is true.
        if(Rules.choiceView(this).securityRequested)((LinearLayout.LayoutParams)note(page,R.string.ui_domains_threats).getLayoutParams()).topMargin=0;
        allowedRows=new LinearLayout(this);allowedRows.setOrientation(LinearLayout.VERTICAL);page.addView(allowedRows,new LinearLayout.LayoutParams(-1,-2));
        group(page,R.string.ui_apps,28);
        appExclusionStatus=warning(page);
        excludedRows=new LinearLayout(this);excludedRows.setOrientation(LinearLayout.VERTICAL);page.addView(excludedRows,new LinearLayout.LayoutParams(-1,-2));
        excludedRows.addView(words(getText(R.string.ui_apps_loading),18));
        listAllowed();
    }
    private void listed(LinearLayout rows,String name,Runnable remove){
        LinearLayout line=new LinearLayout(this);line.setGravity(Gravity.CENTER_VERTICAL);line.setMinimumHeight(dp(56));
        line.addView(words(name,20),new LinearLayout.LayoutParams(0,-2,1f));
        line.addView(cross(name,remove));
        rows.addView(line,new LinearLayout.LayoutParams(-1,-2));
    }
    private ImageButton cross(String name,Runnable action){
        ImageButton remove=new ImageButton(this);remove.setImageResource(R.drawable.ic_pepouz_remove);remove.setContentDescription(getString(R.string.ui_domain_remove_named,name));
        android.util.TypedValue ripple=new android.util.TypedValue();
        if(getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless,ripple,true))remove.setBackgroundResource(ripple.resourceId);
        remove.setOnClickListener(v->action.run());
        remove.setPadding(dp(32),dp(12),0,dp(12));remove.setLayoutParams(new LinearLayout.LayoutParams(dp(48),dp(48)));return remove;
    }
    private void listAllowed(){
        if(allowedRows==null)return;
        allowedRows.removeAllViews();
        final String raw=getSharedPreferences("bp",0).getString("exceptions","");final Object revision=Rules.currentExceptionEdit();
        List<String> sites=ExceptionInput.Draft.listEligible(raw)?new ExceptionInput.Draft(raw).entries:null;
        if(sites==null||sites.size()>SITES_SHOWN){row(allowedRows,R.string.ui_domains_all,()->selectTab(MainTab.SITES));return;}
        for(int i=0;i<sites.size();i++){
            final int at=i;final String domain=sites.get(i);
            listed(allowedRows,domain,()->{
                if(!usable()||selectedTab!=MainTab.EXCEPTIONS)return;
                ExceptionInput.Draft draft=new ExceptionInput.Draft(raw);
                if(!Rules.isCurrentExceptionEdit(revision)||at>=draft.entries.size()||!domain.equals(draft.entries.get(at))){toast(R.string.ui_domain_restore_conflict);listAllowed();return;}
                draft.remove(at);storeSites(draft.raw());listAllowed();
            });
        }
        pill(allowedRows,R.string.ui_domains_open,this::askSite).setMinHeight(dp(56));
    }
    private void listExcluded(AppExclusionList choices){
        if(excludedRows==null)return;
        excludedRows.removeAllViews();
        if(choices==null)excludedRows.addView(words(getText(R.string.ui_apps_failed),18));
        else for(int i=0;i<choices.packages.length;i++){
            final String pkg=choices.packages[i];if(!choices.selected.contains(pkg))continue;
            listed(excludedRows,choices.name(i),()->{
                java.util.Set<String> wanted=new java.util.HashSet<>(choices.selected);wanted.remove(pkg);saveApps(new java.util.HashSet<>(choices.selected),wanted);
            });
        }
        pill(excludedRows,R.string.ui_apps_open,()->selectTab(MainTab.APPS)).setMinHeight(dp(56));
    }

    // ---- Excluded applications
    private static final java.util.concurrent.atomic.AtomicBoolean APP_EXCLUSION_BUSY=new java.util.concurrent.atomic.AtomicBoolean();
    private AppExclusionList appChoices;
    private java.util.Set<String> appChosen;
    private LinearLayout appRows;
    private boolean appsDirty(){return appChoices!=null&&!appChosen.equals(appChoices.selected);}
    private void buildApps(LinearLayout page){
        appExclusionStatus=warning(page);
        appRows=new LinearLayout(this);appRows.setOrientation(LinearLayout.VERTICAL);page.addView(appRows,spaced(8));
        appRows.addView(words(getText(R.string.ui_apps_loading),18));
    }
    private void appsFailed(){if(selectedTab==MainTab.EXCEPTIONS){listExcluded(null);return;}if(appRows==null)return;appRows.removeAllViews();appRows.addView(words(getText(R.string.ui_apps_failed),18));pill(appRows,R.string.retry,this::loadApps);}
    private void loadApps(){
        final long request=++appsRequest;
        Context app=getApplicationContext();
        try{new Thread(()->{
            AppExclusionList result=null;
            try{
                PackageManager pm=app.getPackageManager();
                java.util.Map<String,String> byPackage=new java.util.HashMap<>();
                Intent launcher=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                for(android.content.pm.ResolveInfo a:pm.queryIntentActivities(launcher,0)){
                    if(a.activityInfo==null)continue;
                    String pkg=a.activityInfo.packageName;
                    if(!pkg.equals(app.getPackageName())&&!byPackage.containsKey(pkg))byPackage.put(pkg,AppLabel.safe(a.loadLabel(pm),pkg));
                }
                result=AppExclusionList.build(byPackage,AppExclusions.current(app),app.getPackageName(),app.getString(R.string.ui_apps_not_visible));
            }catch(RuntimeException ignored){}
            final AppExclusionList choices=result;
            runOnUiThread(()->{
                if(isFinishing()||isDestroyed()||request!=appsRequest||selectedTab!=MainTab.APPS&&selectedTab!=MainTab.EXCEPTIONS)return;
                if(choices==null)appsFailed();else if(selectedTab==MainTab.APPS)fillApps(choices);else listExcluded(choices);
            });
        },"bp-app-exceptions").start();}catch(RuntimeException e){appsFailed();}
    }
    private void fillApps(AppExclusionList choices){
        appChoices=choices;appChosen=new java.util.HashSet<>(choices.selected);appRows.removeAllViews();
        // Applications already let through come first; the order stays still while boxes are ticked.
        List<Integer> order=new java.util.ArrayList<>();
        for(int i=0;i<choices.packages.length;i++)if(choices.selected.contains(choices.packages[i]))order.add(i);
        for(int i=0;i<choices.packages.length;i++)if(!choices.selected.contains(choices.packages[i]))order.add(i);
        for(int i:order){
            final String pkg=choices.packages[i];
            CheckBox box=new CheckBox(this);box.setText(choices.name(i));box.setTextSize(20);box.setTypeface(BrandUi.font(this,false));box.setTextColor(getColor(R.color.pepouz_onsurface));
            box.setMinHeight(dp(56));box.setMinimumHeight(dp(56));box.setSaveEnabled(false);box.setChecked(appChosen.contains(pkg));
            // The box sits at the end of the line, under the thumb.
            box.setButtonDrawable(null);box.setCompoundDrawablesRelativeWithIntrinsicBounds(0,0,R.drawable.ic_pepouz_check,0);box.setCompoundDrawablePadding(dp(12));box.setPadding(0,dp(6),0,dp(6));
            box.setOnCheckedChangeListener((v,on)->{if(on)appChosen.add(pkg);else appChosen.remove(pkg);});
            appRows.addView(box,new LinearLayout.LayoutParams(-1,-2));
        }
    }
    /** Saved once, on leaving the page: each change makes the protection restart for a moment. */
    private void keepApps(){
        if(!usable()||selectedTab!=MainTab.APPS||!appsDirty())return;
        if(APP_EXCLUSION_BUSY.get()){toast(R.string.ui_apps_write_failed);return;}
        saveApps(new java.util.HashSet<>(appChoices.selected),new java.util.HashSet<>(appChosen));
    }
    private void saveApps(java.util.Set<String> expected,java.util.Set<String> chosen){
        if(!usable()||selectedTab!=MainTab.APPS&&selectedTab!=MainTab.EXCEPTIONS||!APP_EXCLUSION_BUSY.compareAndSet(false,true))return;
        Context app=getApplicationContext();
        try{new Thread(()->{
            boolean saved=false;
            try{saved=AppExclusions.save(app,expected,chosen);}catch(RuntimeException ignored){}
            final boolean persisted=saved;
            runOnUiThread(()->{
                APP_EXCLUSION_BUSY.set(false);
                boolean reloadFailed=false;
                if(persisted&&(DnsVpn.active||DnsVpn.recovering))try{
                    app.startForegroundService(new Intent(app,DnsVpn.class).setAction(DnsVpn.RELOAD));
                }catch(RuntimeException e){reloadFailed=true;}
                if(isFinishing()||isDestroyed())return;
                toast(!persisted?R.string.ui_apps_write_failed:reloadFailed?R.string.ui_apps_reload_failed:R.string.ui_exceptions_saved);
                if(selectedTab==MainTab.APPS||selectedTab==MainTab.EXCEPTIONS)loadApps();
                refreshSoon();
            });
        },"bp-app-exclusion-save").start();}catch(RuntimeException e){
            APP_EXCLUSION_BUSY.set(false);toast(R.string.ui_apps_write_failed);
        }
    }

    // ---- Help and contact
    /** The problem first, then the page or the setting that solves it. */
    private void askProblem(){
        LinearLayout choices=new LinearLayout(this);choices.setOrientation(LinearLayout.VERTICAL);
        answer(choices,R.string.problem_site,()->selectTab(MainTab.EXCEPTIONS));
        answer(choices,R.string.problem_stops,()->ask(R.string.battery_title,getText(R.string.battery_detail),null,R.string.ui_install_open_settings,
                ()->openSetting(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.fromParts("package",getPackageName(),null))),R.string.cancel,null));
        answer(choices,R.string.problem_other,()->ask(R.string.report_title,getText(R.string.report_detail),null,R.string.report_yes,this::diagnostic,R.string.report_no,()->supportMail("")));
        ask(R.string.problem_title,null,choices,0,null,R.string.cancel,null);
    }
    private void answer(LinearLayout choices,int label,Runnable action){row(choices,label,()->{if(sheet!=null)sheet.dismiss();action.run();});}
    private void openTests(){
        if(!BuildConfig.DEBUG)return;
        if(!usable()||selectedTab!=MainTab.SETTINGS)return;
        startActivity(new Intent(this,TestCenterActivity.class));
    }
    /** Numbers only: no visited site, no address, no network test. Added to a message the user reads first. */
    private void diagnostic(){
        if(!usable()||selectedTab!=MainTab.SETTINGS||diagnosticBusy)return;
        final long request=++diagnosticRequest;diagnosticBusy=true;
        NetworkDiagnostics stats=DnsVpn.diagnostics;
        NetworkDiagnostics.Snapshot snap=stats.hasTunnel()?stats.snapshot():null;
        TcpHealth.State tcp=DnsVpn.tcpHealth.state();String route=DnsVpn.routeObservation();
        try{new Thread(()->{
            long measured;
            try{android.os.Debug.MemoryInfo memory=new android.os.Debug.MemoryInfo();android.os.Debug.getMemoryInfo(memory);measured=Long.parseLong(memory.getMemoryStat("summary.total-pss"));}
            catch(RuntimeException e){measured=-1;}
            final long pss=measured;
            runOnUiThread(()->{
                diagnosticBusy=false;
                if(usable()&&request==diagnosticRequest&&selectedTab==MainTab.SETTINGS)supportMail(report(snap,pss,tcp,route));
            });
        },"bp-diagnostic").start();}catch(RuntimeException e){diagnosticBusy=false;toast(R.string.ui_diagnostic_failed);}
    }
    private String report(NetworkDiagnostics.Snapshot snap,long pss,TcpHealth.State tcp,String route){
        StringBuilder b=new StringBuilder("\n\n— Diagnostic —\n").append(status.getText()).append('\n');
        b.append(snap==null?getString(R.string.ui_diagnostic_no_data):getString(R.string.ui_diagnostic_summary,snap.completed(),snap.blocked(),snap.failed()));
        if(snap!=null){
            String[] names={"UDP IPv4","UDP IPv6","TCP IPv4","TCP IPv6"};
            for(int i=0;i<4;i++){
                long[] r=snap.rows[i];
                b.append('\n').append(names[i]).append(" : ").append(r[0]).append(" / ").append(r[1]).append(" / ").append(r[2]).append(" ; ms ")
                    .append(r[0]==0?"—":Long.toString(snap.mean(i))).append(" / ").append(r[0]==0?"—":Long.toString(r[4])).append(" ; ").append(r[5]).append(" / ").append(r[6]);
            }
            b.append("\nInvalides : ").append(snap.invalidPackets).append('\n').append(snap.details());
        }
        return b.append("\nTCP : ").append(tcp).append("\nRoute : ").append(route).append("\nPSS : ").append(pss<0?"indisponible":Long.toString(pss)).append(" Kio").toString();
    }
    private void supportMail(String attachment){
        if(!usable())return;
        String subject=getString(R.string.support_bug_subject);
        String body=getString(R.string.support_bug_body,BuildConfig.VERSION_NAME,Build.VERSION.RELEASE,Build.MODEL)+attachment;
        Uri uri=Uri.parse("mailto:"+SUPPORT_EMAIL+"?subject="+Uri.encode(subject)+"&body="+Uri.encode(body));
        try{startActivity(new Intent(Intent.ACTION_SENDTO,uri));}
        catch(ActivityNotFoundException|SecurityException failure){
            String draft=SUPPORT_EMAIL+"\n"+subject+"\n\n"+body;
            ask(R.string.support_title,getString(R.string.support_no_mail),null,R.string.support_copy,()->{
                if(PrivacyUi.copySensitive(this,subject,draft))toast(R.string.support_copied);
            },R.string.support_close,null);
        }
    }

    /** Opens the browser; no payment, account or identifier passes through the application. */
    private void openSite(){
        if(!usable())return;
        try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(SITE)).addCategory(Intent.CATEGORY_BROWSABLE));}
        catch(ActivityNotFoundException|SecurityException e){toast(R.string.tip_no_browser);}
    }

    // ---- About
    private void buildAbout(LinearLayout page){
        for(int line:new int[]{R.string.about_history,R.string.about_dns,R.string.about_limits})paragraph(page,line);
        ((LinearLayout.LayoutParams)row(page,R.string.tip_give,this::openSite).getLayoutParams()).topMargin=dp(16);
        row(page,R.string.about_sources,()->selectTab(MainTab.SOURCES));
        // Touching the version looks for a newer one; Pépouz’ also does it by itself.
        versionRow=BrandUi.button(page,getString(R.string.brand_version,BuildConfig.VERSION_NAME),this::updateAction,R.drawable.ic_pepouz_chevron,false);
        versionRow.setCompoundDrawablesRelative(null,null,null,null);versionText="";
        details=words("",16);details.setLineSpacing(0,1.15f);details.setTextColor(getColor(R.color.pepouz_onsurfacevariant));details.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);details.setVisibility(View.GONE);page.addView(details);
        note(page,R.string.about_owner);
    }
    private String versionText="";
    /** One line for the application, then only what needs attention; every recorded problem stays visible. */
    private void renderUpdates(SharedPreferences prefs,Rules.ChoiceView choice,String error,boolean ready){
        long checked=prefs.getLong("apk_checked",0);java.time.ZoneId zone=java.time.ZoneId.systemDefault();
        String line=checkingInstall?getString(R.string.ui_install_checking):UpdateText.line(ready,prefs.getString("refresh_status",""),prefs.getString("apk_status",""),
                checked<=0?null:java.time.Instant.ofEpochMilli(checked).atZone(zone).toLocalDate(),java.time.LocalDate.now(zone));
        if(!line.equals(versionText)){versionText=line;BrandUi.detail(versionRow,getString(R.string.brand_version,BuildConfig.VERSION_NAME),line);}
        SecurityRulePublication.State actual=choice.actual;
        boolean legacy=actual.advertisingProtection==SecurityRulePublication.AdvertisingProtection.LEGACY;
        java.util.LinkedHashSet<String> lines=new java.util.LinkedHashSet<>();
        if(actual.loaded&&choice.advertisingRequested&&!legacy&&actual.advertisingProtection!=SecurityRulePublication.AdvertisingProtection.ACTIVE)
            lines.add(getString(R.string.filters_signed_state));
        // The sentence above already says that Pépouz’ is looking for them.
        if(lines.isEmpty()&&choice.advertisingRequested&&!legacy&&!Rules.maintenanceError(prefs,"signed_advertising_checked").isEmpty()
                ||choice.securityRequested&&Rules.hasConfiguredSecurityFeed()&&!Rules.maintenanceError(prefs,"signed_security_checked").isEmpty())lines.add(getString(R.string.retry_filters));
        // One announcement of a retry is enough.
        boolean announced=!lines.isEmpty();String refresh=prefs.getString("refresh_status","");
        // A retry is announced only when the line above does not already say that the search failed.
        boolean said=UpdateText.RETRY.equals(refresh)&&(announced||UpdateText.FAILED.equals(prefs.getString("apk_status","")));
        if(!said&&!UpdateText.SEARCHING.equals(refresh)&&!UpdateText.DONE.equals(refresh))lines.add(refresh);
        // Scheduling problems are independent of the last authenticated renewal.
        for(String key:new String[]{"filter_schedule_status","security_schedule_status","initial_filter_schedule_status","apk_schedule_status"})lines.add(prefs.getString(key,""));
        if(!error.isEmpty())lines.add(getString(R.string.vpn_error,error));
        lines.remove("");
        show(details,!lines.isEmpty());setIfChanged(details,android.text.TextUtils.join("\n",lines));
    }
    private void updateAction(){
        if(!usable()||selectedTab!=MainTab.ABOUT)return;
        if(Updates.apk(this).exists())installUpdate();else{RefreshJob.manual(this);refreshSoon();}
    }

    // ---- Sources and licences
    /** Long legal text: small, selectable, never balanced line by line. */
    private void legal(LinearLayout page,CharSequence text){
        TextView v=words(text,16);v.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_SIMPLE);v.setLineSpacing(0,1.12f);v.setTextIsSelectable(true);page.addView(v,spaced(8));
    }
    private void buildSources(LinearLayout page){
        legal(page,getText(R.string.about_developer));
        // The number of the signed filters really in use: it grows by itself with every renewal.
        SecurityRulePublication.State filters=Rules.current();
        legal(page,filters.advertisingProtection==SecurityRulePublication.AdvertisingProtection.ACTIVE&&filters.advertisingManifest!=null?
                getString(R.string.lab_version,filters.advertisingManifest.sequence()):getString(R.string.lab_unknown));
        legal(page,getText(R.string.about_sources_intro));legal(page,getText(R.string.about_components));
        row(page,R.string.about_notices,()->selectTab(MainTab.NOTICES));
        legal(page,getText(R.string.about_rights_scope));legal(page,getText(R.string.about_dns_providers));legal(page,getText(R.string.about_source_code));
        try{
            String notice=read(getAssets().open("ADS-ATTRIBUTION.txt"),65536);
            legal(page,getText(R.string.about_adaway_source));legal(page,notice);
        }catch(java.io.FileNotFoundException absent){legal(page,getText(R.string.about_no_adaway_notice));
        }catch(java.io.IOException unavailable){legal(page,getText(R.string.about_notice_unavailable));}
        legal(page,getText(R.string.about_threat_sources));
        legal(page,getText(R.string.about_font));
        try{legal(page,read(getResources().openRawResource(R.raw.gabarito_ofl),65536));}
        catch(java.io.IOException unavailable){legal(page,getText(R.string.about_notice_unavailable));}
    }
    /** Closes the stream; refuses an empty or oversized notice instead of showing part of it. */
    private static String read(java.io.InputStream source,int limit) throws java.io.IOException {
        try(java.io.InputStream in=source){
            java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
            byte[] buffer=new byte[4096];int n;
            while((n=in.read(buffer))!=-1){
                if(bytes.size()+n>limit)throw new java.io.IOException("notice too large");
                bytes.write(buffer,0,n);
            }
            if(bytes.size()==0)throw new java.io.IOException("empty notice");
            return new String(bytes.toByteArray(),java.nio.charset.StandardCharsets.UTF_8);
        }
    }
    private void buildNotices(LinearLayout page){
        noticeRows=new LinearLayout(this);noticeRows.setOrientation(LinearLayout.VERTICAL);page.addView(noticeRows,new LinearLayout.LayoutParams(-1,-2));
        try{showNotice(read(getAssets().open("RUST-NOTICES.txt"),2097152),0);}
        catch(java.io.IOException unavailable){legal(noticeRows,getText(R.string.about_notice_unavailable));}
    }
    // One part at a time avoids laying out the entire inventory at once.
    private static final int NOTICE_PART=12000;
    private static int noticeEnd(String notices,int start){
        int end=Math.min(start+NOTICE_PART,notices.length());
        return end<notices.length()&&Character.isHighSurrogate(notices.charAt(end-1))?end-1:end;
    }
    private void showNotice(String notices,int start){
        if(noticeRows==null)return;
        noticeRows.removeAllViews();
        int next=noticeEnd(notices,start);
        legal(noticeRows,notices.substring(start,next));
        if(next<notices.length())pill(noticeRows,R.string.notice_next,()->turnNotice(notices,next));
        if(start>0)pill(noticeRows,R.string.notice_previous,()->{
            int previous=0;while(noticeEnd(notices,previous)<start)previous=noticeEnd(notices,previous);
            turnNotice(notices,previous);
        });
    }
    private void turnNotice(String notices,int start){
        if(!usable()||selectedTab!=MainTab.NOTICES)return;
        showNotice(notices,start);scroll(MainTab.NOTICES).scrollTo(0,0);
    }

    // ---- First opening
    private boolean welcomeSeen(){return getSharedPreferences("bp",0).getBoolean("welcome_v3_seen",false);}
    private void showWelcome(){
        if(isFinishing()||isDestroyed()||welcomeDialog!=null&&welcomeDialog.isShowing())return;
        if(welcomeSeen())return;
        Dialog dialog=new Dialog(this,R.style.PepouzWelcome);
        ScrollView scroll=new BrandUi.Page(this,true);scroll.setFillViewport(true);scroll.setBackgroundColor(getColor(R.color.visage_active_bg));
        HomeColumn l=new HomeColumn(this);l.setOrientation(LinearLayout.VERTICAL);l.setPadding(dp(24),dp(24),dp(24),dp(20));l.setClipToPadding(false);l.setClipChildren(false);scroll.addView(l,new FrameLayout.LayoutParams(-1,-2));
        FaceView smile=new FaceView(this);smile.show(VisageLook.ACTIVE,false);
        LinearLayout.LayoutParams wide=new LinearLayout.LayoutParams(-1,-2);wide.setMargins(-dp(24),0,-dp(24),dp(8));l.addView(smile,wide);
        TextView title=words(getText(R.string.welcome_title),40);title.setIncludeFontPadding(false);BrandUi.heading(title);BrandUi.fit(title,40,dp(getResources().getConfiguration().screenWidthDp-48));l.addView(title);
        TextView message=paragraph(l,R.string.welcome_message);
        l.addView(new Space(this),new LinearLayout.LayoutParams(1,0,1f));
        Button go=primary(l,R.string.welcome_activate,()->{
            dialog.dismiss();
            getSharedPreferences("bp",0).edit().putBoolean("welcome_v3_seen",true).apply();
            if(usable()&&!DnsVpn.active&&!DnsVpn.recovering){selectTab(MainTab.HOME);toggleVpn();}
        });
        BrandUi.paint(go,getColor(R.color.pepouz_primary),getColor(R.color.pepouz_surface));
        TextView vpn=BrandUi.text(this,getText(R.string.welcome_vpn),15,Gravity.CENTER);l.addView(vpn,spaced(8));l.fit(smile,null,title,message,go,vpn);
        dialog.setOnDismissListener(d->{if(welcomeDialog==dialog)welcomeDialog=null;});
        dialog.setContentView(scroll);
        Window window=dialog.getWindow();
        if(window!=null){
            window.setLayout(-1,-1);window.setStatusBarColor(getColor(R.color.visage_active_bg));window.setNavigationBarColor(getColor(R.color.visage_active_bg));
            window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
        welcomeDialog=dialog;dialog.show();
    }


    // ---- Observed state
    private void render(){
        boolean active=DnsVpn.active,recovering=DnsVpn.recovering,running=active||recovering;
        SharedPreferences prefs=getSharedPreferences("bp",0);
        String error=prefs.getString("vpn_error","");
        Rules.ChoiceView choiceView=Rules.choiceView(this);
        SecurityRulePublication.State actualSecurity=choiceView.actual;
        HomeUiState state=HomeUiState.resolve(active,recovering,DnsVpn.tcpHealth.state(),!error.isEmpty()||DnsVpn.privateDns,DnsVpn.dnsOutage);
        // Android accepted the start but the tunnel is not observed yet: say "starting", never "off", for at most 4 s.
        if(state!=HomeUiState.PAUSED)startRequestedUntil=0;
        else if(SystemClock.elapsedRealtime()<startRequestedUntil&&AutoStart.canResume(this)&&AutoStart.remaining(this)==0)state=HomeUiState.STARTING;
        // A ready tunnel alone is not enough for the positive overall indicator.
        boolean full=state.full();
        boolean settled=choiceView.stable&&!choiceView.securityMismatch()&&!choiceView.advertisingMismatch()
                &&!Rules.securityExceptionsPending()&&!Rules.securityExceptionsWriteFailed();
        boolean remoteSecurity=choiceView.securityRequested&&DnsVpn.protectiveRouteConfigured();
        boolean localSecurity=actualSecurity.protection==SecurityRulePublication.Protection.ACTIVE;
        boolean securityCovered=HomeUiState.securityCoverage(localSecurity,H4Admission.APPROVED_ROUTE,remoteSecurity);
        long pause=!running&&error.isEmpty()?AutoStart.remaining(this):0;
        pauseShare=pause>0?AutoStart.share(this):0f;
        boolean weakened=DnsVpn.threatsWeakened();
        HomeUiState.Coverage coverage=state.coverage(settled,actualSecurity.loaded,actualSecurity.advertisingActive(),securityCovered,weakened);
        look=VisageLook.of(state,coverage);boolean repaint=look!=shownLook;
        if(repaint)applyLook();else if(look==VisageLook.PAUSED)face.show(look,false,pauseShare);
        CharSequence title,description;
        if(pause>0){title=getText(R.string.ui_pause_active);description=PauseText.clock(pause,java.time.ZonedDateTime.now());}
        else switch(state){
            case DNS_OUTAGE_UDP_ONLY:title=getText(R.string.dns_outage_udp_only);description=getText(R.string.dns_outage_udp_detail);break;
            case DNS_OUTAGE:title=getText(R.string.dns_outage);description=getText(R.string.dns_outage_detail);break;
            case DEGRADED:title=getText(R.string.ui_filters_partial);description=getText(R.string.tcp_degraded_detail);break;
            case INCIDENT:title=getText(R.string.error_title);description=getText(DnsVpn.privateDns?R.string.private_dns_detail:R.string.brand_error_detail);break;
            case STARTING:title=getText(R.string.tcp_starting);description=getText(R.string.ui_starting_detail);break;
            case RECONNECTING:title=getText(R.string.protection_reconnecting);description=getText(R.string.brand_reconnecting_detail);break;
            case ACTIVE:
                switch(coverage){
                    case BOTH:title=getText(R.string.ui_filters_active);description="";break;
                    case WEAKENED:title=getText(R.string.ui_filters_partial);description=getText(R.string.ui_weak_threats);break;
                    case PARTIAL:title=getText(R.string.ui_filters_partial);description=getText(actualSecurity.advertisingActive()?R.string.ui_partial_threats:R.string.ui_partial_ads);break;
                    case NONE:title=getText(R.string.error_title);description=getText(R.string.experimental_no_filter_detail);break;
                    default:title=getText(R.string.ui_filters_checking);description=getText(R.string.ui_filters_checking_detail);break;
                }
                break;
            case TRANSITION:title=getText(R.string.ui_filters_checking);description=getText(R.string.ui_filters_checking_detail);break;
            default:title=getText(R.string.protection_inactive);description="";break;
        }
        setIfChanged(status,title);setIfChanged(statusDetail,description);show(statusDetail,description.length()!=0);
        show(exceptionStatus,Rules.exceptionsPending());
        boolean calm=state==HomeUiState.ACTIVE&&coverage==HomeUiState.Coverage.BOTH;
        // A layer the user switched off is a choice, not a failure: it can be put back in one press, and pausing stays possible.
        boolean chosen=coverage==HomeUiState.Coverage.PARTIAL&&(!choiceView.advertisingRequested||!choiceView.securityRequested);
        displayedAction=pause>0?R.string.ui_resume_now:
                DnsVpn.privateDns&&state==HomeUiState.INCIDENT?R.string.ui_install_open_settings:
                state==HomeUiState.STARTING||state==HomeUiState.RECONNECTING?0:
                state==HomeUiState.TRANSITION||full&&coverage==HomeUiState.Coverage.UNCONFIRMED?R.string.ui_verify_protection:
                chosen?R.string.block_again:
                state.warning()||coverage==HomeUiState.Coverage.PARTIAL||coverage==HomeUiState.Coverage.NONE?R.string.retry:
                active?R.string.pause_protection:R.string.welcome_activate;
        // Nothing to press while Android starts or restores the tunnel; the place stays reserved.
        toggle.setVisibility(displayedAction==0?View.INVISIBLE:View.VISIBLE);
        if(displayedAction!=0)setIfChanged(toggle,displayedAction);
        boolean ready=Updates.apk(this).exists();show(install,ready);show(quietPause,chosen);
        // Dark means useful: activate, resume, repair, install. Pausing stays quieter than the protection itself.
        String paint=look+"/"+displayedAction+"/"+checkingInstall;
        if(!paint.equals(painted)){
            painted=paint;int ink=getColor(look.ink),on=look==VisageLook.PAUSED?getColor(look.bg):getColor(R.color.pepouz_surface),soft=getColor(look.ring);
            if(displayedAction==R.string.pause_protection)BrandUi.paint(toggle,soft,ink);else BrandUi.paint(toggle,ink,on);
            BrandUi.paint(quietPause,soft,ink);updateInstallControls();BrandUi.paint(install,ink,on);
        }
        setIfChanged(settingsLink,displayedAction==R.string.ui_install_open_settings?R.string.ui_settings_of_app:R.string.ui_tab_settings);
        if(selectedTab!=MainTab.HOME)face.stop();
        show(counterRow,calm);
        if(calm){
            long[] days=((PepouzApp)getApplication()).advertisingCounter().week();long today=days[days.length-1];
            if(today!=shownCount){shownCount=today;homeAdvertisingCount.show(today);setIfChanged(homeCountLabel,single(today)?R.string.home_count_one:R.string.home_count_many);}
        }
        int left=calm&&DnsVpn.excludedAppsApplied?DnsVpn.appliedAppExclusions.size():0;show(exclusionLink,left>0);
        if(left>0&&left!=shownExclusions){shownExclusions=left;String said=getString(left==1?R.string.home_except_one:R.string.home_except_many,left);exclusionLink.setText(said);exclusionLink.setContentDescription(said);}
        if(selectedTab==MainTab.SETTINGS)renderSettingsChoices(choiceView,
                layer(choiceView.advertisingRequested,running,actualSecurity.loaded,actualSecurity.advertisingActive(),full&&choiceView.stable),
                weakened&&choiceView.securityRequested&&running?R.string.layer_weak_threats:layer(choiceView.securityRequested,running,actualSecurity.loaded,securityCovered,full&&settled));
        if(selectedTab==MainTab.SETTINGS){
            renderReinforced(choiceView.advertisingRequested);
        }
        if((selectedTab==MainTab.APPS||selectedTab==MainTab.EXCEPTIONS)&&appExclusionStatus!=null){
            boolean pending=DnsVpn.active&&!AppExclusions.current(this).equals(DnsVpn.appliedAppExclusions);
            if(pending)setIfChanged(appExclusionStatus,R.string.ui_apps_pending);
            show(appExclusionStatus,pending);
        }
        if(selectedTab==MainTab.ABOUT)renderUpdates(prefs,choiceView,error,ready);
        updateInstallControls();
    }
    /** Zero, nothing to say: the layer is off by choice, the whole protection is paused, or the layer is observed on a settled, running tunnel. */
    private static int layer(boolean requested,boolean running,boolean loaded,boolean covered,boolean settled){
        return !requested||!running?0:!loaded||!settled?R.string.layer_wait:covered?0:R.string.layer_unavailable;
    }
    /** The interface is French on every phone: zero and one are singular, whatever the system language. */
    private static boolean single(long value){return value==0||value==1;}

    // ---- Application update
    private void updateInstallControls(){
        updateInstallControl(install);
    }
    private void updateInstallControl(Button b){
        if(b==null)return;
        if(b.isEnabled()==checkingInstall)b.setEnabled(!checkingInstall);
        setIfChanged(b,checkingInstall?R.string.ui_install_checking:R.string.ui_install);
    }
    private boolean installAllowed(){return usable()&&(selectedTab==MainTab.HOME||selectedTab==MainTab.ABOUT);}
    private void installUpdate(){
        if(checkingInstall||!installAllowed())return;
        checkingInstall=true;updateInstallControls();
        final long request=++installRequest;
        Context app=getApplicationContext();
        try{new Thread(()->{
            Uri verified=null;boolean failed=false;
            // Fail closed; do not hand an unverified APK to Android.
            try{verified=Updates.verifiedUri(app);}catch(RuntimeException e){failed=true;}
            final Uri candidate=verified;final boolean ok=candidate!=null,checkFailed=failed;
            runOnUiThread(()->{
                checkingInstall=false;
                if(isFinishing()||isDestroyed())return;
                updateInstallControls();
                if(request!=installRequest||!installAllowed())return;
                if(checkFailed){toast(R.string.ui_update_check_failed);return;}
                if(!ok){toast(R.string.ui_update_invalid);return;}
                try{
                    if(!getPackageManager().canRequestPackageInstalls()){
                        ask(R.string.ui_install_permission_title,getText(R.string.ui_install_authorize),null,R.string.ui_install_open_settings,()->{
                            if(!installAllowed()||request!=installRequest)return;
                            try{startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));}
                            catch(ActivityNotFoundException|SecurityException e){toast(R.string.ui_install_settings_failed);}
                        },R.string.later,null);
                        return;
                    }
                    // Verified above; Android itself asks for the confirmation.
                    startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(candidate,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                }catch(RuntimeException e){toast(R.string.ui_update_install_failed);}
            });
        },"bp-install-check").start();}catch(RuntimeException e){
            checkingInstall=false;updateInstallControls();
            toast(R.string.ui_update_check_failed);
        }
    }
}
