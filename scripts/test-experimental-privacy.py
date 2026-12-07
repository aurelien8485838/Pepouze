#!/usr/bin/env python3
"""Candidate-only source policy. Historical production tests remain unchanged."""
import importlib.util
import unittest
from pathlib import Path
spec = importlib.util.spec_from_file_location('production_privacy', Path(__file__).with_name('test-android-privacy.py'))
policy = importlib.util.module_from_spec(spec)
spec.loader.exec_module(policy)

class ExperimentalPrivacy(policy.PrivacyPolicy):
    allow_boot = True

    def test_boot_receiver_is_private_and_narrow(self):
        self.assert_manifest(self.manifest())
        for attribute,value in (('exported','true'),('directBootAware','true')):
            with self.subTest(attribute=attribute):
                m=self.manifest();m.find('application/receiver').set(policy.A+attribute,value)
                with self.assertRaises(AssertionError):self.assert_manifest(m)
        import xml.etree.ElementTree as ET
        m=self.manifest();ET.SubElement(m.find('application/receiver/intent-filter'),'action',{policy.A+'name':'other'})
        with self.assertRaises(AssertionError):self.assert_manifest(m)
        # The historical non-boot manifest contract remains strict by default.
        with self.assertRaises(AssertionError):policy.check_manifest(self.manifest())

    def test_boot_guard_and_explicit_choice_lifecycle(self):
        boot=(policy.JAVA/'BootReceiver.java').read_text()
        pref=(policy.JAVA/'AutoStart.java').read_text()
        vpn=(policy.JAVA/'DnsVpn.java').read_text()
        main=(policy.JAVA/'MainActivity.java').read_text()
        self.assertLess(boot.index('if(!boot&&!wake)return;'),boot.index('RefreshJob.schedule(context)'))
        self.assertLess(boot.index('if(!AutoStart.canResume(context))return;'),boot.index('context.startForegroundService('))
        self.assertIn('setAction(DnsVpn.BOOT_RESUME)',boot)
        self.assertIn('getBoolean(KEY,false)',pref)
        self.assertIn('requested(context) && VpnService.prepare(context)==null',pref)
        self.assertIn('inProcess=false;',pref)
        self.assertIn('putBoolean(KEY,enabled)',pref)
        self.assertIn('.putString(PAUSE,Long.toString(wallDeadline)).commit()',pref)
        self.assertIn('if(!AutoStart.canResume(this))',vpn)
        self.assertIn('return applyChoice();',vpn)
        self.assertIn('if(recovering||tun!=null)return START_STICKY;',vpn)
        self.assertIn('if(AutoStart.canResume(this)&&AutoStart.remaining(this)==0)',vpn)
        self.assertIn('stopping=true;AutoStart.remember(this,false);',vpn)
        self.assertLess(main.index('boolean saved=AutoStart.remember(this,false)'),main.index('stopService(new Intent(this,DnsVpn.class))',main.index('boolean saved=AutoStart.remember(this,false)')))
        start=main.split('private void startVpn(){',1)[1].split('private void maybeAskNotifications()',1)[0]
        self.assertLess(start.index('AutoStart.remember(this,true)'),start.index('deliverChoice()'))
        self.assertIn('AutoStart.pause(this)',main)
        self.assertIn('SystemClock.elapsedRealtime()',pref)
        self.assertIn('Math.min(PAUSE_MS,wall-current)',pref)
        self.assertIn('setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP',vpn)
        self.assertNotIn('setExact',vpn)
        self.assertIn('MAIN.removeCallbacks(resumePause)',vpn)
        self.assertIn('if(remaining>0&&lockdown)',vpn)
        self.assertIn('java.lang.ref.WeakReference<DnsVpn>',vpn)
        watchdog=vpn.split('private final Runnable watchdog=',1)[1].split('private void tunnelFailed',1)[0]
        self.assertNotIn('systemLockdown()',watchdog)
        self.assertIn('if(wake&&!AutoStart.hasPause(context))return;',boot)
        self.assertIn('PendingIntent.getBroadcast(this,45,new Intent(this,BootReceiver.class)',vpn)
        self.assertIn('if(AutoStart.hasPause(this))AutoStart.finishPause(this)',vpn)
        self.assertNotIn('.addAction(',vpn.split('private Notification tunnelNotification',1)[1].split('private void tcpReady',1)[0])
        for forbidden in ('startActivity(', 'Net.', 'openConnection(', 'new Thread', 'requestPermissions('):
            self.assertNotIn(forbidden,boot)

    def test_automatic_refresh_plan_and_network_constraints(self):
        job=(policy.JAVA/'RefreshJob.java').read_text()
        plan=(policy.JAVA/'RefreshPlan.java').read_text()
        main=(policy.JAVA/'MainActivity.java').read_text()
        for marker in ('JobInfo.Builder(FILTER,n).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)',
                '.setPeriodic(FILTER_PERIOD_MS).setPersisted(true)',
                'JobInfo.Builder(APK,n).setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)',
                '.setPeriodic(APK_PERIOD_MS).setPersisted(true)',
                'JobInfo.Builder(FILTER_NOW,n).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)',
                'Rules.needsInitialFilterCheck(c)','j.getPendingJob(job.getId())!=null||j.schedule(job)==JobScheduler.RESULT_SUCCESS',
                'if(!signed&&fetchFilters(id,','if(checksApp(id))','if(!known(id))return false;',
                'jobFinished(p,true)'):
            self.assertIn(marker,job)
        self.assertIn('return job==APK||job==MANUAL;',plan)
        self.assertIn('if(job!=FILTER&&job!=FILTER_NOW)return false;',plan)
        self.assertIn('now<lastSuccess',plan)
        self.assertIn('RefreshJob.schedule(this)',main)
        self.assertEqual(main.count('RefreshJob.manual(this)'),1) # user action in Advanced only
        self.assertNotIn('initial_refresh',main)
        self.assertNotIn('renewSecurity(',job) # no approved online specialized endpoint yet

    def test_signed_maintenance_cold_start_and_legacy_guard(self):
        job=(policy.JAVA/'RefreshJob.java').read_text().split('public boolean onStartJob',1)[1]
        rules=(policy.JAVA/'Rules.java').read_text()
        self.assertLess(job.index('Rules.usesSignedAdvertising(this)'),job.index('getLong("filters",0)'))
        self.assertLess(job.index('if(!signed&&fetchFilters(id,'),job.index('Rules.refresh(this)'))
        self.assertLess(job.index('Rules.refresh(this)'),job.index('Rules.maintainSigned(this,'))
        cold=rules.split('private static synchronized RuleRuntime maintenanceRuntime',1)[1].split('\n    }',1)[0]
        self.assertLess(cold.index('if(!experimentalInitialized)load(c);'),cold.index('return runtime;'))
        self.assertIn('return maintenanceRuntime(c).usesSignedAdvertising();',rules)
        self.assertIn('RuleRuntime target=maintenanceRuntime(c);',rules)
        self.assertIn('maintainSigned(c,target,manual,target::downloadConfiguredManifest,',rules)
        load=rules.split('static synchronized void load(Context c)',1)[1].split('\n    }',1)[0]
        self.assertLess(load.index('next.usesSignedAdvertising()'),load.index('if(!signed&&'))
        self.assertIn('build(c,downloaded,signed)',load)
        self.assertIn('signed?new RuleParser.Parsed(new HashSet<>(),new HashSet<>())',rules)
        refresh=rules.split('static void refresh(Context c)',1)[1].split('static synchronized void publishRefresh',1)[0]
        self.assertLess(refresh.index('if(usesSignedAdvertising(c))'),refresh.index('Net.get('))
        publication=rules.split('static synchronized void publishRefresh',1)[1]
        self.assertLess(publication.index('if(next.usesSignedAdvertising())'),publication.index('staged.parse()'))

    def test_lifetime_advertising_counter_is_local_only(self):
        adapter=(policy.JAVA/'LocalAdvertisingCounter.java').read_text()
        core=(policy.JAVA/'AdvertisingCounter.java').read_text()
        vpn=(policy.JAVA/'DnsVpn.java').read_text()
        diagnostics=(policy.JAVA/'NetworkDiagnostics.java').read_text()
        app=(policy.JAVA/'PepouzeApp.java').read_text()
        self.assertIn('private static final String FILE="advertising_counter"',adapter)
        self.assertIn('private static final String TOTAL="total"',adapter)
        self.assertIn('putString(TOTAL,Long.toString(value)).commit()',adapter)
        self.assertIn('worker.setRemoveOnCancelPolicy(true)',adapter)
        self.assertIn('advertisingCounter=LocalAdvertisingCounter.open(this)',app)
        self.assertIn('NetworkDiagnostics.forTunnel(((PepouzeApp)getApplication()).advertisingCounter())',vpn)
        self.assertIn('decision==FilterIndex.Decision.ADVERTISING&&!failed',diagnostics)
        self.assertIn('if(ad&&lifetimeAdvertising!=null)lifetimeAdvertising.record()',diagnostics)
        self.assertIn('if(writing||pending!=null||total<0||total==persisted)return;',core)
        for forbidden in ('Net.', 'openConnection(', 'Log.', 'getPackageName(', 'getInstalled', 'Socket', 'query.name', 'String domain'):
            self.assertNotIn(forbidden,adapter+core)
    def test_security_rules_production_guard_and_shared_generation(self):
        rules = (policy.JAVA/'Rules.java').read_text()
        vpn = (policy.JAVA/'DnsVpn.java').read_text()
        audit = (policy.JAVA/'TestCenterActivity.java').read_text()
        bootstrap = (policy.JAVA/'ExperimentalFeedBootstrap.java').read_text()
        self.assertIn('private static volatile RuleRuntime runtime=new RuleRuntime();', rules)
        self.assertEqual(rules.count('new RuleRuntime('), 1)
        self.assertEqual(rules.count('ExperimentalFeedBootstrap.create('), 1)
        self.assertEqual(rules.count('runtime.replaceBase('), 0)
        self.assertEqual(rules.count('next.replaceBase('), 2)
        self.assertEqual(rules.count('RuleRuntime next=runtimeForPublication(c);'), 2)
        self.assertEqual(rules.count('runtime=next;experimentalInitialized=true;'), 2)
        self.assertLess(rules.index('next.replaceBase('), rules.index('runtime=next;'))
        self.assertIn('return runtime.current();', rules)
        self.assertIn('()->Rules.current().generation()', vpn)
        self.assertIn('DnsPolicy.resolveCurrent(query,Rules::current', vpn)
        self.assertNotIn('Rules.snapshot', vpn+audit)
        self.assertIn('actual.protectionText()', rules)
        self.assertIn('choiceView.reportText(tunnelState.full())', audit)
        self.assertIn('policy::current', (policy.JAVA/'SelfTest.java').read_text())
        self.assertIn('https://experimental.invalid/feed', bootstrap)
        self.assertIn('if(!ENDPOINT.equals(url))', bootstrap)
        self.assertIn('if(store.floor()==0)', bootstrap)
        for forbidden in ('Net.get(', 'openConnection(', 'PrivateKey', 'Log.'):
            self.assertNotIn(forbidden, bootstrap)

    def test_signed_distribution_build_gate(self):
        boot=(policy.JAVA/'SignedFeedBootstrap.java').read_text()
        rules=(policy.JAVA/'Rules.java').read_text()
        transport=(policy.JAVA/'SecurityFeedTransport.java').read_text()
        runtime=(policy.JAVA/'RuleRuntime.java').read_text()
        self.assertIn('static final Configuration APPROVED = null;',boot)
        self.assertFalse(list((policy.MAIN/'assets').glob('signed-*')))
        self.assertIn('static final String DIRECTORY = "signed-filters-v1";',boot)
        self.assertIn('if(store.floor()!=0)return;',boot)
        self.assertIn('MessageDigest.isEqual(expected,MessageDigest.getInstance("SHA-256").digest(der))',boot)
        self.assertIn('Independent signing keys required',boot)
        select=rules.split('private static RuleRuntime runtimeForPublication',1)[1].split('private static final String SECURITY_CHOICE',1)[0]
        self.assertLess(select.index('if(SignedFeedBootstrap.configured())return SignedFeedBootstrap.create('),select.index('return ExperimentalFeedBootstrap.create('))
        self.assertNotIn('catch',select)
        for forbidden in ('getSharedPreferences(', 'PrivateKey', 'Log.', 'https://'):
            self.assertNotIn(forbidden,boot)
        self.assertIn('SecurityManifestWire.decode(family, envelope)',transport)
        self.assertIn('SecurityFeedTransport.downloadManifest(family,configured,requested)',runtime)
        self.assertIn('target::downloadConfiguredManifest',rules)

    def test_experimental_security_choice_contract(self):
        rules = (policy.JAVA/'Rules.java').read_text()
        boot = (policy.JAVA/'ExperimentalFeedBootstrap.java').read_text()
        self.assertIn('System::currentTimeMillis,securityRequested(c)', rules)
        self.assertIn('readProtectionChoice(c,SECURITY_CHOICE)', rules)
        self.assertIn('static synchronized void setSecurityRequested', rules)
        self.assertLess(rules.index('saveProtectionPreference(c,SECURITY_CHOICE,Boolean.toString(previous),Boolean.toString(enabled))'), rules.index('runtime.setSecurityEnabled(enabled)'))
        self.assertIn('runtime.initializeSecurityChoice(enabled)', boot)

    def test_security_choice_ui_command(self):
        main = (policy.JAVA/'MainActivity.java').read_text()
        self.assertIn('private static final SecurityChoiceCommand SECURITY_COMMAND', main)
        self.assertIn('value->Rules.setSecurityRequested(app,value)', main)
        self.assertIn('task->new Thread(task,"bp-security-choice").start()', main)
        self.assertIn('securityEnable.setEnabled(enabled);securityDisable.setEnabled(enabled)', main)
        self.assertIn('renderSecurityChoice(choiceView)', main)
        self.assertIn('renderSecurityChoice(Rules.choiceView(this))',main)
        self.assertIn('command.busy==null', main)
        self.assertIn('selectedTab!=MainTab.PROTECTION||isFinishing()||isDestroyed()', main)
        self.assertNotIn('renewSecurity(', main)

    def test_advertising_choice_contract(self):
        rules = (policy.JAVA/'Rules.java').read_text()
        boot = (policy.JAVA/'ExperimentalFeedBootstrap.java').read_text()
        main = (policy.JAVA/'MainActivity.java').read_text()
        self.assertIn('securityRequested(c),advertisingRequested(c)', rules)
        self.assertIn('readProtectionChoice(c,ADVERTISING_CHOICE)', rules)
        self.assertIn('static synchronized void setAdvertisingRequested', rules)
        self.assertLess(rules.index('saveProtectionPreference(c,ADVERTISING_CHOICE,Boolean.toString(previous),Boolean.toString(enabled))'),rules.index('runtime.setAdvertisingEnabled(enabled)'))
        self.assertIn('runtime.initializeAdvertisingChoice(advertising)', boot)
        self.assertIn('SECURITY_COMMAND.submit(SecurityChoiceCommand.Layer.ADVERTISING,enabled,value->Rules.setAdvertisingRequested(app,value)',main)
        self.assertIn('advertisingEnable.setEnabled(enabled);advertisingDisable.setEnabled(enabled)',main)
        self.assertIn('actualSecurity.advertisingEnabled',main)
        self.assertIn('R.string.experimental_no_filter_title',main)

    def test_two_layer_presentation(self):
        main = (policy.JAVA/'MainActivity.java').read_text()
        report = (policy.JAVA/'TestCenterActivity.java').read_text()
        self.assertIn('state.coverage(settled,actualSecurity.loaded,actualSecurity.advertisingActive(),',main)
        self.assertIn('actualSecurity.protection==SecurityRulePublication.Protection.ACTIVE)',main)
        self.assertIn('boolean settled=choiceView.stable&&!choiceView.securityMismatch()&&!choiceView.advertisingMismatch()',main)
        self.assertIn('switch(state.displayTone(coverage))',main)
        self.assertIn('case NONE:title=R.string.experimental_no_filter_title',main)
        self.assertIn('case PARTIAL:title=R.string.ui_filters_partial',main)
        self.assertIn('actualSecurity.homeProtectionText(full&&choiceView.stable&&!securityPending&&!securityWriteFailed&&!securityBusy)',main)
        self.assertIn('setIfChanged(advertisingStatus,advertisingMessage)',main)
        self.assertIn('setIfChanged(homeAdvertisingStatus,advertisingMessage)',main)
        self.assertIn('!actualSecurity.advertisingActive()?R.string.ui_advertising_unavailable',main)
        self.assertIn('!actual.advertisingActive()?"Indisponible."',(policy.JAVA/'Rules.java').read_text())
        self.assertIn('!actual.loaded?"non chargé":actual.advertisingProtection.description()',(policy.JAVA/'Rules.java').read_text())
        self.assertIn('SecurityRulePublication.State rules=choiceView.actual;',report)
        self.assertIn('choiceView.reportText(tunnelState.full())',report)
        self.assertIn('Filtrage actif. Touchez pour ouvrir Pépouz’.', (policy.MAIN/'res/values/strings.xml').read_text())  # 21f77 AR-7

    def test_prestart_choice_and_refresh_contract(self):
        rules = (policy.JAVA/'Rules.java').read_text()
        main = (policy.JAVA/'MainActivity.java').read_text()
        for layer in ('Security','Advertising'):
            body=rules.split('static synchronized void set'+layer+'Requested',1)[1].split('\n    }',1)[0]
            self.assertNotIn('if(!experimentalInitialized)',body)
            self.assertIn('if(experimentalInitialized)runtime.set'+layer+'Enabled(enabled)',body)
            self.assertIn('confirmed'+layer+'Choice=previous',body)
            self.assertIn('confirmed'+layer+'Choice=enabled',body)
            self.assertIn('saveProtectionPreference(c,',body)
            self.assertLess(body.index('saveProtectionPreference(c,'),body.index('confirmed'+layer+'Choice=enabled'))
        self.assertIn('static synchronized void publishRefresh',rules)
        self.assertIn('publishRefresh(c,staged)',rules)
        self.assertIn('boolean enabled=command.busy==null;',main)
        self.assertIn('view.advertisingRequested?R.string.experimental_advertising_saved_on',main)
        self.assertIn('view.securityRequested?R.string.experimental_security_saved_on',main)

    def test_independent_choice_errors(self):
        main = (policy.JAVA/'MainActivity.java').read_text()
        self.assertIn('SECURITY_COMMAND.submit(SecurityChoiceCommand.Layer.SECURITY,enabled', main)
        rules = (policy.JAVA/'Rules.java').read_text()
        controller = (policy.JAVA/'SecurityChoiceCommand.java').read_text()
        self.assertIn('appendChoiceFailure(message,command.securityFailure', main)
        self.assertIn('appendChoiceFailure(message,command.advertisingFailure', main)
        self.assertIn('if(view.advertisingMismatch())appendChoiceMessage', main)
        self.assertIn('if(view.securityMismatch())appendChoiceMessage', main)
        self.assertIn('stable&&available()&&advertisingRequested!=actual.advertisingEnabled', rules)
        self.assertIn('stable&&available()&&securityRequested!=securityConfigured()', rules)
        self.assertIn('actual.protection!=SecurityRulePublication.Protection.DISABLED',rules)
        self.assertIn('if(available&&command.busy==null)', main)
        self.assertIn('layer==Layer.SECURITY?failure:before.securityFailure',controller)
        self.assertIn('layer==Layer.ADVERTISING?failure:before.advertisingFailure',controller)

    def test_choice_recovery_proof(self):
        rules = (policy.JAVA/'Rules.java').read_text()
        controller = (policy.JAVA/'SecurityChoiceCommand.java').read_text()
        main = (policy.JAVA/'MainActivity.java').read_text()
        for name in ('load','publishRefresh','setSecurityRequested','setAdvertisingRequested'):
            body=rules.split('static synchronized void '+name+'(',1)[1].split('\n    }',1)[0]
            self.assertEqual(body.count('choiceEpoch++;'),2)
            self.assertIn('}finally{choiceEpoch++;}',body)
            if name in ('load','publishRefresh'):
                self.assertLess(body.index('next.replaceBase('),body.index('publicationCompleted();'))
                self.assertLess(body.index('exceptionRevision.published'),body.index('publicationCompleted();'))
            else:
                self.assertLess(body.index('Choice=enabled;'),body.index('new SecurityChoiceCommand.ApplicationFailure(completedPublication,failure)'))
                self.assertNotIn('publicationCompleted();',body)
        self.assertEqual(rules.count('publicationCompleted();'),2)
        self.assertIn('!saved()||!available||requested!=target||configured!=target||completedPublication<=publication',controller)
        self.assertIn('if(snapshot!=observed||observed.busy!=null)return snapshot;',controller)
        self.assertIn('SECURITY_COMMAND.reconcile(SECURITY_COMMAND.snapshot(),available,',main)

    def test_choice_observation_not_writer_lock(self):
        rules = (policy.JAVA/'Rules.java').read_text()
        body=rules.split('static ChoiceView choiceView(Context c)',1)[1].split('\n    }',1)[0]
        self.assertIn('long epoch=choiceEpoch, publication=completedPublication;',body)
        self.assertIn('boolean stable=(epoch&1L)==0&&epoch==choiceEpoch;',body)
        self.assertIn('stable?publication:-1,stable',body)
        for forbidden in ('synchronized','Net.','publishRefresh','load(c)','commit()'):
            self.assertNotIn(forbidden,body)

    def test_report_and_notification_truthfulness(self):
        rules = (policy.JAVA/'Rules.java').read_text()
        report = (policy.JAVA/'TestCenterActivity.java').read_text()
        vpn = (policy.JAVA/'DnsVpn.java').read_text()
        self.assertIn('HomeUiState.resolve(vpnActive,vpnRecovering,tcp,false,dnsOutage)',report)
        self.assertIn('choiceView.reportText(tunnelState.full())',report)
        self.assertIn('actual.homeProtectionText(tunnelReady)',rules)
        self.assertIn('!stable?"non évaluée : modification en cours ou observation transitoire"',rules)
        self.assertIn('if(stable&&available())b.append("Écart cyberprotection',rules)
        self.assertIn('ne prouve pas le passage effectif du trafic',rules)
        self.assertIn('case ACTIVE: message=R.string.brand_notification;',vpn)
        self.assertIn('case DNS_OUTAGE: message=R.string.dns_outage;',vpn)
        self.assertIn('case DEGRADED: message=R.string.tcp_degraded;',vpn)
        self.assertIn('Filtrage actif. Touchez pour ouvrir Pépouz’.',(policy.MAIN/'res/values/strings.xml').read_text())  # 21f77 AR-7

    def test_experimental_build_isolation(self):
        gradle = (policy.ROOT/'app/build.gradle').read_text()
        ci = (policy.ROOT/'.github/workflows/android.yml').read_text()
        self.assertIn("applicationId 'fr.bloquepub.app.experimental'", gradle)
        self.assertIn("providers.gradleProperty('pepouzExperimental').orNull != 'true'", gradle)
        self.assertIn("|| System.getenv('BP_KEYSTORE')", gradle)
        self.assertIn('branches: [codex/experimental-dns-21f23]', ci)
        self.assertIn("if: github.ref == 'refs/heads/codex/experimental-dns-21f23'", ci)
        # 21f81: Android build allowed only on the historical experimental branch and the isolated candidate.
        self.assertIn("if: github.ref == 'refs/heads/codex/experimental-dns-21f23' || github.ref == 'refs/heads/codex/experimental-21f81'\n    needs: android-native", ci)
        self.assertIn('if: ${{ false }} # 1.4.1: hard lock', ci)
        self.assertNotIn('refs/heads/main', ci)
        self.assertIn('if: ${{ false }}', ci)
        self.assertIn('name: Pepouze-test-experimental-dns', ci)
        self.assertIn('bash scripts/test-experimental-feed.sh', ci)
        self.assertEqual({p.name for p in (policy.MAIN/'assets').glob('experimental-*')}, {'experimental-domains.txt','experimental-manifest.txt','experimental-public.der'})

    def test_security_exception_persistence_is_separate_and_local(self):
        rules=(policy.JAVA/'Rules.java').read_text()
        main=(policy.JAVA/'MainActivity.java').read_text()
        body=rules.split('static synchronized void setSecurityExceptions(',1)[1].split('private static final class Prepared',1)[0]
        self.assertIn('SECURITY_EXCEPTIONS="security_exceptions"',rules)
        self.assertIn('saveProtectionPreference(c,SECURITY_EXCEPTIONS,previous,raw)',body)
        self.assertIn('confirmedSecurityExceptions=previous',body)
        self.assertIn('if(!previous.equals(expected))',body)
        self.assertIn('confirmedSecurityExceptions=raw;securityExceptionsWriteFailed=false;securityExceptionsPending=true;',body)
        self.assertEqual(rules.count('merged.rules.allow,merged.securityAllow,'),2)
        self.assertIn('securityExceptionSet(securityExceptionsRequested(c))',rules)
        self.assertNotIn('Net.',body)
        self.assertNotIn('securityExceptionsRequested',rules.split('String reportText(',1)[1].split('static ChoiceView choiceView',1)[0])
        draft=main.split('private void openSecurityExceptions()',1)[1].split('private void exceptions()',1)[0]
        for forbidden in ('Bundle','Log.','Net.','Clipboard'):
            self.assertNotIn(forbidden,draft)

    def test_hybrid_qualification_is_host_only(self):
        net=(policy.JAVA/'Net.java').read_text()
        self.assertIn('resolveProfile(q,DnsProfile.STANDARD,new Budget(12000),Net::exchangeDns)',net)
        self.assertEqual(net.count('PROTECTIVE_CANDIDATE'),1)
        for p in policy.JAVA.rglob('*.java'):
            body=p.read_text()
            self.assertNotIn('DnsProviderQualification',body,p.name)
            if p.name!='Net.java':
                self.assertNotIn('probeEndpoint(',body,p.name)
                self.assertNotIn('PROTECTIVE_CANDIDATE',body,p.name)
            if p.name!='DomainHeuristics.java':
                self.assertNotIn('DomainHeuristics',body,p.name)
        probe=(policy.ROOT/'tests/DnsProviderQualification.java').read_text()
        self.assertIn('"--consent-public-tests".equals(args[0])',probe)
        self.assertIn('"example.com","malware.testcategory.com","test.joindns4.eu"',probe)
        self.assertNotIn('getMessage()',probe)

    def test_protective_upstream_production_contract(self):
        # 21f78 (H4 + AR-5 b): only the qualified Cloudflare antimalware service in production,
        # selected per query by the cyber choice and local exceptions, explicit reduced state.
        net=(policy.JAVA/'Net.java').read_text()
        self.assertIn('private static final String PROTECTIVE_ROUTE="https://security.cloudflare-dns.com/dns-query";',net)
        body=net.split('static byte[] resolveProtective(byte[] q,Budget budget,DnsExchange exchange)',1)[1].split('/** Host qualification only',1)[0]
        self.assertNotIn('joindns4',body);self.assertNotIn('PROTECTIVE_CANDIDATE',body)
        self.assertIn('exchange.exchange(PROTECTIVE_ROUTE,q,budget)',body)
        self.assertIn('ProtectiveStatus.set(true);',net)
        self.assertIn('return resolveProfile(q,DnsProfile.STANDARD,budget,exchange);',net)
        vpn=(policy.JAVA/'DnsVpn.java').read_text()
        self.assertIn('new Resolver(Net::resolveProtective,',vpn)
        self.assertIn('return Rules.securityRequested(this)&&!exemptions.exempt(name);',vpn)
        self.assertIn('new SecurityExemptions(()->Rules.securityExceptionsRequested(this),Rules::securityExceptionSet)',vpn)
        self.assertIn('protectiveResolver=null;Net.ProtectiveStatus.set(false);',vpn)
        self.assertIn('DnsPolicy.resolveCurrent(query,Rules::current,r,protectiveResolver,this::useProtective,',vpn)
        self.assertIn('active&&Net.ProtectiveStatus.reduced()?R.string.ui_cyber_network_reduced:',(policy.JAVA/'MainActivity.java').read_text())
        for p in policy.JAVA.rglob('*.java'):
            if p.name not in ('Net.java','DnsVpn.java','MainActivity.java'):
                self.assertNotIn('resolveProtective',p.read_text(),p.name)
                self.assertNotIn('ProtectiveStatus',p.read_text(),p.name)

    def test_delegation_renewal_wiring(self):
        # 21f80 (AR-1 c): renewal before feed maintenance, rotation rebuilds the runtime, inactive
        # while APPROVED is null, fixed routes only, root never used to accept a feed.
        rules=(policy.JAVA/'Rules.java').read_text()
        body=rules.split('static boolean maintainSigned(Context c,boolean manual){',1)[1].split('static boolean maintainSigned(Context c,RuleRuntime target',1)[0]
        self.assertLess(body.index('renewDelegations(c);'),body.index('RuleRuntime target=maintenanceRuntime(c);'))
        renew=rules.split('private static void renewDelegations(Context c)',1)[1].split('private static synchronized void invalidateRuntime()',1)[0]
        self.assertIn('if(cfg==null||!cfg.security.delegated())return;',renew)
        self.assertIn('if(r==SignedFeedBootstrap.DelegationRenewal.ROTATED)invalidateRuntime();',renew)
        self.assertIn('SecurityFeedTransport::downloadDelegation',renew)
        boot=(policy.JAVA/'SignedFeedBootstrap.java').read_text()
        self.assertIn('static final Configuration APPROVED = null;',boot)
        r=boot.split('static DelegationRenewal renewDelegation(',1)[1].split('private static void seed(',1)[0]
        self.assertIn('SecurityFeedManifest.verify(family,p.source,next.key,floor,now,',r)
        self.assertNotIn('root,floor',r.replace('verify(family,root,0,now,offered)',''))
        t=(policy.JAVA/'SecurityFeedTransport.java').read_text().split('static byte[] receiveDelegation(',1)[1].split('static byte[] receiveManifest(',1)[0]
        for marker in ('setInstanceFollowRedirects(false)','setUseCaches(false)','Net.freshAge(','SigningKeyDelegation.MAX_BYTES'):
            self.assertIn(marker,t)

    def test_crash_report_candidate_is_not_activated(self):
        allowed={'CrashReports.java','LocalCrashReportStore.java','CrashReportTransport.java','CrashExitWindow.java','CrashRecovery.java',
                 'CrashWindowFile.java','AndroidCrashHistory.java','CrashReportService.java','CrashReportAndroid.java'}
        # 21f81: the only runtime entry points, inert while RECIPIENT is null.
        service=(policy.JAVA/'CrashReportService.java').read_text()
        self.assertIn('static final String RECIPIENT = null;',service)
        self.assertIn('return recipient != null && AndroidHistoryGate.supported(sdk);',service)
        main=(policy.JAVA/'MainActivity.java').read_text()
        self.assertIn('if(CrashReportAndroid.available())crashReportControls(advanced);',main)
        self.assertNotIn('setChecked(true)',main.split('private void crashReportControls(',1)[1].split('private void hideAlwaysOnTip(',1)[0])
        self.assertIn('CrashReportAndroid.maintain(this);',(policy.JAVA/'RefreshJob.java').read_text())
        for p in policy.JAVA.rglob('*.java'):
            if p.name not in allowed|{'MainActivity.java','RefreshJob.java'}:
                self.assertNotIn('CrashReportAndroid',p.read_text(),p.name)
                self.assertNotIn('CrashReportService',p.read_text(),p.name)
        for p in policy.JAVA.rglob('*.java'):
            if p.name not in allowed:
                body=p.read_text().replace('CrashReportAndroid','').replace('CrashReportService','')
                self.assertNotIn('CrashReports',body,p.name)
                self.assertNotIn('LocalCrashReportStore',p.read_text(),p.name)
                self.assertNotIn('CrashReportTransport',p.read_text(),p.name)
                # 21f74: durable window and Android history stay unregistered until a qualified recipient exists.
                self.assertNotIn('CrashWindowFile',p.read_text(),p.name)
                self.assertNotIn('AndroidCrashHistory',p.read_text(),p.name)
                self.assertNotIn('getHistoricalProcessExitReasons(',p.read_text(),p.name)
            if p.name not in {'CrashExitWindow.java','CrashRecovery.java','CrashWindowFile.java','AndroidCrashHistory.java','CrashReportService.java'}:
                self.assertNotIn('CrashExitWindow',p.read_text(),p.name)
            if p.name not in {'CrashRecovery.java','CrashWindowFile.java','AndroidCrashHistory.java','CrashReportService.java'}:
                self.assertNotIn('CrashRecovery',p.read_text(),p.name)
        durable=(policy.JAVA/'CrashWindowFile.java').read_text()
        for forbidden in ('import android.', 'openConnection(', 'https://', 'Log.', 'getSharedPreferences(', '.apply()'):
            self.assertNotIn(forbidden,durable)
        self.assertIn('StandardCopyOption.ATOMIC_MOVE',durable)
        self.assertIn('if (!MessageDigest.isEqual(expected, actual)) throw',durable)
        history=(policy.JAVA/'AndroidCrashHistory.java').read_text()
        for forbidden in ('getTraceInputStream(', 'getDescription(', 'getProcessName(', 'getPss(', 'getRss(', 'getStatus(',
                          'getImportance(', 'getPid(', 'getRealUid(', 'getPackageUid(', 'openConnection(', 'https://', 'Log.',
                          'setDefaultUncaughtExceptionHandler(', 'getStackTrace('):
            self.assertNotIn(forbidden,history)
        self.assertIn('return Build.VERSION.SDK_INT >= 30;',history)
        recovery=(policy.JAVA/'CrashRecovery.java').read_text()
        for forbidden in ('import android.', 'getTraceInputStream(', 'getDescription(', 'openConnection(', 'https://'):
            self.assertNotIn(forbidden,recovery)
        window=(policy.JAVA/'CrashExitWindow.java').read_text()
        for forbidden in ('import android.', 'getTraceInputStream(', 'getDescription(', 'getHistoricalProcessExitReasons(', 'openConnection(', 'https://'):
            self.assertNotIn(forbidden,window)
        controller=(policy.JAVA/'CrashReports.java').read_text()
        storage=(policy.JAVA/'LocalCrashReportStore.java').read_text()
        for forbidden in ('getStackTrace(', 'getMessage(', 'printStackTrace(', 'getDefaultUncaughtExceptionHandler(', 'setDefaultUncaughtExceptionHandler(', 'openConnection(', 'https://', 'Log.', 'android.provider.Settings', 'getDeviceId('):
            self.assertNotIn(forbidden,controller+storage)
        self.assertIn('if (enabled && (transport == null || fault)) return false;',controller)
        self.assertIn('store.commit(State.on());\n            if (!s.fresh(now, versionCode))',controller)
        self.assertIn('.putString(KEY, encode(state)).commit()',storage)
        self.assertNotIn('.apply()',storage)
        transport=(policy.JAVA/'CrashReportTransport.java').read_text()
        self.assertNotIn('https://',transport)
        self.assertNotIn('getInputStream(',transport)
        self.assertNotIn('getErrorStream(',transport)
        self.assertIn('setInstanceFollowRedirects(false)',transport)
        self.assertIn('getResponseCode()!=204',transport)

if __name__ == '__main__':
    unittest.main(verbosity=2)
