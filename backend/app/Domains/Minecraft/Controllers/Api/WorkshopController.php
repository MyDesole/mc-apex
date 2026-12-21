<?php

namespace App\Domains\Minecraft\Controllers\Api;

use App\Domains\Minecraft\Services\WorkshopDocument;
use App\Http\Controllers\Controller;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Illuminate\Validation\Rule;

class WorkshopController extends Controller
{
    public function index(Request $request): JsonResponse
    {
        $projects = DB::table('cosmetic_projects')->where('user_id', $request->user()->id)->whereNull('deleted_at')->orderByDesc('updated_at')->get(['id', 'title', 'category', 'revision', 'updated_at']);
        $submissions = DB::table('cosmetic_submissions')->where('user_id', $request->user()->id)->orderByDesc('created_at')->get(['id', 'project_id', 'title', 'status', 'price', 'note', 'slug', 'author_percent', 'created_at']);
        $sales = DB::table('cosmetic_sales')->where('author_id', $request->user()->id);

        return response()->json(['projects' => $projects, 'submissions' => $submissions, 'author_percent' => 30, 'sales' => (clone $sales)->count(), 'earned' => (int) $sales->sum('royalty')]);
    }

    public function show(Request $request, string $project): JsonResponse
    {
        $row = DB::table('cosmetic_projects')->where('id', $project)->where('user_id', $request->user()->id)->whereNull('deleted_at')->first();
        abort_unless($row, 404);

        return response()->json(['project' => $this->decode($row)]);
    }

    public function save(Request $request, string $project): JsonResponse
    {
        abort_if($request->has('expected_user_id') && (int) $request->input('expected_user_id') !== $request->user()->id, 409, 'Аккаунт изменился');
        $data = $request->validate(['title' => 'required|string|max:80', 'revision' => 'required|integer|min:0', 'document' => 'required|array']);
        $document = WorkshopDocument::validate($data['document']);
        $result = DB::transaction(function () use ($request, $project, $data, $document) {
            DB::table('users')->where('id', $request->user()->id)->lockForUpdate()->first();
            $row = DB::table('cosmetic_projects')->where('id', $project)->lockForUpdate()->first();
            abort_if($row && ($row->user_id !== $request->user()->id || $row->deleted_at !== null), 404);
            abort_if(($row?->revision ?? 0) !== $data['revision'], 409, 'Проект изменён в другом редакторе. Загрузите свежую версию.');
            abort_if(! $row && DB::table('cosmetic_projects')->where('user_id', $request->user()->id)->whereNull('deleted_at')->count() >= 50, 422, 'Можно сохранить до 50 проектов');
            $values = ['title' => $data['title'], 'category' => $document['category'], 'document' => json_encode($document), 'revision' => $data['revision'] + 1, 'updated_at' => now()];
            if ($row) {
                DB::table('cosmetic_projects')->where('id', $project)->update($values);
            } else {
                DB::table('cosmetic_projects')->insert($values + ['id' => $project, 'user_id' => $request->user()->id, 'created_at' => now()]);
            }

            return $this->decode(DB::table('cosmetic_projects')->where('id', $project)->first());
        });

        return response()->json(['project' => $result]);
    }

    public function destroy(Request $request, string $project): JsonResponse
    {
        $data = $request->validate(['expected_revision' => 'required|integer|min:1', 'expected_user_id' => 'required|integer']);
        abort_if((int) $data['expected_user_id'] !== $request->user()->id, 409, 'Аккаунт изменился');

        DB::transaction(function () use ($request, $project, $data): void {
            DB::table('users')->where('id', $request->user()->id)->lockForUpdate()->first();
            $row = DB::table('cosmetic_projects')->where('id', $project)->where('user_id', $request->user()->id)->lockForUpdate()->first();
            if (! $row || $row->deleted_at !== null) {
                return;
            }

            abort_if((int) $data['expected_revision'] !== $row->revision, 409, 'Проект изменился. Загрузите свежую версию.');
            DB::table('cosmetic_submissions')->where('project_id', $project)->where('status', 'pending')->update(['status' => 'withdrawn', 'updated_at' => now()]);
            DB::table('cosmetic_projects')->where('id', $project)->update(['deleted_at' => now(), 'updated_at' => now()]);
        });

        return response()->json(['ok' => true]);
    }

    public function submit(Request $request, string $project): JsonResponse
    {
        abort_if($request->has('expected_user_id') && (int) $request->input('expected_user_id') !== $request->user()->id, 409, 'Аккаунт изменился');
        $submission = DB::transaction(function () use ($request, $project) {
            $row = DB::table('cosmetic_projects')->where('id', $project)->where('user_id', $request->user()->id)->lockForUpdate()->first();
            abort_unless($row && $row->deleted_at === null, 404);
            abort_if($request->has('expected_revision') && $request->integer('expected_revision') !== $row->revision, 409, 'Проект изменился. Сохраните его ещё раз.');
            $title = trim($row->title);
            abort_if($title === '' || in_array(mb_strtolower($title), ['новая работа', 'new project'], true), 422, 'Введите название работы перед отправкой на модерацию.');

            $pending = DB::table('cosmetic_submissions')->where('project_id', $project)->where('status', 'pending')->first();
            if ($pending) {
                abort_unless($pending->title === $row->title && json_decode($pending->document, true) == json_decode($row->document, true), 422, 'Предыдущая версия уже на модерации. Дождитесь решения.');

                return $pending->id;
            }
            $id = (string) Str::uuid();
            DB::table('cosmetic_submissions')->insert(['id' => $id, 'project_id' => $project, 'user_id' => $row->user_id, 'title' => $row->title, 'category' => $row->category, 'document' => $row->document, 'slug' => 'ws_'.str_replace('-', '', $id), 'status' => 'pending', 'author_percent' => 30, 'created_at' => now(), 'updated_at' => now()]);

            return $id;
        });

        return response()->json(['id' => $submission]);
    }

    public function models(Request $request): JsonResponse
    {
        $data = $request->validate(['slugs' => 'required|array|max:80', 'slugs.*' => 'required|string|regex:/^ws_[a-f0-9]{32}$/']);

        return response()->json(['models' => DB::table('cosmetic_submissions')->whereIn('status', ['approved', 'archived'])->whereIn('slug', $data['slugs'])->get(['slug', 'document'])->mapWithKeys(fn ($row) => [$row->slug => json_decode($row->document, true)])]);
    }

    public function queue(): JsonResponse
    {
        return response()->json(['submissions' => DB::table('cosmetic_submissions')->join('users', 'users.id', '=', 'cosmetic_submissions.user_id')->where('cosmetic_submissions.status', '!=', 'archived')->orderByDesc('cosmetic_submissions.created_at')->limit(100)->get(['cosmetic_submissions.*', 'users.username as author'])->map(fn ($row) => $this->decode($row))]);
    }

    public function review(Request $request, string $submission): JsonResponse
    {
        $data = $request->validate(['status' => ['required', Rule::in(['approved', 'rejected'])], 'price' => 'required_if:status,approved|integer|min:10000|max:10000000', 'note' => 'nullable|string|max:2000']);
        DB::transaction(function () use ($request, $submission, $data): void {
            $row = DB::table('cosmetic_submissions')->where('id', $submission)->lockForUpdate()->first();
            abort_unless($row, 404);
            abort_unless($row->status === 'pending', 409, 'Решение уже принято');
            abort_if($row->user_id === $request->user()->id, 422, 'Свою работу должен проверить другой модератор');
            DB::table('cosmetic_submissions')->where('id', $submission)->update(['status' => $data['status'], 'price' => $data['status'] === 'approved' ? $data['price'] : null, 'note' => $data['note'] ?? null, 'reviewer_id' => $request->user()->id, 'updated_at' => now()]);
            if ($data['status'] === 'approved') {
                DB::table('client_cosmetics')->insertOrIgnore(['user_id' => $row->user_id, 'slug' => $row->slug, 'category' => $row->category, 'equipped' => false, 'created_at' => now(), 'updated_at' => now()]);
            }
        });

        return response()->json(['ok' => true]);
    }

    public function archive(string $submission): JsonResponse
    {
        DB::transaction(function () use ($submission): void {
            $work = DB::table('cosmetic_submissions')->where('id', $submission)->lockForUpdate()->first();
            abort_unless($work, 404);
            if ($work->status === 'archived') {
                return;
            }

            abort_unless($work->status === 'approved', 409, 'Снять с продажи можно только одобренную работу.');
            DB::table('cosmetic_submissions')->where('id', $submission)->update([
                'status' => 'archived',
                'updated_at' => now(),
            ]);
        });

        return response()->json(['ok' => true]);
    }

    private function decode(object $row): object
    {
        $row->document = json_decode($row->document, true);

        return $row;
    }
}
