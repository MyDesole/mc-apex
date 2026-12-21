<?php

namespace App\Domains\Minecraft\Controllers\Api;

use App\Domains\Chat\Events\MessageSent;
use App\Domains\Chat\Models\Conversation;
use App\Domains\Chat\Models\ConversationParticipant;
use App\Domains\Chat\Models\MessageAttachment;
use App\Domains\Chat\Services\ChatService;
use App\Domains\Users\Models\User;
use App\Http\Controllers\Controller;
use App\Support\Broadcasting\SafeBroadcast;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Cache;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Storage;

class LauncherDiagnosticController extends Controller
{
    public function __invoke(Request $request, ChatService $chat): JsonResponse
    {
        $data = $request->validate(['report_id' => 'required|uuid', 'report' => 'required|string|max:220000', 'launcher_version' => 'required|string|max:20|regex:/^\d+\.\d+\.\d+$/', 'expected_user_id' => 'required|integer']);
        abort_unless($data['expected_user_id'] === $request->user()->id, 409, 'Аккаунт изменился');
        abort_if(strlen($data['report']) > 220000, 422, 'Отчёт слишком большой');
        $developer = User::whereRaw('LOWER(username) = ?', ['mydesole'])->where('is_banned', false)->first();
        abort_unless($developer, 503, 'Аккаунт разработчика MyDesole сейчас недоступен');
        $path = 'launcher-diagnostics/'.$request->user()->id.'/'.$data['report_id'].'.txt';

        return Cache::lock('diagnostic:'.$request->user()->id.':'.$data['report_id'], 20)->block(5, function () use ($request, $data, $chat, $developer, $path): JsonResponse {
            $existing = MessageAttachment::where('user_id', $request->user()->id)->where('path', $path)->whereNotNull('message_id')->first();
            if ($existing) {
                return response()->json(['sent' => true, 'recipient' => 'MyDesole', 'conversation_id' => $existing->message->conversation_id, 'report_id' => $data['report_id']]);
            }
            $report = preg_replace('/Bearer\s+[^\s",;]+/i', 'Bearer [скрыто]', $data['report']);
            $text = preg_replace('/(Bearer\s+|(?:access[_-]?token|refresh[_-]?token|password|authorization|cookie|apex_bridge_token)["\s:=]+)[^\s",;]+/i', '$1[скрыто]', $report);
            abort_unless(Storage::disk('local')->put($path, $text), 503, 'Не удалось сохранить лог. Повторите отправку позже.');
            try {
                $message = DB::transaction(function () use ($request, $data, $chat, $developer, $path, $text) {
                    $me = $request->user();
                    if ($developer->id === $me->id) {
                        $conversation = Conversation::findOrCreateDirect($me->id, $me->id);
                        $conversation->update(['title' => 'Логи клиента']);
                        ConversationParticipant::firstOrCreate(['conversation_id' => $conversation->id, 'user_id' => $me->id]);
                    } else {
                        $conversation = $chat->startDirect($me, $developer->id);
                    }
                    $attachment = MessageAttachment::create(['user_id' => $me->id, 'path' => $path, 'original_name' => 'APEX-'.$data['launcher_version'].'-'.$data['report_id'].'.txt', 'mime' => 'text/plain', 'size' => strlen($text), 'is_image' => false]);

                    return $chat->send($conversation, $me, 'Отчёт об ошибке APEX Client '.$data['launcher_version'], attachmentIds: [$attachment->id]);
                });
            } catch (\Throwable $error) {
                Storage::disk('local')->delete($path);
                throw $error;
            }
            SafeBroadcast::send(new MessageSent($message), toOthers: false);

            return response()->json(['sent' => true, 'recipient' => 'MyDesole', 'conversation_id' => $message->conversation_id, 'report_id' => $data['report_id']]);
        });
    }
}
