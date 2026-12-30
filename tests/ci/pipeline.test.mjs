import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, mkdtempSync, writeFileSync, chmodSync, rmSync, mkdirSync, copyFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { spawnSync } from 'node:child_process';
import { canComplete } from '../../scripts/ci/publication-gate.mjs';
import { classify } from '../../scripts/ci/change-scope.mjs';
const workflow = readFileSync('.github/workflows/main.yml', 'utf8');
const filters = readFileSync('.github/ci/android-test-filters.txt', 'utf8').trim().split('\n');
const jobs = Object.fromEntries([...workflow.matchAll(/^  ([a-z]+):\n([\s\S]*?)(?=^  [a-z]+:|$(?![\s\S]))/gm)].map(m => [m[1], m[2]]));
test('publication fails closed for failed, missing, cancelled and skipped required work', () => {
  const good = { event: 'push', scopeResult: 'success', checksResult: 'success', packageResult: 'success', apkRequired: 'true', androidRegressionResult: 'success' };
  assert.equal(canComplete(good), true);
  for (const field of ['scopeResult', 'checksResult', 'packageResult', 'androidRegressionResult']) for (const result of ['failure', 'cancelled', 'skipped', undefined])
    assert.equal(canComplete({ ...good, [field]: result }), false);
  assert.equal(canComplete({ ...good, event: 'pull_request', packageResult: 'skipped', androidRegressionResult: 'skipped' }), false);
  assert.equal(canComplete({ ...good, event: 'pull_request', packageResult: 'skipped' }), true);
  assert.equal(canComplete({ ...good, apkRequired: 'false', packageResult: 'skipped', androidRegressionResult: 'skipped' }), true);
  assert.equal(canComplete({ ...good, apkRequired: undefined }), false);
  assert.equal(canComplete({ ...good, event: 'pull_request_target' }), false);
});
test('small non-APK changes skip Android, while app, CI and unknown paths require it', () => {
  assert.deepEqual(classify(['README.md', 'docs/api.md']), { android: false, rules: false });
  assert.deepEqual(classify(['supabase/functions/send-fcm/index.ts']), { android: false, rules: false });
  assert.deepEqual(classify(['firestore.rules']), { android: false, rules: true });
  for (const path of ['app/src/main/res/values/strings.xml', 'app/src/main/assets/README.md', 'app/src/main/java/X.kt', 'app/src/test/X.kt', '.github/workflows/main.yml', 'gradle.properties', '.github/ci/android-test-filters.txt', '.env.example', 'unknown/file'])
    assert.equal(classify([path]).android, true, path);
  assert.deepEqual(classify([], true), { android: true, rules: true });
  assert.equal(classify(['docs/old.md', 'app/new.kt']).android, true);
});
test('all existing Android regression suites remain in the central check', () => {
  const required = ['com.example.data.GlobalProductUsageTest', 'com.example.data.ProductCategoriesTest', 'com.example.data.ProductRepositorySearchTest',
    'com.example.data.RestrictedAccessLoginTest', 'com.example.data.UpdatePolicyTest', 'com.example.data.training.*', 'com.example.ui.training.*',
    'com.example.data.StoreEncarteTest', 'com.example.data.DynamicPageScheduleTest', 'com.example.data.DynamicPageCodecTest',
    'com.example.data.acp.*', 'com.example.data.avaria.*', 'com.example.data.promotions.*', 'com.example.data.timeclock.*', 'com.example.data.flyer.*',
    'com.example.data.NossaGenteApiTest', 'com.example.ui.PromotionSortingTest', 'com.example.ui.EncartePdfReaderTest', 'com.example.ui.ProductPhotoViewerTest',
    'com.example.ui.VisualMixOrderSessionTest', 'com.example.ui.DynamicMediaUrlTest', 'com.example.ui.theme.GlassSoftThemeTest', 'com.example.ui.theme.ExpressiveThemeTest',
    'com.example.util.EncarteNotificationsTest', 'com.example.util.NativeNotificationColorsTest', 'com.example.util.ProductNotificationContentTest',
    'com.example.util.XiaomiProgressPolicyTest', 'com.example.util.ProfileNotificationRoutingTest', 'com.example.util.InstallationNotificationPolicyTest', 'com.example.data.NordestaoStoresTest', 'com.example.data.NordestaoPortalLinksTest', 'com.example.data.NordestaoPortalSessionTest', 'com.example.ui.NordestaoStoresScreenTest',
    'com.example.data.AppDatabaseMigrationTest', 'com.example.data.EncartesSnapshotTest', 'com.example.entrypoints.NrdQuickAccessTest',
    'com.example.entrypoints.NrdWidgetSearchTest', 'com.example.entrypoints.NrdWidgetCatalogTest', 'com.example.entrypoints.NrdLeafletWidgetPolicyTest',
    'com.example.entrypoints.NrdPriceWidgetTest', 'com.example.entrypoints.NrdDaysOffWidgetTest', 'com.example.ui.NrdResponsiveProfileTest',
    'com.example.ui.ModernHomeLayoutTest', 'com.example.ui.ModernHomeCategoriesTest', 'com.example.data.DaysOffCalendarPlanTest', 'com.example.ui.SearchKeyboardStateTest', 'com.example.ui.SearchKeyboardTouchTest', 'com.example.ui.theme.MulticolorThemeTest', 'com.example.data.ProductNameFormattingTest', 'com.example.util.DrawerUpdateRefreshGateTest',
    'com.example.ui.OrganizedDrawerPolicyTest', 'com.example.ui.ProfileAvatarPickerTest', 'com.example.ui.ProfileAvatarStoreTest', 'com.example.ui.MestreQuickActionsTest', 'com.example.ui.MestreGroupedSettingsTest', 'com.example.ui.PersonalSettingsSectionTest', 'com.example.ui.PersonalProfileFidelityTest', 'com.example.data.PersonalProfileSyncTest', 'com.example.util.UserFacingErrorsTest'];
  assert.deepEqual(filters, required);
  assert.match(jobs.checks, /android_regression: .*steps\.android_regression\.outcome/);
  assert.match(jobs.checks, /id: android_regression\n      if: needs\.scope\.outputs\.android == 'true'/);
  assert.match(jobs.checks, /bash scripts\/ci\/android-checks.sh/);
});
test('parallel packaging cannot publish before the validation gate', () => {
  assert.match(jobs.package, /needs: scope/);
  assert.doesNotMatch(jobs.package, /needs:.*checks/);
  assert.match(jobs.build, /needs: \[scope, checks, package\]/);
  assert.match(jobs.build, /always\(\) && !cancelled\(\)/);
  assert.match(jobs.build, /node scripts\/ci\/publication-gate.mjs/);
  assert.match(jobs.build, /ANDROID_REGRESSION_RESULT: .*needs\.checks\.outputs\.android_regression/);
  assert.ok(jobs.build.indexOf('publication-gate.mjs') < jobs.build.indexOf('Deploy Firestore rules'));
  assert.ok(jobs.build.indexOf('publication-gate.mjs') < jobs.build.indexOf('Create GitHub Release'));
  assert.match(jobs.package, /if: github.event_name != 'pull_request' && needs.scope.outputs.android == 'true'/);
  assert.doesNotMatch(jobs.package, /softprops\/action-gh-release|Deploy Firestore/);
  assert.match(jobs.build, /name: app-release/);
  assert.match(jobs.build, /needs.scope.outputs.android == 'true' && github.ref == 'refs\/heads\/main'/);
});
test('Gradle cache is maintained per commit with no competing Java cache', () => {
  for (const job of [jobs.checks, jobs.package]) {
    assert.match(job, /gradle\/actions\/setup-gradle@v4/);
    assert.doesNotMatch(job, /cache: gradle/);
    assert.match(job, /cache-read-only: \$\{\{ github.ref != 'refs\/heads\/main' \}\}/);
  }
  const oldBudget = readFileSync('.github/workflows/firestore-budget.yml', 'utf8');
  assert.doesNotMatch(oldBudget, /gradlew/);
  assert.match(oldBudget, /node --test tests\/ci/);
  assert.match(oldBudget, /cancel-in-progress: true/);
  const flyer = readFileSync('.github/workflows/flyer-validation.yml', 'utf8');
  assert.match(flyer, /name: Compile and run flyer tests\n        if: github.event_name != 'pull_request'/);
  assert.match(flyer, /name: Verify shared Android test coverage\n        if: github.event_name == 'pull_request'/);
  assert.match(workflow, /- "supabase\/\*\*"/);
  assert.match(workflow, /firestore-budget.yml/);
  assert.match(workflow, /flyer-validation.yml/);
  assert.doesNotMatch(readFileSync('.github/workflows/branch-apk.yml', 'utf8'), /cache: gradle/);
});
test('PR and main run one test task and require new passing JUnit evidence', () => {
  const root = mkdtempSync(join(tmpdir(), 'nrd-ci-'));
  try {
    mkdirSync(join(root, '.github/ci'), { recursive: true });
    copyFileSync('.github/ci/android-test-filters.txt', join(root, '.github/ci/android-test-filters.txt'));
    const fakeGradle = [
      '#!/usr/bin/env bash',
      'printf "%s\\n" "$@"',
      'path=app/build/test-results/testDebugUnitTest',
      'if [[ "$FIXTURE_RESULT" != missing ]]; then',
      '  mkdir -p "$path"',
      '  printf \'<testsuite tests="1" failures="%s" errors="0" skipped="%s"/>\\n\' "$FIXTURE_FAILURES" "$FIXTURE_SKIPPED" > "$path/TEST-Fixture.xml"',
      'fi',
    ].join('\n') + '\n';
    writeFileSync(join(root, 'gradlew'), fakeGradle); chmodSync(join(root, 'gradlew'), 0o755);
    const execute = (mode, fixture = {}) => spawnSync('bash', [join(process.cwd(), 'scripts/ci/android-checks.sh'), mode],
      { cwd: root, env: { ...process.env, FIXTURE_FAILURES: '0', FIXTURE_SKIPPED: '0', ...fixture }, encoding: 'utf8' });
    for (const mode of ['pr', 'main']) {
      const r = execute(mode);
      assert.equal(r.status, 0, r.stderr);
      const args = r.stdout.trim().split('\n');
      assert.equal(args[0], 'testDebugUnitTest');
      assert.equal(args.filter(a => a === '--tests').length, filters.length);
      assert.equal(args.includes('assembleDebug'), false);
      assert.match(r.stdout, /Android regression verified: 1 passed/);
      assert.equal(args.includes('assembleRelease'), false);
    }
    for (const fixture of [{ FIXTURE_RESULT: 'missing' }, { FIXTURE_SKIPPED: '1' }, { FIXTURE_FAILURES: '1' }])
      assert.equal(execute('main', fixture).status, 1);
    assert.equal(execute('unknown').status, 2);
  } finally { rmSync(root, { recursive: true, force: true }); }
});

test('only the rate-limited test runtime uses the official mirror', () => {
  const init = readFileSync('scripts/ci/android-test-repositories.init.gradle', 'utf8');
  const runner = readFileSync('scripts/ci/android-checks.sh', 'utf8');
  assert.match(init, /https:\/\/maven-central\.storage-download\.googleapis\.com\/maven2\//);
  assert.ok(init.includes("includeVersion('org.robolectric', 'nativeruntime-dist-compat', '1.0.18')"));
  assert.match(init, /exclusiveContent/);
  assert.doesNotMatch(init, /include(Group|Module)\(/);
  assert.match(runner, /GITHUB_ACTIONS[\s\S]*--init-script scripts\/ci\/android-test-repositories\.init\.gradle/);
  assert.doesNotMatch(jobs.package, /android-checks\.sh|android-test-repositories/);
});

test('quota outage warns while unexpected notification failures still block publication', () => {
  const live = jobs.checks.slice(jobs.checks.indexOf('name: Verify live installation notification server'), jobs.checks.indexOf('name: Verify committed Gradle wrapper'));
  assert.match(live, /\[ "\$STATUS" = "402" \]/);
  assert.match(live, /if \[ "\$STATUS" != "200" \][\s\S]*?exit 1/);
  const notify = jobs.build.slice(jobs.build.indexOf('name: Notify Mestre about new release'));
  assert.match(notify, /\[ "\$STATUS" = "402" \]/);
  assert.match(notify, /elif \[ "\$STATUS" -lt 200 \][\s\S]*?exit 1/);
  const security = readFileSync('.github/workflows/acp-security.yml', 'utf8');
  assert.match(security, /if status == 402:[\s\S]*?raise SystemExit\(0\)[\s\S]*?assert status == 401/);
});

test('remote appearance publication never requires an APK by itself', () => {
  const remote = '.github/workflows/nrd-appearance-drive-20261109.yml';
  assert.deepEqual(classify([remote]), { android: false, rules: false });
  assert.deepEqual(classify([remote, 'firestore.rules']), { android: false, rules: true });
  for (const app of ['app/src/main/java/Home.kt', 'app/src/main/res/drawable/banner.png', '.github/workflows/main.yml', 'unknown/file'])
    assert.equal(classify([remote, app]).android, true, app);
  assert.deepEqual(classify([remote], true), { android: true, rules: true });
  const push = workflow.split('  pull_request:')[0];
  assert.ok(push.includes('paths-ignore:'));
  assert.ok(push.includes('      - "' + remote + '"'));
  const publisher = readFileSync(remote, 'utf8');
  assert.ok(publisher.includes(remote));
  assert.doesNotMatch(publisher, /gradlew|assembleRelease|action-gh-release/);
});

test('SDK 37 validation is opt-in and cannot publish a signed release', () => {
  const app = readFileSync('app/build.gradle.kts', 'utf8');
  const probe = readFileSync('.github/workflows/android-modern-validation.yml', 'utf8');
  assert.match(app, /gradleProperty\("nrdAndroid17Test"\)\.orNull == "true"/);
  assert.match(app, /compileSdk \{ version = release\(36\) \{ minorApiLevel = 1 \} \}/);
  assert.match(app, /minSdk = 24/);
  assert.match(app, /targetSdk = if \(nrdAndroid17Test\) 37 else 36/);
  assert.match(app, /beforeVariants\(selector\(\)\.withBuildType\("release"\)\) \{ variant ->\s*if \(nrdAndroid17Test\) variant.enable = false/);
  assert.match(probe, /-PnrdAndroid17Test=true testDebugUnitTest/);
  assert.match(probe, /contents: read/);
  assert.doesNotMatch(probe, /assembleRelease|KEYSTORE|gh-release|Deploy Firestore/);
});
