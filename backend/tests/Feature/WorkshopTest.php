<?php

namespace Tests\Feature;

use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Str;
use Tests\TestCase;

class WorkshopTest extends TestCase
{
    use RefreshDatabase;

    private function document(): array
    {
        return ['version' => 1, 'category' => 'hat', 'parts' => [['id' => 'crown', 'name' => 'Корона', 'anchor' => 'head', 'position' => [0, -9, 0], 'size' => [9, 2, 9], 'rotation' => [0, 0, 0], 'color' => '#bba0ed', 'opacity' => 1, 'animation' => ['axis' => 1, 'amplitude' => 10, 'period' => 3, 'phase' => 0]]], 'emitters' => []];
    }

    public function test_animation_keys_round_trip_and_reject_duplicate_times(): void
    {
        $doc = $this->document();
        $key = ['t' => 0, 'ease' => 'smooth', 'position' => [1, 0, 0], 'rotation' => [0, 1, 0], 'size' => [1, 2, 1]];
        $doc['parts'][0]['animation']['keys'] = [$key, [...$key, 't' => 0.5]];
        $url = '/api/launcher/workshop/'.Str::uuid();
        $this->actingAs(User::factory()->create())->putJson($url, ['title' => 'Loop', 'revision' => 0, 'document' => $doc])->assertOk();
        $this->getJson($url)->assertJsonPath('project.document.parts.0.animation.keys.1.t', 0.5);
        $doc['parts'][0]['animation']['keys'][1]['t'] = 0;
        $this->putJson($url, ['title' => 'Loop', 'revision' => 1, 'document' => $doc])->assertUnprocessable();
    }

    public function test_animated_texture_round_trip_rejects_bad_pixels_and_unknown_references(): void
    {
        $author = User::factory()->create();
        $document = $this->document();
        $document['textures'] = [['id' => 'sample', 'name' => 'sample.gif', 'width' => 1, 'height' => 1, 'frames' => [['duration' => 100, 'pixels' => base64_encode("\xff\x00\x00\xff")], ['duration' => 200, 'pixels' => base64_encode("\x00\xff\x00\xff")]]]];
        $document['parts'][0]['surface'] = ['texture' => 'sample', 'mode' => 'face', 'offset' => [0, 0], 'repeat' => [1, 1], 'speed' => 1];
        $id = (string) Str::uuid();
        $this->actingAs($author)->putJson('/api/launcher/workshop/'.$id, ['title' => 'GIF', 'revision' => 0, 'document' => $document])->assertOk()->assertJsonCount(2, 'project.document.textures.0.frames');
        $this->getJson('/api/launcher/workshop/'.$id)->assertJsonPath('project.document.parts.0.surface.texture', 'sample');
        $document['textures'][0]['frames'][0]['pixels'] = 'AAAA';
        $this->putJson('/api/launcher/workshop/'.$id, ['title' => 'GIF', 'revision' => 1, 'document' => $document])->assertUnprocessable();
        $document['textures'][0]['frames'][0]['pixels'] = '/wAA/w==';
        $document['parts'][0]['surface']['texture'] = 'missing';
        $this->putJson('/api/launcher/workshop/'.$id, ['title' => 'GIF', 'revision' => 1, 'document' => $document])->assertUnprocessable();
        $this->getJson('/api/launcher/workshop/'.$id)->assertJsonPath('project.revision', 1);
    }

    public function test_custom_concave_contours_and_hinges_survive_saving(): void
    {
        $author = User::factory()->create();
        $doc = $this->document();
        $doc['parts'][0]['shape'] = ['type' => 'polygon', 'points' => [[-.5, -.5], [.5, -.5], [.5, .5], [0, 0], [-.5, .5]]];
        $doc['parts'][0]['pivot'] = [-3, 1, 0];
        $doc['parts'][0]['group'] = 'Левое крыло';
        $id = (string) Str::uuid();
        $this->actingAs($author)->putJson('/api/launcher/workshop/'.$id, ['title' => 'Контур', 'revision' => 0, 'document' => $doc])->assertOk()->assertJsonPath('project.document.version', 3)->assertJsonCount(5, 'project.document.parts.0.shape.points')->assertJsonPath('project.document.parts.0.group', 'Левое крыло');
        $doc['parts'][0]['shape']['points'] = [[-.5, -.5], [.5, .5], [-.5, .5], [.5, -.5]];
        $this->putJson('/api/launcher/workshop/'.$id, ['title' => 'Контур', 'revision' => 1, 'document' => $doc])->assertUnprocessable();
        $this->getJson('/api/launcher/workshop/'.$id)->assertJsonPath('project.revision', 1);
    }

    public function test_private_projects_reject_conflicts_and_invalid_geometry(): void
    {
        $author = User::factory()->create();
        $id = (string) Str::uuid();
        $payload = ['title' => 'Корона', 'revision' => 0, 'document' => $this->document()];
        $this->actingAs($author)->putJson('/api/launcher/workshop/'.$id, $payload)->assertOk()->assertJsonPath('project.revision', 1);
        $this->putJson('/api/launcher/workshop/'.$id, $payload)->assertConflict();
        $payload['revision'] = 1;
        $this->putJson('/api/launcher/workshop/'.$id, $payload + ['expected_user_id' => $author->id + 1])->assertConflict();
        $this->getJson('/api/launcher/workshop/'.$id)->assertJsonPath('project.revision', 1);
        $other = User::factory()->create();
        $this->actingAs($other)->getJson('/api/launcher/workshop')->assertJsonCount(0, 'projects');
        $this->getJson('/api/launcher/workshop/'.$id)->assertNotFound();
        $this->putJson('/api/launcher/workshop/'.$id, $payload)->assertNotFound();
        $payload['document']['parts'][0]['size'][0] = -1;
        $this->putJson('/api/launcher/workshop/'.Str::uuid(), $payload)->assertUnprocessable();
    }

    public function test_moderation_snapshot_and_thirty_percent_royalty_are_immutable_and_idempotent(): void
    {
        $author = User::factory()->create(['apex_coins' => 0]);
        $admin = User::factory()->create(['role' => 'admin']);
        $buyer = User::factory()->create(['apex_coins' => 1000000]);
        $id = (string) Str::uuid();
        $this->actingAs($author)->putJson('/api/launcher/workshop/'.$id, ['title' => 'Корона', 'revision' => 0, 'document' => $this->document()])->assertOk();
        $this->postJson('/api/launcher/workshop/'.$id.'/submit', ['expected_revision' => 0])->assertConflict();
        $submission = $this->postJson('/api/launcher/workshop/'.$id.'/submit', ['expected_revision' => 1])->assertOk()->json('id');
        $this->postJson('/api/launcher/workshop/'.$id.'/submit')->assertOk()->assertJsonPath('id', $submission);
        $slug = 'ws_'.str_replace('-', '', $submission);
        $this->postJson('/api/mod/workshop-models', ['slugs' => [$slug]])->assertJsonMissingPath('models.'.$slug);
        $this->putJson('/api/admin/workshop/'.$submission, ['status' => 'approved', 'price' => 100001])->assertForbidden();
        $this->actingAs($admin)->putJson('/api/admin/workshop/'.$submission, ['status' => 'approved', 'price' => 100001])->assertOk();
        $this->putJson('/api/admin/workshop/'.$submission, ['status' => 'rejected'])->assertConflict();
        $doc = $this->document();
        $doc['parts'][0]['color'] = '#ff0000';
        $this->actingAs($author)->putJson('/api/launcher/workshop/'.$id, ['title' => 'Изменено', 'revision' => 1, 'document' => $doc])->assertOk();
        $this->postJson('/api/mod/workshop-models', ['slugs' => [$slug]])->assertJsonPath('models.'.$slug.'.parts.0.color', '#bba0ed');
        $this->actingAs($buyer)->postJson('/api/launcher/cosmetics/purchase', ['slug' => $slug, 'expected_price' => 100001])->assertOk()->assertJsonPath('balance', 899999);
        $this->postJson('/api/launcher/cosmetics/purchase', ['slug' => $slug, 'expected_price' => 100001])->assertOk()->assertJsonPath('balance', 899999);
        $this->assertSame(30000, (int) $author->fresh()->apex_coins);
        $this->assertDatabaseCount('cosmetic_sales', 1);
        $this->assertDatabaseHas('coin_transactions', ['user_id' => $author->id, 'amount' => 30000, 'source' => 'workshop_sale']);
        $this->actingAs($author)->getJson('/api/launcher/workshop')->assertJsonPath('earned', 30000)->assertJsonPath('sales', 1);
        $this->postJson('/api/launcher/cosmetics/purchase', ['slug' => $slug, 'expected_price' => 100001])->assertOk()->assertJsonPath('balance', 30000);
        $poor = User::factory()->create(['apex_coins' => 1]);
        $this->actingAs($poor)->postJson('/api/launcher/cosmetics/purchase', ['slug' => $slug, 'expected_price' => 100001])->assertUnprocessable();
        $this->assertDatabaseCount('cosmetic_sales', 1);
        $this->assertSame(30000, (int) $author->fresh()->apex_coins);
    }

    public function test_deleting_a_draft_withdraws_pending_work_and_placeholder_titles_cannot_be_submitted(): void
    {
        $author = User::factory()->create();
        $url = '/api/launcher/workshop/'.Str::uuid();
        $this->actingAs($author)->putJson($url, ['title' => 'Новая работа', 'revision' => 0, 'document' => $this->document()])->assertOk();
        $this->postJson($url.'/submit')->assertUnprocessable();
        $this->putJson($url, ['title' => 'Снежная корона', 'revision' => 1, 'document' => $this->document()])->assertOk();
        $submission = $this->postJson($url.'/submit')->assertOk()->json('id');
        $this->deleteJson($url, ['expected_user_id' => $author->id, 'expected_revision' => 1])->assertConflict();
        $this->deleteJson($url, ['expected_user_id' => $author->id, 'expected_revision' => 2])->assertOk();
        $this->getJson($url)->assertNotFound();
        $this->assertDatabaseHas('cosmetic_submissions', ['id' => $submission, 'status' => 'withdrawn']);
    }

    public function test_admin_removal_stops_sales_and_keeps_existing_cosmetics(): void
    {
        $author = User::factory()->create();
        $admin = User::factory()->create(['role' => 'admin']);
        $buyer = User::factory()->create(['apex_coins' => 100000]);
        $newBuyer = User::factory()->create(['apex_coins' => 100000]);
        $url = '/api/launcher/workshop/'.Str::uuid();
        $this->actingAs($author)->putJson($url, ['title' => 'Корона', 'revision' => 0, 'document' => $this->document()])->assertOk();
        $id = $this->postJson($url.'/submit')->assertOk()->json('id');
        $moderation = '/api/admin/workshop/'.$id;
        $slug = 'ws_'.str_replace('-', '', $id);
        $purchase = ['slug' => $slug, 'expected_price' => 10000];

        $this->deleteJson($moderation)->assertForbidden();
        $this->actingAs($admin)->deleteJson($moderation)->assertConflict();
        $this->putJson($moderation, ['status' => 'approved', 'price' => 10000])->assertOk();
        $this->actingAs($buyer)->postJson('/api/launcher/cosmetics/purchase', $purchase)->assertOk();
        $this->actingAs($admin)->deleteJson($moderation)->assertOk();
        $this->deleteJson($moderation)->assertOk();

        $this->actingAs($newBuyer)->postJson('/api/launcher/cosmetics/purchase', $purchase)->assertNotFound();
        $this->assertSame(100000, (int) $newBuyer->fresh()->apex_coins);
        $this->assertDatabaseCount('cosmetic_sales', 1);
        $this->assertDatabaseHas('client_cosmetics', ['user_id' => $buyer->id, 'slug' => $slug]);
        $this->postJson('/api/mod/workshop-models', ['slugs' => [$slug]])->assertJsonPath('models.'.$slug.'.category', 'hat');
    }
}
