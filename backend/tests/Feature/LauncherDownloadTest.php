<?php

namespace Tests\Feature;

use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Tests\TestCase;

class LauncherDownloadTest extends TestCase
{
    use RefreshDatabase;

    private string $installer;

    protected function setUp(): void
    {
        parent::setUp();
        $directory = sys_get_temp_dir().'/apex-download-test-'.bin2hex(random_bytes(6));
        mkdir($directory);
        $this->installer = $directory.'/APEX-Launcher-Setup-0.7.0-x64.exe';
        file_put_contents($this->installer, 'test-installer');
        config(['services.launcher.installer_path' => $this->installer, 'services.launcher.public_downloads' => true]);
    }

    protected function tearDown(): void
    {
        @unlink($this->installer);
        @rmdir(dirname($this->installer));
        parent::tearDown();
    }

    public function test_hidden_release_has_no_public_download_or_stats(): void
    {
        config(['services.launcher.public_downloads' => false]);

        $this->get('/api/launcher/download')->assertNotFound();
        $this->getJson('/api/launcher/downloads')->assertNotFound();
        $this->assertDatabaseCount('launcher_downloads', 0);
    }

    public function test_download_redirects_and_deduplicates_quick_repeated_requests(): void
    {
        $this->get('/api/launcher/download')->assertRedirect('/launcher/releases/APEX-Launcher-Setup-0.7.0-x64.exe')->assertCookie('apex_launcher_visitor');
        $this->get('/api/launcher/download')->assertRedirect();
        $this->getJson('/api/launcher/downloads')->assertJson(['people' => 1, 'downloads' => 1]);
        $this->travel(11)->minutes();
        $this->get('/api/launcher/download')->assertRedirect();
        $this->getJson('/api/launcher/downloads')->assertJson(['people' => 1, 'downloads' => 2]);
        $this->assertSame('0.7.0', DB::table('launcher_downloads')->value('version'));
    }

    public function test_guest_download_is_merged_when_the_same_browser_signs_in(): void
    {
        $this->get('/api/launcher/download')->assertRedirect();
        $guest = DB::table('launcher_downloads')->value('visitor_hash');
        $user = User::factory()->create();
        $this->withUnencryptedCookie('apex_launcher_visitor', $guest)->actingAs($user)->get('/api/launcher/download')->assertRedirect();
        $this->getJson('/api/launcher/downloads')->assertJson(['people' => 1, 'downloads' => 1]);
        $this->assertDatabaseCount('launcher_downloads', 1);
        $this->assertSame($user->id, DB::table('launcher_downloads')->value('user_id'));
    }

    public function test_head_and_range_checks_do_not_count_as_downloads(): void
    {
        $this->head('/api/launcher/download')->assertRedirect();
        $this->withHeader('Range', 'bytes=100-')->get('/api/launcher/download')->assertRedirect();
        $this->assertDatabaseCount('launcher_downloads', 0);
    }

    public function test_missing_installer_is_not_counted(): void
    {
        config(['services.launcher.installer_path' => $this->installer.'.missing']);
        $this->getJson('/api/launcher/download')->assertServiceUnavailable();
        $this->assertDatabaseCount('launcher_downloads', 0);
    }

    public function test_accounts_are_unique_and_stats_are_restricted_to_staff(): void
    {
        $first = User::factory()->create();
        $second = User::factory()->create();
        $this->actingAs($first)->get('/api/launcher/download')->assertRedirect();
        $this->actingAs($second)->get('/api/launcher/download')->assertRedirect();
        $this->getJson('/api/launcher/downloads')->assertJson(['people' => 2, 'downloads' => 2]);
        $this->getJson('/api/admin/site-settings/launcher-downloads')->assertForbidden();
        $admin = User::factory()->create(['role' => 'admin']);
        $this->actingAs($admin)->getJson('/api/admin/site-settings/launcher-downloads')->assertOk()->assertJsonPath('people', 2)->assertJsonPath('versions.0.version', '0.7.0');
    }
}
