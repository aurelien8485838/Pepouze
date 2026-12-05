package fr.bloquepub.app;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import android.graphics.Typeface;
import java.text.DateFormat;
import java.util.Date;

public final class MainActivity extends SecurityDiagnosticActivity {
    private TextView status,count,details,statusDetail,sessionScope,securityStatus,exceptionStatus;
    private TextView protectionTitle,protectionDetail,protectionSecurity,protectionException,activityCount,activityScope;
    private Button protectionToggle,settingsInstall;
    private final ScrollView[] pages=new ScrollView[MainTab.values().length];
    private final Button[] tabs=new Button[MainTab.values().length];
    private MainTab selectedTab;
    private AlertDialog exceptionEditor,exceptionConfirmation;
    private java.util.function.Supplier<ExceptionInput.EditorState> exceptionSnapshot;
    private ExceptionInput.EditorState retainedException;
    @Override public Object onRetainNonConfigurationInstance(){
        return isChangingConfigurations()&&exceptionEditor!=null&&exceptionEditor.isShowing()&&exceptionSnapshot!=null?new ExceptionInput.EditorTransfer(exceptionSnapshot.get()):null;
    }
    @Override protected void onDestroy(){
        if(exceptionConfirmation!=null)exceptionConfirmation.dismiss();
        exceptionConfirmation=null;
        if(exceptionEditor!=null)exceptionEditor.dismiss();
        exceptionEditor=null;exceptionSnapshot=null;retainedException=null;
        super.onDestroy();
    }
    private void trackExceptionEditor(AlertDialog dialog,java.util.function.Supplier<ExceptionInput.EditorState> snapshot){
        exceptionEditor=dialog;exceptionSnapshot=snapshot;
        dialog.setOnDismissListener(d->{if(exceptionEditor==dialog){exceptionEditor=null;exceptionSnapshot=null;}});
    }
    private void showExceptionConfirmation(AlertDialog.Builder builder){
        if(exceptionConfirmation!=null&&exceptionConfirmation.isShowing())return;
        AlertDialog confirmation=builder.create();exceptionConfirmation=confirmation;
        confirmation.setOnDismissListener(d->{if(exceptionConfirmation==confirmation)exceptionConfirmation=null;});
        confirmation.show();
    }
    private BrandUi.Card hero,protectionCard;private BrandUi.Section settings,vpnDetails;private int heroBackground=-1,heroText=-1;private long lastBlocked=Long.MIN_VALUE;private String lastRefreshStatus,lastFilterStatus,lastApkStatus,lastError;private ImageView logo,mascot,protectionMascot;private Button toggle,install,diagnosticButton,appsButton;private final Handler h=new Handler(Looper.getMainLooper());private boolean resumed, checkingInstall;private long fastUntil,appsRequest,installRequest,diagnosticRequest;private long lastFilterTime=Long.MIN_VALUE;private String filterLabel;
    private final Runnable tick=new Runnable(){public void run(){if(!resumed)return;render();h.postDelayed(this,UiRefresh.interval(DnsVpn.active,DnsVpn.recovering||DnsVpn.tcpHealth.state()==TcpHealth.State.STARTING||SystemClock.elapsedRealtime()<fastUntil));}};
    private void refreshSoon(){fastUntil=SystemClock.elapsedRealtime()+5000;if(resumed){h.removeCallbacks(tick);h.post(tick);}}
    private static void setIfChanged(TextView v,CharSequence value){if(!android.text.TextUtils.equals(v.getText(),value))v.setText(value);}
    private void setIfChanged(TextView v,int resource){setIfChanged(v,getText(resource));}
    private int dp(int x){return BrandUi.dp(this,x);}
    private TextView text(String s,int size){return BrandUi.text(this,s,size,Gravity.CENTER);}
    private void bold(TextView v){v.setTypeface(v.getTypeface(),Typeface.BOLD);}
    private void stateHeading(TextView v){bold(v);if(Build.VERSION.SDK_INT>=28)v.setAccessibilityHeading(true);}
    private Button button(LinearLayout l,String s,Runnable r){return button(l,s,r,0,false);}
    private Button button(LinearLayout l,String s,Runnable r,int icon,boolean primary){
        return BrandUi.button(l,s,r,icon,primary);
    }
    @Override public void onCreate(Bundle b){
        // The system owns the starting window. Restore the normal theme before inflating UI.
        setTheme(R.style.AppTheme);super.onCreate(b);if(Build.VERSION.SDK_INT>=33)setRecentsScreenshotEnabled(false);Notifications.channels(this);RefreshJob.schedule(this);Context app=getApplicationContext();new Thread(()->Updates.cleanup(app)).start();
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.pepouze_background));
        FrameLayout host=new FrameLayout(this);root.addView(host,new LinearLayout.LayoutParams(-1,0,1f));
        LinearLayout l=page(host,MainTab.HOME,R.id.ui_scroll);
        LinearLayout protection=page(host,MainTab.PROTECTION,R.id.ui_scroll_protection);
        LinearLayout activity=page(host,MainTab.ACTIVITY,R.id.ui_scroll_activity);
        LinearLayout preferences=page(host,MainTab.SETTINGS,R.id.ui_scroll_settings);
        setContentView(root);
        logo=new ImageView(this);logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setContentDescription(getString(R.string.app_name));
        LinearLayout.LayoutParams logoParams=new LinearLayout.LayoutParams(-1,dp(44));logoParams.bottomMargin=dp(4);l.addView(logo,logoParams);
        TextView slogan=text(getString(R.string.brand_slogan),16);slogan.setTextColor(getColor(R.color.pepouze_onsurfacevariant));l.addView(slogan);
        hero=BrandUi.card(l,R.color.pepouze_surface);
        mascot=new ImageView(this);mascot.setScaleType(ImageView.ScaleType.FIT_CENTER);mascot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(dp(64),dp(64));mp.gravity=Gravity.CENTER_HORIZONTAL;hero.addView(mascot,mp);
        status=text("",24);stateHeading(status);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);status.setTextColor(getColor(R.color.pepouze_onsurface));hero.addView(status);
        statusDetail=text("",16);statusDetail.setTextColor(getColor(R.color.pepouze_onsurface));hero.addView(statusDetail);
        toggle=button(hero,getString(R.string.enable_protection),this::toggleVpn,0,true);
        exceptionStatus=text(getString(R.string.ui_exceptions_unapplied),14);exceptionStatus.setTextColor(getColor(R.color.pepouze_error));
        exceptionStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);exceptionStatus.setGravity(Gravity.START);exceptionStatus.setVisibility(View.GONE);l.addView(exceptionStatus);
        // A pending update must stay discoverable without opening the optional settings.
        install=button(l,getString(R.string.ui_install),this::installUpdate,0,false);
        install.setVisibility(View.GONE);
        BrandUi.heading(l,R.string.ui_home_shortcuts);
        BrandUi.shortcuts(l,
                new int[]{R.string.ui_home_security,R.string.ui_domains,R.string.ui_diagnostic,R.string.ui_test_center},
                new int[]{R.drawable.ic_pepouze_shield,R.drawable.ic_pepouze_filter,R.drawable.ic_pepouze_activity,R.drawable.ic_pepouze_tests},
                new Runnable[]{()->homeAction(MainTab.PROTECTION,this::deviceSecurity),
                        ()->homeAction(MainTab.PROTECTION,this::exceptions),
                        ()->homeAction(MainTab.ACTIVITY,this::diagnostic),
                        ()->homeAction(MainTab.ACTIVITY,this::openTests)});
        LinearLayout securityCard=BrandUi.card(l,R.color.pepouze_surface);
        TextView securityHeading=text(getString(R.string.ui_security_status),16);stateHeading(securityHeading);securityCard.addView(securityHeading);
        securityStatus=text("",14);securityStatus.setTextColor(getColor(R.color.pepouze_onsurface));
        securityStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);securityCard.addView(securityStatus);
        BrandUi.heading(l,R.string.ui_activity);
        LinearLayout stats=BrandUi.card(l,R.color.pepouze_surface);
        TextView countLabel=text(getString(R.string.ui_blocked_label),16);stats.addView(countLabel);
        count=text("",32);bold(count);stats.addView(count);
        sessionScope=text("",14);sessionScope.setTextColor(getColor(R.color.pepouze_onsurfacevariant));stats.addView(sessionScope);
        TextView historyNotice=text(getString(R.string.ui_home_no_history),14);
        historyNotice.setTextColor(getColor(R.color.pepouze_onsurfacevariant));stats.addView(historyNotice);
        l.addView(text(getString(R.string.ui_short_limits),14));
        l.addView(text(getString(R.string.brand_version,BuildConfig.VERSION_NAME),12));

        BrandUi.heading(protection,R.string.ui_tab_protection);
        protectionCard=BrandUi.card(protection,R.color.pepouze_surface);
        protectionMascot=new ImageView(this);protectionMascot.setScaleType(ImageView.ScaleType.FIT_CENTER);protectionMascot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams protectionMp=new LinearLayout.LayoutParams(dp(64),dp(64));protectionMp.gravity=Gravity.CENTER_HORIZONTAL;protectionCard.addView(protectionMascot,protectionMp);
        protectionTitle=text("",20);stateHeading(protectionTitle);protectionTitle.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);protectionCard.addView(protectionTitle);
        protectionDetail=text("",16);protectionCard.addView(protectionDetail);
        protectionToggle=button(protectionCard,getString(R.string.enable_protection),this::toggleVpn,0,true);
        protectionException=text(getString(R.string.ui_exceptions_unapplied),14);protectionException.setTextColor(getColor(R.color.pepouze_error));
        protectionException.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);protectionException.setGravity(Gravity.START);protectionException.setVisibility(View.GONE);protection.addView(protectionException);
        BrandUi.heading(protection,R.string.ui_security_status);
        LinearLayout cyberCard=BrandUi.card(protection,R.color.pepouze_surface);
        protectionSecurity=text("",16);protectionSecurity.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);protectionSecurity.setGravity(Gravity.START);cyberCard.addView(protectionSecurity);
        protectionHelp(cyberCard,R.string.ui_protection_cyber_help);
        BrandUi.heading(protection,R.string.ui_home_security);
        LinearLayout deviceCard=BrandUi.card(protection,R.color.pepouze_surface);
        protectionHelp(deviceCard,R.string.ui_protection_device_help);
        button(deviceCard,getString(R.string.ui_device_security),this::deviceSecurity,R.drawable.ic_pepouze_shield,false);
        BrandUi.heading(protection,R.string.ui_filter_settings);
        LinearLayout exclusionsCard=BrandUi.card(protection,R.color.pepouze_surface);
        protectionHelp(exclusionsCard,R.string.ui_protection_domains_help);
        button(exclusionsCard,getString(R.string.ui_domains),this::exceptions,R.drawable.ic_pepouze_filter,false);
        protectionHelp(exclusionsCard,R.string.ui_protection_apps_help);
        appsButton=button(exclusionsCard,getString(R.string.ui_apps),this::appExceptions,R.drawable.ic_pepouze_apps,false);
        vpnDetails=new BrandUi.Section(protection,R.string.ui_android_vpn,R.drawable.ic_pepouze_settings);
        protectionHelp(vpnDetails.body,R.string.brand_limits);
        button(vpnDetails.body,getString(R.string.ui_android_vpn),this::openVpnSettings,R.drawable.ic_pepouze_settings,false);

        BrandUi.heading(activity,R.string.ui_tab_activity);
        LinearLayout activityStats=BrandUi.card(activity,R.color.pepouze_surface);
        activityStats.addView(text(getString(R.string.ui_blocked_label),16));
        activityCount=text("",32);bold(activityCount);activityStats.addView(activityCount);
        activityScope=text("",14);activityScope.setTextColor(getColor(R.color.pepouze_onsurfacevariant));activityStats.addView(activityScope);
        protectionHelp(activityStats,R.string.ui_activity_count_help);
        protectionHelp(activityStats,R.string.ui_home_no_history);
        BrandUi.heading(activity,R.string.ui_diagnostics);
        LinearLayout diagnosticCard=BrandUi.card(activity,R.color.pepouze_surface);
        protectionHelp(diagnosticCard,R.string.ui_activity_diagnostic_help);
        diagnosticButton=button(diagnosticCard,getString(R.string.ui_diagnostic),this::diagnostic,R.drawable.ic_pepouze_activity,false);
        LinearLayout testsCard=BrandUi.card(activity,R.color.pepouze_surface);
        protectionHelp(testsCard,R.string.ui_activity_tests_help);
        button(testsCard,getString(R.string.ui_test_center),this::openTests,R.drawable.ic_pepouze_tests,false);

        BrandUi.heading(preferences,R.string.ui_tab_settings);
        BrandUi.heading(preferences,R.string.ui_appearance_title);
        LinearLayout appearanceCard=BrandUi.card(preferences,R.color.pepouze_surface);
        protectionHelp(appearanceCard,R.string.ui_appearance_help);
        AppearanceMode currentAppearance=AppearancePreferences.read(this);
        button(appearanceCard,getString(R.string.ui_appearance_current,getString(appearanceLabel(currentAppearance))),this::chooseAppearance,R.drawable.ic_pepouze_settings,false);
        BrandUi.heading(preferences,R.string.ui_updates);
        LinearLayout updatesCard=BrandUi.card(preferences,R.color.pepouze_surface);
        protectionHelp(updatesCard,R.string.ui_settings_updates_help);
        button(updatesCard,getString(R.string.ui_refresh),()->{RefreshJob.manual(this);refreshSoon();},R.drawable.ic_pepouze_filter,false);
        settingsInstall=button(updatesCard,getString(R.string.ui_install),this::installUpdate,0,false);
        settingsInstall.setVisibility(View.GONE);
        details=text("",14);details.setGravity(Gravity.START);details.setTextColor(getColor(R.color.pepouze_onsurfacevariant));updatesCard.addView(details);
        BrandUi.heading(preferences,R.string.ui_settings_notifications_title);
        LinearLayout notificationCard=BrandUi.card(preferences,R.color.pepouze_surface);
        protectionHelp(notificationCard,R.string.ui_settings_notifications_help);
        button(notificationCard,getString(R.string.ui_notifications),this::openNotificationSettings,R.drawable.ic_pepouze_bell,false);
        BrandUi.heading(preferences,R.string.ui_settings_privacy_title);
        LinearLayout privacyCard=BrandUi.card(preferences,R.color.pepouze_surface);
        protectionHelp(privacyCard,R.string.ui_settings_privacy_help);
        settings=new BrandUi.Section(preferences,R.string.ui_limits,R.drawable.ic_pepouze_settings);
        LinearLayout options=settings.body;
        protectionHelp(options,R.string.brand_limits);
        BrandUi.heading(preferences,R.string.ui_settings_about_title);
        LinearLayout aboutCard=BrandUi.card(preferences,R.color.pepouze_surface);
        TextView version=text(getString(R.string.brand_version,BuildConfig.VERSION_NAME),16);bold(version);version.setGravity(Gravity.START);aboutCard.addView(version);
        protectionHelp(aboutCard,R.string.brand_slogan);
        protectionHelp(aboutCard,R.string.ui_settings_about_help);
        if(b!=null){
            settings.setExpanded(b.getBoolean("settings_open"));
            vpnDetails.setExpanded(b.getBoolean("vpn_details_open"));
        }
        addNavigation(root);
        selectTab(MainTab.restore(b==null?null:b.getString("main_tab")));
        Object retained=getLastNonConfigurationInstance();
        if(retained instanceof ExceptionInput.EditorTransfer)retainedException=((ExceptionInput.EditorTransfer)retained).take();
        if(!getSharedPreferences("bp",0).getBoolean("initial_refresh",false)&&RefreshJob.manual(this)){getSharedPreferences("bp",0).edit().putBoolean("initial_refresh",true).apply();}
    }
    private void homeAction(MainTab destination,Runnable action){
        if(!resumed||selectedTab!=MainTab.HOME||isFinishing()||isDestroyed())return;
        selectTab(destination);
        action.run();
    }
    private void openTests(){
        if(!resumed||selectedTab!=MainTab.ACTIVITY||isFinishing()||isDestroyed())return;
        startActivity(new Intent(this,TestCenterActivity.class));
    }
    private LinearLayout page(FrameLayout host,MainTab tab,int id){
        ScrollView scroll=new ScrollView(this);
        LinearLayout content=BrandUi.content(scroll);scroll.setId(id);
        if(Build.VERSION.SDK_INT>=28){
            int[] titles={R.string.ui_tab_home,R.string.ui_tab_protection,R.string.ui_tab_activity,R.string.ui_tab_settings};
            scroll.setAccessibilityPaneTitle(getText(titles[tab.ordinal()]));
        }
        scroll.setVisibility(View.GONE);pages[tab.ordinal()]=scroll;
        host.addView(scroll,new FrameLayout.LayoutParams(-1,-1));
        return content;
    }
    private void addNavigation(LinearLayout root){
        View separator=new View(this);separator.setBackgroundColor(getColor(R.color.pepouze_outline));
        root.addView(separator,new LinearLayout.LayoutParams(-1,dp(1)));
        LinearLayout nav=new LinearLayout(this);nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(getColor(R.color.pepouze_surface));nav.setPadding(dp(4),dp(4),dp(4),dp(4));
        int[] labels={R.string.ui_tab_home,R.string.ui_tab_protection,R.string.ui_tab_activity,R.string.ui_tab_settings};
        int[] icons={R.drawable.ic_pepouze_home,R.drawable.ic_pepouze_shield,R.drawable.ic_pepouze_activity,R.drawable.ic_pepouze_settings};
        android.content.res.Configuration config=getResources().getConfiguration();
        // Two rows only where height allows; keep all destinations visible on tall narrow screens.
        boolean stacked=config.screenHeightDp>=480&&(config.screenWidthDp<320||(config.screenWidthDp<480&&config.fontScale>=1.3f));
        if(stacked)nav.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row=nav;
        for(MainTab tab:MainTab.values()){
            int i=tab.ordinal();
            if(stacked&&i%2==0){row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);nav.addView(row,new LinearLayout.LayoutParams(-1,-2));}
            tabs[i]=BrandUi.navigationButton(row,labels[i],icons[i],()->selectTab(tab));
        }
        root.addView(nav,new LinearLayout.LayoutParams(-1,-2));
    }
    private void selectTab(MainTab next){
        if(next==selectedTab)return;
        // Tab departure invalidates pending UI delivery even if the user later returns.
        if(selectedTab!=null){
            if(selectedTab==MainTab.PROTECTION){appsRequest++;invalidateSecurityDelivery();}
            if(selectedTab==MainTab.ACTIVITY)diagnosticRequest++;
            if(selectedTab==MainTab.HOME||selectedTab==MainTab.SETTINGS)installRequest++;
            UiMotion.reset(pages[selectedTab.ordinal()]);
            UiMotion.reset(mascot);UiMotion.reset(protectionMascot);
            pages[selectedTab.ordinal()].setVisibility(View.GONE);
            tabs[selectedTab.ordinal()].setSelected(false);
        }
        selectedTab=next;
        pages[next.ordinal()].setVisibility(View.VISIBLE);
        tabs[next.ordinal()].setSelected(true);
        if(resumed)UiMotion.enterPage(pages[next.ordinal()]);
    }
    @Override public void onBackPressed(){
        MainTab target=selectedTab==null?null:selectedTab.backTarget();
        if(target!=null)selectTab(target);else super.onBackPressed();
    }
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putBoolean("settings_open",settings.isExpanded());out.putBoolean("vpn_details_open",vpnDetails.isExpanded());out.putString("main_tab",selectedTab.name());}
    private void protectionHelp(LinearLayout parent,int resource){
        TextView help=text(getString(resource),14);help.setGravity(Gravity.START);
        help.setTextColor(getColor(R.color.pepouze_onsurfacevariant));parent.addView(help);
    }
    private static int appearanceLabel(AppearanceMode mode){
        switch(mode){
            case LIGHT:return R.string.ui_appearance_light;
            case DARK:return R.string.ui_appearance_dark;
            default:return R.string.ui_appearance_system;
        }
    }
    private void chooseAppearance(){
        if(!resumed||selectedTab!=MainTab.SETTINGS||isFinishing()||isDestroyed())return;
        AppearanceMode current=AppearancePreferences.read(this);
        AppearanceMode[] modes={AppearanceMode.SYSTEM,AppearanceMode.LIGHT,AppearanceMode.DARK};
        CharSequence[] labels=new CharSequence[modes.length];
        int selected=0;
        for(int i=0;i<modes.length;i++){
            labels[i]=getText(appearanceLabel(modes[i]));
            if(modes[i]==current)selected=i;
        }
        final int[] choice={selected};
        new AlertDialog.Builder(this).setTitle(R.string.ui_appearance_title)
            .setSingleChoiceItems(labels,selected,(d,w)->choice[0]=w)
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(R.string.ui_appearance_apply,(d,w)->{
                if(!resumed||selectedTab!=MainTab.SETTINGS||isFinishing()||isDestroyed())return;
                AppearanceMode next=modes[choice[0]];
                if(next==AppearancePreferences.read(this))return;
                AppearancePreferences.write(this,next);
                recreate();
            }).show();
    }
    private void openNotificationSettings(){
        try{startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));}
        catch(ActivityNotFoundException|SecurityException e){Toast.makeText(this,R.string.ui_settings_notifications_failed,Toast.LENGTH_LONG).show();}
    }
    private void openVpnSettings(){
        try{startActivity(new Intent(Settings.ACTION_VPN_SETTINGS));}
        catch(ActivityNotFoundException|SecurityException e){Toast.makeText(this,R.string.ui_protection_settings_failed,Toast.LENGTH_LONG).show();}
    }
    private boolean protectionActionAvailable(){
        return resumed&&!isFinishing()&&!isDestroyed()&&(selectedTab==MainTab.HOME||selectedTab==MainTab.PROTECTION);
    }
    private void toggleVpn(){
        if(!protectionActionAvailable())return;
        if(DnsVpn.active||DnsVpn.recovering){
            new AlertDialog.Builder(this).setTitle(R.string.ui_protection_pause_title)
                .setMessage(R.string.ui_protection_pause_detail).setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(R.string.pause_protection,(d,w)->{
                    if(!protectionActionAvailable()||!(DnsVpn.active||DnsVpn.recovering))return;
                    stopService(new Intent(this,DnsVpn.class));refreshSoon();
                }).show();
        }else{
            Intent permission=android.net.VpnService.prepare(this);
            if(permission==null){startVpn();return;}
            new AlertDialog.Builder(this).setTitle(R.string.ui_protection_permission_title)
                .setMessage(R.string.ui_protection_permission_detail).setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(R.string.ui_protection_continue,(d,w)->{
                    if(!protectionActionAvailable()||DnsVpn.active||DnsVpn.recovering)return;
                    Intent current=android.net.VpnService.prepare(this);
                    if(current!=null)startActivityForResult(current,10);else startVpn();
                }).show();
        }
        refreshSoon();
    }
    private void startVpn(){try{startForegroundService(new Intent(this,DnsVpn.class));refreshSoon();}catch(Exception e){Toast.makeText(this,getString(R.string.ui_vpn_start_failed),Toast.LENGTH_LONG).show();return;}maybeAskNotifications();}
    private void maybeAskNotifications(){
        SharedPreferences prefs=getSharedPreferences("bp",0);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=PackageManager.PERMISSION_GRANTED&&!prefs.getBoolean("notifications_prompted",false)){
            prefs.edit().putBoolean("notifications_prompted",true).apply();
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},11);
        }
    }
    @Override protected void onActivityResult(int r,int c,Intent d){super.onActivityResult(r,c,d);if(r==10&&c==RESULT_OK&&!isFinishing()&&!isDestroyed()&&!DnsVpn.active&&!DnsVpn.recovering)startVpn();}
    @Override protected void onStart(){super.onStart();logo.setImageResource(R.drawable.pepouz_brand_logo);render();}
    @Override protected void onResume(){super.onResume();resumed=true;refreshSoon();
        ExceptionInput.EditorState restore=retainedException;retainedException=null;
        if(restore!=null&&selectedTab==MainTab.PROTECTION&&!isFinishing()&&!isDestroyed()){
            String saved=getSharedPreferences("bp",0).getString("exceptions","");
            if(restore.matches(saved,Rules.currentExceptionEdit()))openExceptions(restore);
            else Toast.makeText(this,R.string.ui_domain_restore_conflict,Toast.LENGTH_LONG).show();
        }
    }
    @Override protected void onPause(){resumed=false;appsRequest++;installRequest++;diagnosticRequest++;h.removeCallbacks(tick);
        for(ScrollView page:pages)UiMotion.reset(page);
        UiMotion.reset(mascot);UiMotion.reset(protectionMascot);super.onPause();}
    @Override protected void onStop(){logo.setImageDrawable(null);mascot.setImageDrawable(null);mascot.setTag(null);protectionMascot.setImageDrawable(null);super.onStop();}
    private void render(){
        boolean active=DnsVpn.active,recovering=DnsVpn.recovering;
        android.content.SharedPreferences prefs=getSharedPreferences("bp",0);
        long t=prefs.getLong("filters",0);String error=prefs.getString("vpn_error","");
        TcpHealth.State tcp=DnsVpn.tcpHealth.state();
        HomeUiState state=HomeUiState.resolve(active,recovering,tcp,!error.isEmpty(),DnsVpn.dnsOutage);
        // Mint is reserved for a READY tunnel; labels and mascots also identify each state.
        boolean full=state.full();
        int bg=full?R.color.pepouze_primarycontainer:R.color.pepouze_surface;
        final int fg, mascotId;
        switch(state.tone()){
            case ACTIVE: fg=R.color.pepouze_onprimarycontainer;mascotId=R.drawable.pepouz_active;break;
            case WARNING: fg=R.color.pepouz_status_warning_text;mascotId=R.drawable.pepouz_warning;break;
            case ERROR: fg=R.color.pepouze_error;mascotId=R.drawable.pepouz_error;break;
            case INFO: fg=R.color.pepouze_status_info_ink;mascotId=R.drawable.pepouz_initializing;break;
            case PAUSED: fg=R.color.pepouze_onsurface;mascotId=R.drawable.pepouz_disabled;break;
            default: throw new AssertionError(state);
        }
        if(heroBackground!=bg){hero.setSurfaceColor(bg);protectionCard.setSurfaceColor(bg);heroBackground=bg;}
        if(heroText!=fg){status.setTextColor(getColor(fg));protectionTitle.setTextColor(getColor(fg));int detailColor=getColor(full?R.color.pepouze_onprimarycontainer:R.color.pepouze_onsurface);statusDetail.setTextColor(detailColor);protectionDetail.setTextColor(detailColor);heroText=fg;}
        int title,description;
        switch(state){
            case ACTIVE: title=R.string.protection_active;description=R.string.brand_active_detail;break;
            case DNS_OUTAGE_UDP_ONLY: title=R.string.dns_outage_udp_only;description=R.string.dns_outage_udp_detail;break;
            case DNS_OUTAGE: title=R.string.dns_outage;description=R.string.dns_outage_detail;break;
            case DEGRADED: title=R.string.tcp_degraded;description=R.string.tcp_degraded_detail;break;
            case INCIDENT: title=R.string.error_title;description=R.string.brand_error_detail;break;
            case STARTING: title=R.string.tcp_starting;description=R.string.ui_starting_detail;break;
            case RECONNECTING: title=R.string.protection_reconnecting;description=R.string.brand_reconnecting_detail;break;
            case TRANSITION: title=R.string.ui_transition;description=R.string.ui_transition_detail;break;
            default: title=R.string.protection_inactive;description=R.string.brand_pause_detail;break;
        }
        setIfChanged(status,title);setIfChanged(statusDetail,description);
        setIfChanged(protectionTitle,title);setIfChanged(protectionDetail,description);
        setIfChanged(securityStatus,Rules.current().homeProtectionText(state.full()));
        setIfChanged(protectionSecurity,securityStatus.getText());
        int exceptionVisibility=Rules.exceptionsPending()?View.VISIBLE:View.GONE;
        if(exceptionStatus.getVisibility()!=exceptionVisibility){exceptionStatus.setVisibility(exceptionVisibility);protectionException.setVisibility(exceptionVisibility);}
        if(!Integer.valueOf(mascotId).equals(mascot.getTag())){
            boolean changed=mascot.getTag()!=null;
            UiMotion.reset(mascot);UiMotion.reset(protectionMascot);
            // Swap both images immediately: never keep a smiling emblem during an incident.
            mascot.setImageResource(mascotId);protectionMascot.setImageResource(mascotId);mascot.setTag(mascotId);
            if(resumed&&changed){
                if(selectedTab==MainTab.HOME)UiMotion.statusChanged(mascot);
                else if(selectedTab==MainTab.PROTECTION)UiMotion.statusChanged(protectionMascot);
            }
        }
        setIfChanged(toggle,active||recovering?R.string.pause_protection:state==HomeUiState.INCIDENT?R.string.retry:R.string.enable_protection);
        setIfChanged(protectionToggle,toggle.getText());
        // One process-local diagnostic instance supplies both screens. A missing
        // session is not an observed zero, even after Android restarts the process.
        NetworkDiagnostics activityStats=DnsVpn.diagnostics;
        long blocked=activityStats.blockedForUi();
        if(blocked!=lastBlocked){setIfChanged(count,blocked<0?getString(R.string.ui_count_missing):getString(R.string.ui_count_value,blocked));setIfChanged(activityCount,count.getText());lastBlocked=blocked;}
        setIfChanged(sessionScope,blocked<0?R.string.ui_no_tunnel:active?R.string.ui_current_tunnel:R.string.ui_last_tunnel);
        setIfChanged(activityScope,sessionScope.getText());
        String refresh=prefs.getString("refresh_status",""),filter=prefs.getString("filter_status",""),apkStatus=prefs.getString("apk_status","");
        boolean dateChanged=t!=lastFilterTime;
        if(dateChanged){lastFilterTime=t;filterLabel=t==0?getString(R.string.filters_initial):getString(R.string.filters_date,DateFormat.getDateTimeInstance().format(new Date(t)));}
        if(dateChanged||!java.util.Objects.equals(lastRefreshStatus,refresh)||!java.util.Objects.equals(lastFilterStatus,filter)||!java.util.Objects.equals(lastApkStatus,apkStatus)||!java.util.Objects.equals(lastError,error)){
            java.util.ArrayList<String> lines=new java.util.ArrayList<>();lines.add(filterLabel);
            for(String value:new String[]{refresh,filter,apkStatus})if(!value.isEmpty())lines.add(value);
            lines.add(getString(R.string.auto_updates));
            if(!error.isEmpty())lines.add(getString(R.string.vpn_error,error));
            setIfChanged(details,android.text.TextUtils.join("\n",lines));
            lastRefreshStatus=refresh;lastFilterStatus=filter;lastApkStatus=apkStatus;lastError=error;
        }
        int visibility=Updates.apk(this).exists()?View.VISIBLE:View.GONE;if(install.getVisibility()!=visibility){install.setVisibility(visibility);settingsInstall.setVisibility(visibility);}
        updateInstallControls();
    }
    private void diagnostic(){
        if(!resumed||!diagnosticButton.isEnabled())return;
        if(selectedTab!=MainTab.ACTIVITY)return;
        final long request=++diagnosticRequest;
        NetworkDiagnostics stats=DnsVpn.diagnostics;
        boolean hasTunnel=stats.hasTunnel();boolean currentTunnel=DnsVpn.active;
        NetworkDiagnostics.Snapshot snap=hasTunnel?stats.snapshot():null;
        TcpHealth.State tcp=DnsVpn.tcpHealth.state();diagnosticButton.setEnabled(false);
        setIfChanged(diagnosticButton,R.string.ui_diagnostic_loading);
        try{new Thread(()->{long measured;try{measured=android.os.Debug.getPss();}catch(RuntimeException e){measured=-1;}
            final long pss=measured;runOnUiThread(()->{
                if(isFinishing()||isDestroyed())return;
                diagnosticButton.setEnabled(true);setIfChanged(diagnosticButton,R.string.ui_diagnostic);
                if(resumed&&request==diagnosticRequest&&selectedTab==MainTab.ACTIVITY)showDiagnostic(snap,pss,tcp,currentTunnel);
            });},"bp-diagnostic").start();}catch(RuntimeException e){
            diagnosticButton.setEnabled(true);setIfChanged(diagnosticButton,R.string.ui_diagnostic);
            Toast.makeText(this,R.string.ui_diagnostic_failed,Toast.LENGTH_LONG).show();
        }
    }
    private void showDiagnostic(NetworkDiagnostics.Snapshot snap,long pss,TcpHealth.State tcp,boolean currentTunnel){
        int scope=snap==null?R.string.ui_no_tunnel:currentTunnel?R.string.ui_current_tunnel:R.string.ui_last_tunnel;
        String summary=getString(scope)+"\n"+(snap==null?getString(R.string.ui_diagnostic_no_data):
            getString(R.string.ui_diagnostic_summary,snap.completed(),snap.blocked(),snap.failed()));
        StringBuilder b=new StringBuilder(getString(R.string.brand_version,BuildConfig.VERSION_NAME)).append("\n").append(summary).append("\n");
        StringBuilder technical=new StringBuilder();
        if(snap!=null){
            String[] names={"UDP IPv4","UDP IPv6","TCP IPv4","TCP IPv6"};
            technical.append("État TCP : ").append(tcp).append("\n");
            for(int i=0;i<4;i++){
                long[] r=snap.rows[i];technical.append("\n").append(names[i]).append(": ");
                technical.append("\nTraitements terminés : ").append(r[0]).append(" | Bloquées : ").append(r[1])
                    .append(" | Échecs de résolution : ").append(r[2]).append("\nLatence de traitement moyenne / max (ms) : ")
                    .append(r[0]==0?"—":Long.toString(snap.mean(i))).append(" / ").append(r[0]==0?"—":Long.toString(r[4]))
                    .append("\nRejets / expiration file : ").append(r[5]).append(" | Événements perdus : ").append(r[6]).append("\n");
            }
            technical.append("\nSessions DNS TCP actives IPv4 / IPv6 : ").append(snap.sessions[0]).append(" / ").append(snap.sessions[1]);
            technical.append("\nPaquets non pris en charge / invalides : ").append(snap.invalidPackets).append("\n").append(snap.details()).append("\n");
        }
        technical.append("PSS processus (Kio) : ").append(pss<0?"indisponible":Long.toString(pss));
        String notice=getString(R.string.ui_diagnostic_privacy);
        String report=b.append("\n").append(technical).append("\n\n").append(notice).toString();
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(20),dp(8),dp(20),dp(8));
        body.addView(BrandUi.text(this,summary,16,Gravity.START));
        protectionHelp(body,R.string.ui_diagnostic_privacy);
        BrandUi.Section detail=new BrandUi.Section(body,R.string.ui_diagnostic_details,0);
        TextView measurements=BrandUi.text(this,technical.toString(),14,Gravity.START);
        measurements.setTextIsSelectable(true);measurements.setSaveEnabled(false);detail.body.addView(measurements);
        ScrollView scroll=new ScrollView(this);scroll.addView(body);
        new AlertDialog.Builder(this).setTitle(R.string.brand_diagnostic_title).setView(scroll).setPositiveButton("Fermer",null)
            .setNeutralButton(R.string.ui_diagnostic_copy,(d,w)->{PrivacyUi.copySensitive(this,getString(R.string.brand_diagnostic_clip),report);}).show();
    }
    private void exceptions(){openExceptions(null);}
    private void openExceptions(ExceptionInput.EditorState restore){
        if(exceptionEditor!=null||!resumed||isFinishing()||isDestroyed())return;
        String saved=getSharedPreferences("bp",0).getString("exceptions","");
        // Historical oversized values must remain editable without allocating a large list.
        if(restore!=null?restore.legacy:!ExceptionInput.Draft.listEligible(saved)){legacyExceptions(restore);return;}
        ExceptionInput.Draft draft=new ExceptionInput.Draft(restore==null?saved:restore.raw);
        Object revision=Rules.currentExceptionEdit();
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(16),dp(8),dp(16),dp(8));
        TextView help=BrandUi.text(this,getString(R.string.ui_domain_list_help),16,Gravity.START);body.addView(help);
        TextView label=BrandUi.text(this,getString(R.string.ui_domain_single_label),16,Gravity.START);body.addView(label);
        EditText input=new EditText(this);input.setId(View.generateViewId());label.setLabelFor(input.getId());input.setMinHeight(dp(48));input.setSingleLine(true);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        PrivacyUi.privateInput(input);input.setHint(R.string.ui_domain_single_hint);
        input.setFilters(new android.text.InputFilter[]{(source,start,end,dest,dstart,dend)->{
            if((long)dest.length()-(dend-dstart)+(end-start)<=254)return null;
            input.setError(getString(R.string.ui_domain_invalid));return dest.subSequence(dstart,dend);
        }});body.addView(input);
        TextView searchLabel=BrandUi.text(this,getString(R.string.ui_domain_search_label),16,Gravity.START);
        EditText search=new EditText(this);search.setId(View.generateViewId());searchLabel.setLabelFor(search.getId());search.setMinHeight(dp(48));search.setSingleLine(true);
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        PrivacyUi.privateInput(search);search.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(254)});
        TextView empty=BrandUi.text(this,getString(R.string.ui_domain_empty),16,Gravity.START);
        ListView list=new ListView(this);list.setNestedScrollingEnabled(true);list.setSaveEnabled(false);list.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);list.setEmptyView(empty);
        java.util.ArrayList<Integer> visibleIndices=new java.util.ArrayList<>();
        ArrayAdapter<String> adapter=new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,new java.util.ArrayList<String>()){
            @Override public View getView(int position,View convertView,android.view.ViewGroup parent){
                TextView row=(TextView)super.getView(position,convertView,parent);row.setMinHeight(dp(48));row.setSingleLine(false);row.setTextColor(getColor(R.color.pepouze_onsurface));
                row.setContentDescription(getString(R.string.ui_domain_remove_named,getItem(position)));return row;
            }
        };
        list.setAdapter(adapter);
        Runnable refreshList=()->{
            visibleIndices.clear();visibleIndices.addAll(draft.matchingIndices(search.getText().toString()));
            adapter.setNotifyOnChange(false);adapter.clear();
            for(int index:visibleIndices)adapter.add(draft.entries.get(index));
            empty.setText(draft.entries.isEmpty()?R.string.ui_domain_empty:R.string.ui_domain_search_empty);
            adapter.notifyDataSetChanged();
        };
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){refreshList.run();}
            public void afterTextChanged(android.text.Editable s){}
        });
        if(restore!=null){input.setText(restore.input);search.setText(restore.search);}
        refreshList.run();
        button(body,getString(R.string.ui_domain_add),()->{
            ExceptionInput.Draft.Add result=draft.add(input.getText().toString());
            if(result!=ExceptionInput.Draft.Add.OK){input.setError(getString(result==ExceptionInput.Draft.Add.DUPLICATE?R.string.ui_domain_duplicate:result==ExceptionInput.Draft.Add.TOO_LARGE?R.string.ui_domain_limit:R.string.ui_domain_invalid));input.requestFocus();return;}
            input.setText("");input.setError(null);search.setText("");refreshList.run();
        });
        body.addView(searchLabel);body.addView(search);body.addView(empty);
        body.addView(list,new LinearLayout.LayoutParams(-1,dp(200)));
        list.setOnItemClickListener((parent,row,position,id)->{
            int draftIndex=visibleIndices.get(position);String domain=draft.entries.get(draftIndex);
            showExceptionConfirmation(new AlertDialog.Builder(this).setTitle(R.string.ui_domain_remove_title).setMessage(getString(R.string.ui_domain_remove_detail,domain))
                .setNegativeButton(android.R.string.cancel,null).setPositiveButton(R.string.ui_domain_remove,(d,w)->{if(exceptionEditor!=null&&exceptionEditor.isShowing()&&!isFinishing()&&!isDestroyed()&&draftIndex<draft.entries.size()&&domain.equals(draft.entries.get(draftIndex))){draft.remove(draftIndex);refreshList.run();}}));
        });
        ScrollView scroll=new ScrollView(this);scroll.addView(body);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(R.string.ui_domains).setView(scroll).setNegativeButton(android.R.string.cancel,null).setPositiveButton(R.string.ui_domain_apply,null).create();
        dialog.show();trackExceptionEditor(dialog,()->new ExceptionInput.EditorState(saved,revision,draft.raw(),input.getText().toString(),search.getText().toString(),false));guardExceptionDismiss(dialog,()->!draft.raw().equals(saved)||input.getText().length()!=0);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(input.getText().length()!=0){input.setError(getString(R.string.ui_domain_finish_input));input.requestFocus();return;}
            String raw=draft.raw();ExceptionInput.Result validation=ExceptionInput.validate(raw);
            if(validation!=ExceptionInput.Result.OK){input.setError(getString(validation==ExceptionInput.Result.TOO_LARGE?R.string.ui_domain_limit:R.string.ui_domain_invalid));input.requestFocus();return;}
            if(!Rules.isCurrentExceptionEdit(revision)){Toast.makeText(this,R.string.ui_domain_restore_conflict,Toast.LENGTH_LONG).show();dialog.dismiss();return;}
            if(!raw.equals(saved)||Rules.exceptionsPending())applyExceptions(dialog,raw);else dialog.dismiss();
        });
    }
    private void legacyExceptions(ExceptionInput.EditorState restore){
        LinearLayout fields=new LinearLayout(this);fields.setOrientation(LinearLayout.VERTICAL);fields.setPadding(dp(24),dp(8),dp(24),dp(8));
        TextView label=new TextView(this);label.setText(R.string.ui_domain_help);label.setTextSize(16);fields.addView(label);
        EditText e=new EditText(this);e.setId(View.generateViewId());label.setLabelFor(e.getId());e.setTextSize(16);e.setMinHeight(dp(48));e.setMinimumHeight(dp(48));
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setMaxLines(6);PrivacyUi.privateInput(e);e.setHint(R.string.ui_domain_hint);String saved=getSharedPreferences("bp",0).getString("exceptions","");e.setText(restore==null?saved:restore.raw);fields.addView(e);
        Object revision=Rules.currentExceptionEdit();
        // Reject an oversized edit instead of silently truncating a pasted domain.
        e.setFilters(new android.text.InputFilter[]{(source,start,end,dest,dstart,dend)->{
            if(ExceptionInput.acceptsEdit(dest.length(),dend-dstart,end-start))return null;
            e.setError(getString(R.string.ui_domain_limit));return dest.subSequence(dstart,dend);
        }});
        ScrollView scroll=new ScrollView(this);scroll.addView(fields);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(R.string.ui_domains).setView(scroll).setNegativeButton("Annuler",null).setPositiveButton("Enregistrer",null).create();
        dialog.show();
        trackExceptionEditor(dialog,()->new ExceptionInput.EditorState(saved,revision,e.getText().toString(),"","",true));
        guardExceptionDismiss(dialog,()->!saved.equals(e.getText().toString()));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String raw=e.getText().toString();
            ExceptionInput.Result validation=ExceptionInput.validate(raw);
            if(validation!=ExceptionInput.Result.OK){e.setError(getString(validation==ExceptionInput.Result.TOO_LARGE?R.string.ui_domain_limit:R.string.ui_domain_invalid));e.requestFocus();return;}
            if(!Rules.isCurrentExceptionEdit(revision)){Toast.makeText(this,R.string.ui_domain_restore_conflict,Toast.LENGTH_LONG).show();dialog.dismiss();return;}
            applyExceptions(dialog,raw);
        });
    }
    /** Explicit discard only; never save private draft data in a Bundle. */
    private void guardExceptionDismiss(AlertDialog dialog,java.util.function.BooleanSupplier dirty){
        dialog.setCanceledOnTouchOutside(false);
        dialog.setCancelable(false);
        Runnable close=()->{
            if(!dialog.isShowing()||isFinishing()||isDestroyed())return;
            if(!dirty.getAsBoolean()){dialog.dismiss();return;}
            showExceptionConfirmation(new AlertDialog.Builder(this).setTitle(R.string.ui_domain_discard_title)
                .setMessage(R.string.ui_domain_discard_detail)
                .setNegativeButton(R.string.ui_domain_keep_editing,null)
                .setPositiveButton(R.string.ui_domain_discard,(d,w)->dialog.dismiss()));
        };
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v->close.run());
        dialog.setOnKeyListener((d,key,event)->{
            if(key!=KeyEvent.KEYCODE_BACK)return false;
            if(event.getAction()==KeyEvent.ACTION_UP&&!event.isCanceled())close.run();
            return true;
        });
    }
    private void applyExceptions(AlertDialog dialog,String raw){
            Context app=getApplicationContext();Object edit=Rules.saveExceptions(app,raw);dialog.dismiss();refreshSoon();
            try{new Thread(()->{boolean success;try{Rules.load(app);success=true;}catch(Exception ignored){success=false;}
                final boolean applied=success;runOnUiThread(()->{if(resumed&&!isFinishing()&&!isDestroyed()&&Rules.isCurrentExceptionEdit(edit))Toast.makeText(this,applied&&!Rules.exceptionsPending()?R.string.ui_exceptions_saved:R.string.ui_exceptions_pending,Toast.LENGTH_LONG).show();});},"bp-exceptions").start();}catch(RuntimeException e){
                // The saved revision remains pending; never claim it was applied.
                Toast.makeText(this,R.string.ui_exceptions_pending,Toast.LENGTH_LONG).show();
            }
    }
    private void appExceptions(){
        if(!appsButton.isEnabled())return;
        if(!resumed||selectedTab!=MainTab.PROTECTION)return;
        appsButton.setEnabled(false);appsButton.setText(R.string.ui_apps_loading);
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
                    if(!pkg.equals(app.getPackageName())&&!byPackage.containsKey(pkg))byPackage.put(pkg,a.loadLabel(pm).toString());
                }
                java.util.Set<String> chosen=app.getSharedPreferences("bp",0).getStringSet("excluded_apps",java.util.Collections.emptySet());
                result=AppExclusionList.build(byPackage,chosen,app.getPackageName(),app.getString(R.string.ui_apps_not_visible));
            }catch(RuntimeException ignored){}
            final AppExclusionList choices=result;
            runOnUiThread(()->{
                if(isFinishing()||isDestroyed())return;
                appsButton.setEnabled(true);appsButton.setText(R.string.ui_apps);
                if(!resumed)return;
                if(request!=appsRequest||selectedTab!=MainTab.PROTECTION)return;
                if(choices==null){Toast.makeText(this,R.string.ui_apps_failed,Toast.LENGTH_LONG).show();return;}
                showAppExceptions(choices);
            });
        },"bp-app-exceptions").start();}catch(RuntimeException e){
            appsButton.setEnabled(true);appsButton.setText(R.string.ui_apps);
            Toast.makeText(this,R.string.ui_apps_failed,Toast.LENGTH_LONG).show();
        }
    }
    private void showAppExceptions(AppExclusionList choices){
        String[] labels=choices.labels,pkgs=choices.packages;
        java.util.Set<String> chosen=choices.selected;
        boolean[] checked=new boolean[pkgs.length];for(int i=0;i<pkgs.length;i++)checked[i]=chosen.contains(pkgs[i]);
        new AlertDialog.Builder(this).setTitle(getString(R.string.ui_apps)).setMultiChoiceItems(labels,checked,(d,i,on)->{if(on)chosen.add(pkgs[i]);else chosen.remove(pkgs[i]);})
            .setNegativeButton("Annuler",null).setPositiveButton("Appliquer",(d,w)->{getSharedPreferences("bp",0).edit().putStringSet("excluded_apps",chosen).apply();if(DnsVpn.active)try{startForegroundService(new Intent(this,DnsVpn.class).setAction(DnsVpn.RELOAD));}catch(RuntimeException e){Toast.makeText(this,R.string.ui_apps_reload_failed,Toast.LENGTH_LONG).show();}}).show();
    }
    private void updateInstallControls(){
        updateInstallControl(install);updateInstallControl(settingsInstall);
    }
    private void updateInstallControl(Button b){
        if(b.isEnabled()==checkingInstall)b.setEnabled(!checkingInstall);
        setIfChanged(b,checkingInstall?R.string.ui_install_checking:R.string.ui_install);
    }
    private void installUpdate(){
        if(checkingInstall)return;
        if(!resumed||(selectedTab!=MainTab.HOME&&selectedTab!=MainTab.SETTINGS))return;
        checkingInstall=true;updateInstallControls();
        final long request=++installRequest;
        Context app=getApplicationContext();
        try{new Thread(()->{
            boolean verified=false,failed=false;
            // An unexpected platform error must not strand the two install buttons.
            // Fail closed; do not hand an unverified APK to Android.
            try{verified=Updates.ready(app);}catch(RuntimeException e){failed=true;}
            final boolean ok=verified,checkFailed=failed;
            runOnUiThread(()->{
                checkingInstall=false;
                if(isFinishing()||isDestroyed())return;
                updateInstallControls();
                if(!resumed)return;
                if(request!=installRequest)return;
                if(checkFailed){Toast.makeText(this,R.string.ui_update_check_failed,Toast.LENGTH_LONG).show();return;}
                if(!ok){Toast.makeText(this,getString(R.string.ui_update_invalid),Toast.LENGTH_LONG).show();return;}
                try{
                    if(!getPackageManager().canRequestPackageInstalls()){
                        new AlertDialog.Builder(this).setTitle(R.string.ui_install_permission_title)
                            .setMessage(R.string.ui_install_authorize).setNegativeButton("Annuler",null)
                            .setPositiveButton(R.string.ui_install_open_settings,(d,w)->{
                                if(!resumed||isFinishing()||isDestroyed()||request!=installRequest||(selectedTab!=MainTab.HOME&&selectedTab!=MainTab.SETTINGS))return;
                                try{startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));}
                                catch(android.content.ActivityNotFoundException|SecurityException e){Toast.makeText(this,R.string.ui_install_settings_failed,Toast.LENGTH_LONG).show();}
                            }).show();
                        return;
                    }
                    startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(ApkProvider.URI,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                }catch(RuntimeException e){Toast.makeText(this,getString(R.string.ui_update_install_failed),Toast.LENGTH_LONG).show();}
            });
        },"bp-install-check").start();}catch(RuntimeException e){
            checkingInstall=false;updateInstallControls();
            Toast.makeText(this,R.string.ui_update_check_failed,Toast.LENGTH_LONG).show();
        }
    }
}
