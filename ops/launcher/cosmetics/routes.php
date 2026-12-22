Route::middleware(['auth:sanctum', 'not.banned'])->prefix('launcher/cosmetics')->controller(\App\Domains\Minecraft\Controllers\Api\ClientCosmeticController::class)->group(function () {
    Route::get('/', 'index');
    Route::post('/purchase', 'purchase')->middleware('throttle:10,1');
    Route::put('/equip', 'equip')->middleware('throttle:30,1');
    Route::post('/heartbeat', 'heartbeat')->middleware('throttle:10,1');
});
Route::post('/mod/client-players', [\App\Domains\Minecraft\Controllers\Api\ClientCosmeticController::class, 'players'])->middleware('throttle:120,1');
