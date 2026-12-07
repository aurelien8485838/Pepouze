#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d); trap 'rm -rf "$out"' EXIT
src=app/src/main/java/fr/bloquepub/app
javac --release 17 -encoding UTF-8 -d "$out" "$src/Dns.java" "$src/Packet.java" "$src/RuleParser.java" "$src/Net.java" "$src/DnsCache.java" "$src/Resolver.java" tests/CoreTest.java tests/NetworkTest.java tests/RecoveryTest.java tests/DnsProfileTest.java tests/DnsProviderQualification.java tests/DnsProviderQualificationTest.java "$src/TcpDnsFraming.java" tests/TcpFramingTest.java "$src/TcpSessions.java" tests/TcpSessionsTest.java "$src/TcpTransportAdapter.java" tests/TcpTransportTest.java "$src/MultiTcp.java" "$src/MultiTcpTransport.java" "$src/TcpIpPacket.java" "$src/TcpVpnWorker.java" tests/MultiTcpTest.java "$src/NetworkDiagnostics.java" "$src/AdvertisingCounter.java" tests/AdvertisingCounterTest.java "$src/PacketReason.java" tests/DiagnosticsTest.java tests/PipelineTest.java "$src/FilterIndex.java" tests/FilterTest.java "$src/TcpHealth.java" tests/TcpHealthTest.java "$src/DnsPolicy.java" tests/DnsPolicyTest.java "$src/SelfTest.java" "$src/AuditExport.java" tests/AuditExportTest.java "$src/AuditComparison.java" "$src/AuditMetrics.java" "$src/AuditCampaignFile.java" tests/AuditCampaignFileTest.java "$src/AuditPortableComparison.java" tests/AuditPortableComparisonTest.java "$src/AuditComparisonText.java" tests/AuditComparisonTextTest.java tests/AuditMetricsTest.java tests/AuditComparisonTest.java "$src/AuditCampaign.java" tests/AuditCampaignTest.java "$src/MemoryAudit.java" tests/MemoryAuditTest.java "$src/StabilityAudit.java" tests/StabilityAuditTest.java "$src/SecurityAudit.java" tests/SecurityAuditTest.java "$src/NativeSelfTest.java" tests/SelfTestTest.java tests/CompactIndexTest.java "$src/RuleStaging.java" tests/RuleStagingTest.java "$src/UiRefresh.java" "$src/WorkerWake.java" "$src/ProbeGate.java" "$src/RefreshQueue.java" "$src/RefreshPlan.java" tests/RefreshPlanTest.java tests/ResourceLifecycleTest.java tests/IdleBackoffTest.java tests/CacheTelemetryTest.java tests/CacheHitAllocationTest.java tests/CacheMixedTest.java tests/Ipv6ExtensionTest.java "$src/EnduranceLog.java" tests/EnduranceTest.java tests/SecurityTest.java tests/UdpPacketValidationTest.java tests/PacketRobustnessTest.java tests/DeepSecurityTest.java "$src/UpdatePolicy.java" tests/UpdatePolicyTest.java "$src/HomeUiState.java" tests/HomeUiStateTest.java "$src/MainTab.java" tests/MainTabTest.java "$src/AppearanceMode.java" tests/AppearanceModeTest.java tests/BetaMeasurementTest.java tests/AuditDnsEnvelopeTest.java tests/AuditHttpBodyTest.java "$src/ReportIo.java" tests/AuditReportIoTest.java tests/AuditCancellationTest.java "$src/ExceptionInput.java" tests/AuditExceptionInputTest.java "$src/AppExclusionList.java" tests/AuditAppExclusionTest.java "$src/AppExclusionStore.java" tests/AppExclusionStoreTest.java "$src/AppExclusionFile.java" tests/AppExclusionFileTest.java tests/AuditParserBlockTest.java tests/ReferenceRuleParser.java "$src/TunnelRecovery.java" tests/TunnelRecoveryTest.java "$src/SecurityDomainFeed.java" tests/SecurityDomainFeedTest.java "$src/SecurityFeedRefresh.java" tests/SecurityFeedRefreshTest.java "$src/SecurityFeedManifest.java" tests/SecurityFeedManifestTest.java "$src/SecurityManifestWire.java" tests/SecurityManifestWireTest.java "$src/SigningKeyDelegation.java" "$src/SigningKeyDelegation.java" "$src/SecurityFeedTransport.java" tests/SecurityFeedTransportTest.java tests/DelegationTransportTest.java "$src/SecurityFeedStore.java" tests/SecurityFeedStoreTest.java "$src/SecurityFeedCoordinator.java" tests/SecurityFeedCoordinatorTest.java "$src/SecurityRulePublication.java" tests/SecurityRulePublicationTest.java tests/RuleCacheGenerationTest.java "$src/RuleRuntime.java" tests/RuleRuntimeTest.java "$src/DeviceSecurityCheck.java" tests/DeviceSecurityCheckTest.java "$src/AppPermissionCheck.java" tests/AppPermissionCheckTest.java "$src/CyberSelfTest.java" tests/CyberSelfTestTest.java
javac --release 17 -encoding UTF-8 -d "$out" "$src/CrashReports.java" "$src/CrashReportTransport.java" tests/CrashReportsTest.java tests/CrashReportTransportTest.java -cp "$out"
java -cp "$out" fr.bloquepub.app.CrashReportsTest
java -cp "$out" fr.bloquepub.app.CrashReportTransportTest
javac --release 17 -encoding UTF-8 -cp "$out" -d "$out" "$src/CrashExitWindow.java" "$src/CrashRecovery.java" tests/CrashExitWindowTest.java tests/CrashRecoveryTest.java
java -cp "$out" fr.bloquepub.app.CrashExitWindowTest
java -cp "$out" fr.bloquepub.app.CrashRecoveryTest
# 21f74: durable consent window (real files, fault injection) and Android history adapter (host doubles).
bash scripts/test-crash-durable.sh
# 21f75: closed protection errors (Q60) and silent notification channels (Q74), host doubles.
bash scripts/test-protection-ui.sh
# 21f77: AR-1 (c) key delegation with Python/OpenSSL interop, and AR-4 (i) crash receiver.
bash scripts/test-key-delegation.sh
# 21f78: H4 protective upstream with AR-5 explicit fallback.
bash scripts/test-protective-routing.sh
# 21f79: automated signed-feed production gates (synthetic sources, throwaway key).
python3 scripts/test-produce-signed-feeds.py
if command -v node >/dev/null; then bash scripts/test-crash-worker.sh; else echo "node absent: crash worker tests NOT run"; exit 1; fi
javac --release 17 -encoding UTF-8 -d "$out" "$src/DomainHeuristics.java" tests/DomainHeuristicsTest.java tests/DomainHeuristicEvaluation.java tests/DomainHeuristicEvaluationTest.java
java -cp "$out" fr.bloquepub.app.DomainHeuristicsTest
java -cp "$out" fr.bloquepub.app.DomainHeuristicEvaluationTest
java -cp "$out" CoreTest

java -cp "$out" fr.bloquepub.app.NetworkTest

java -cp "$out" fr.bloquepub.app.RecoveryTest
java -cp "$out" fr.bloquepub.app.DnsProfileTest
java -cp "$out" fr.bloquepub.app.DnsProviderQualificationTest

java -cp "$out" fr.bloquepub.app.TcpFramingTest

java -cp "$out" fr.bloquepub.app.TcpSessionsTest

java -cp "$out" fr.bloquepub.app.TcpTransportTest

java -cp "$out" fr.bloquepub.app.MultiTcpTest

java -cp "$out" fr.bloquepub.app.DiagnosticsTest

java -cp "$out" fr.bloquepub.app.PipelineTest

java -cp "$out" fr.bloquepub.app.FilterTest

java -cp "$out" fr.bloquepub.app.TcpHealthTest

java -cp "$out" fr.bloquepub.app.DnsPolicyTest

java -cp "$out" fr.bloquepub.app.SelfTestTest

java -cp "$out" fr.bloquepub.app.CompactIndexTest

java -cp "$out" fr.bloquepub.app.RuleStagingTest

java -cp "$out" fr.bloquepub.app.ResourceLifecycleTest
java -cp "$out" fr.bloquepub.app.RefreshPlanTest
java -cp "$out" fr.bloquepub.app.IdleBackoffTest

java -cp "$out" fr.bloquepub.app.CacheTelemetryTest
java -cp "$out" fr.bloquepub.app.CacheHitAllocationTest
java -cp "$out" fr.bloquepub.app.CacheMixedTest

java -cp "$out" fr.bloquepub.app.Ipv6ExtensionTest

java -cp "$out" fr.bloquepub.app.EnduranceTest

java -cp "$out" fr.bloquepub.app.SecurityTest

java -cp "$out" fr.bloquepub.app.UdpPacketValidationTest

java -cp "$out" fr.bloquepub.app.PacketRobustnessTest

java -cp "$out" fr.bloquepub.app.DeepSecurityTest

java -cp "$out" fr.bloquepub.app.UpdatePolicyTest

java -cp "$out" fr.bloquepub.app.HomeUiStateTest
java -cp "$out" fr.bloquepub.app.MainTabTest
java -cp "$out" fr.bloquepub.app.AppearanceModeTest

java -cp "$out" fr.bloquepub.app.BetaMeasurementTest

java -cp "$out" fr.bloquepub.app.AuditDnsEnvelopeTest

java -cp "$out" fr.bloquepub.app.AuditHttpBodyTest

java -cp "$out" fr.bloquepub.app.AuditCancellationTest
java -cp "$out" fr.bloquepub.app.AuditReportIoTest

java -cp "$out" fr.bloquepub.app.AuditExceptionInputTest
java -cp "$out" fr.bloquepub.app.AuditAppExclusionTest
java -cp "$out" fr.bloquepub.app.AppExclusionStoreTest
java -cp "$out" fr.bloquepub.app.AppExclusionFileTest
javac --release 17 -encoding UTF-8 -cp "$out" -d "$out" "$src/ProtectionPreferenceFile.java" tests/ProtectionPreferenceFileTest.java
java -cp "$out" fr.bloquepub.app.ProtectionPreferenceFileTest

java -cp "$out" fr.bloquepub.app.AuditParserBlockTest

java -cp "$out" fr.bloquepub.app.TunnelRecoveryTest

java -cp "$out" fr.bloquepub.app.MemoryAuditTest

java -cp "$out" fr.bloquepub.app.StabilityAuditTest

java -cp "$out" fr.bloquepub.app.SecurityAuditTest

java -cp "$out" fr.bloquepub.app.AuditCampaignTest

java -cp "$out" fr.bloquepub.app.AuditExportTest

java -cp "$out" fr.bloquepub.app.AuditComparisonTest

java -cp "$out" fr.bloquepub.app.AuditMetricsTest
java -cp "$out" fr.bloquepub.app.AuditCampaignFileTest
java -cp "$out" fr.bloquepub.app.AuditPortableComparisonTest

java -cp "$out" fr.bloquepub.app.AuditComparisonTextTest

java -cp "$out" fr.bloquepub.app.SecurityDomainFeedTest

java -cp "$out" fr.bloquepub.app.SecurityFeedRefreshTest

java -cp "$out" fr.bloquepub.app.SecurityFeedManifestTest
java -cp "$out" fr.bloquepub.app.SecurityManifestWireTest

java -cp "$out" fr.bloquepub.app.SecurityFeedTransportTest
java -cp "$out" fr.bloquepub.app.DelegationTransportTest

java -cp "$out" fr.bloquepub.app.SecurityFeedStoreTest

java -cp "$out" fr.bloquepub.app.SecurityFeedCoordinatorTest

java -cp "$out" fr.bloquepub.app.SecurityRulePublicationTest

java -cp "$out" fr.bloquepub.app.RuleCacheGenerationTest
java -cp "$out" fr.bloquepub.app.RuleRuntimeTest

java -cp "$out" fr.bloquepub.app.DeviceSecurityCheckTest

java -cp "$out" fr.bloquepub.app.AppPermissionCheckTest

java -cp "$out" fr.bloquepub.app.CyberSelfTestTest

java -cp "$out" fr.bloquepub.app.AdvertisingCounterTest
