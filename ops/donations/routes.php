use App\Domains\Shop\Controllers\Api\DonationController;
// Paid statuses are separate from the existing ApexCoin shop.
Route::get('/donate', [DonationController::class, 'index']);
Route::get('/donate/documents/{slug}', [DonationController::class, 'document']);
Route::post('/donate/robokassa/result', [DonationController::class, 'result'])->middleware('throttle:600,1');
Route::middleware(['auth:sanctum', 'not.banned'])->group(function () {
    Route::post('/donate/checkout', [DonationController::class, 'checkout'])->middleware('throttle:6,1');
    Route::get('/donate/orders', [DonationController::class, 'orders']);
    Route::middleware('role:admin')->prefix('admin/donate')->group(function () {
        Route::get('/', [DonationController::class, 'admin']);
        Route::put('/', [DonationController::class, 'save']);
    });
});
