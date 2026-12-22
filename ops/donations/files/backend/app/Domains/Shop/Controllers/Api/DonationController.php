<?php

namespace App\Domains\Shop\Controllers\Api;

use App\Domains\Shop\Models\DonationOrder;
use App\Domains\Shop\Services\DonationDocuments;
use App\Domains\Shop\Services\DonationService;
use App\Domains\Shop\Services\DonationSettings;
use App\Http\Controllers\Controller;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Http\Response;
use Illuminate\Validation\Rule;

class DonationController extends Controller
{
    public function __construct(private DonationSettings $settings, private DonationService $service, private DonationDocuments $documents) {}

    public function index(Request $request): JsonResponse
    {
        $s = $this->settings->get();
        $user = auth('sanctum')->user();
        $admin = $user && in_array($user->role, ['admin', 'curator'], true);
        abort_unless($s['enabled'] || $admin, 404);

        return response()->json(['preview' => ! $s['enabled'], 'admin' => $admin, 'products' => $this->service->catalog(), 'documents_ready' => $this->settings->documentsReady($s), 'documents' => $this->settings->documentsReady($s) ? $this->documents->all($s) : null]);
    }

    public function document(string $slug): JsonResponse
    {
        $s = $this->settings->get();
        abort_unless($this->settings->documentsReady($s), 404);
        $docs = $this->documents->all($s);
        abort_unless(isset($docs[$slug]), 404);

        return response()->json($docs[$slug]);
    }

    public function checkout(Request $request): JsonResponse
    {
        $input = $request->validate(['rank' => ['required', Rule::in(array_keys(DonationSettings::PRICES))], 'email' => ['required', 'email', 'max:254'], 'accept_offer' => ['required', 'accepted'], 'accept_data' => ['required', 'accepted'], 'test' => ['sometimes', 'boolean']]);

        return response()->json($this->service->checkout($request->user(), $input), 201);
    }

    public function orders(Request $request): JsonResponse
    {
        return response()->json(['orders' => DonationOrder::where('user_id', $request->user()->id)->latest()->limit(30)->get()->map(fn ($order) => $this->service->present($order))]);
    }

    public function result(Request $request): Response
    {
        $input = $request->validate(['InvId' => ['required', 'integer', 'min:1'], 'OutSum' => ['required', 'string', 'max:24'], 'SignatureValue' => ['required', 'string', 'size:64'], 'Shp_order' => ['required', 'uuid'], 'Shp_mode' => ['required', Rule::in(['test', 'live'])]]);
        foreach ($request->all() as $key => $value) {
            if (str_starts_with($key, 'Shp_')) {
                $input[$key] = $value;
            }
        }
        $order = $this->service->settle($input);

        return response('OK'.$order->id, 200)->header('Content-Type', 'text/plain');
    }

    public function admin(): JsonResponse
    {
        return response()->json($this->settings->admin() + ['orders' => DonationOrder::latest()->limit(50)->get()->map(fn ($order) => $this->service->present($order) + ['user_id' => $order->user_id, 'invoice_id' => $order->id])]);
    }

    public function save(Request $request): JsonResponse
    {
        $rules = ['enabled' => 'sometimes|boolean', 'seller_name' => 'sometimes|nullable|string|max:160', 'seller_inn' => 'sometimes|nullable|regex:/^\d{12}$/D', 'seller_address' => 'sometimes|nullable|string|max:400', 'support_email' => 'sometimes|nullable|email|max:254', 'merchant_login' => 'sometimes|nullable|regex:/^[a-zA-Z0-9_.-]{1,100}$/D', 'prices' => 'sometimes|array:vip,mvp,mvp_plus,apex,legend'];
        foreach (['npd_confirmed', 'receipts_confirmed', 'provider_approved', 'legal_approved'] as $key) {
            $rules[$key] = 'sometimes|boolean';
        }
        foreach (DonationSettings::SECRETS as $key) {
            $rules[$key] = 'sometimes|nullable|string|max:200';
        }
        foreach (array_keys(DonationSettings::PRICES) as $rank) {
            $rules['prices.'.$rank] = 'required_with:prices|integer|min:100|max:10000000';
        }
        $input = $request->validate($rules);
        foreach (['seller_name', 'seller_inn', 'seller_address', 'support_email', 'merchant_login'] as $key) {
            if (array_key_exists($key, $input)) {
                $input[$key] ??= '';
            }
        }

        return response()->json($this->settings->save($input));
    }
}
