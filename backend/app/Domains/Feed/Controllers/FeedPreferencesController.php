<?php

namespace App\Domains\Feed\Controllers;

use App\Domains\Clan\Models\Clan;
use App\Domains\Feed\Models\FeedPost;
use App\Domains\Feed\Services\FeedPreferences;
use App\Domains\Users\Models\User;
use App\Http\Controllers\Controller;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;
use Illuminate\Validation\Rule;

class FeedPreferencesController extends Controller
{
    public function index(Request $request): JsonResponse
    {
        $rows = DB::table('feed_preferences')->where('user_id', $request->user()->id)->whereIn('kind', ['hide_user', 'hide_clan'])->latest('id')->get();
        $users = User::whereIn('id', $rows->where('kind', 'hide_user')->pluck('target_id'))->pluck('username', 'id');
        $clans = Clan::whereIn('id', $rows->where('kind', 'hide_clan')->pluck('target_id'))->pluck('name', 'id');

        return response()->json(['hidden' => $rows->map(fn ($row) => ['kind' => $row->kind, 'target_id' => $row->target_id,
            'name' => ($row->kind === 'hide_user' ? $users : $clans)[$row->target_id] ?? 'Удалённый автор'])->values()]);
    }

    public function update(Request $request): JsonResponse
    {
        $data = $request->validate(['kind' => ['required', Rule::in(FeedPreferences::KINDS)], 'target_id' => ['required', 'integer', 'min:1']]);
        $kind = $data['kind'];
        $id = (int) $data['target_id'];
        // Removal remains available after an author or post was deleted.
        if ($request->isMethod('DELETE')) {
            DB::table('feed_preferences')->where('user_id', $request->user()->id)->where('kind', $kind)->where('target_id', $id)->delete();
        } else {
            if (str_ends_with($kind, '_user')) {
                User::findOrFail($id);
                abort_if($id === (int) $request->user()->id, 422, 'Нельзя подписаться на себя или скрыть себя.');
            } elseif (str_ends_with($kind, '_clan')) {
                Clan::where('is_banned', false)->findOrFail($id);
            } else {
                FeedPost::visible()->findOrFail($id);
            }
            DB::table('feed_preferences')->insertOrIgnore(['user_id' => $request->user()->id, 'kind' => $kind, 'target_id' => $id, 'created_at' => now()]);
        }

        return response()->json(['ok' => true]);
    }
}
