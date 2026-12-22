Route::get('/launcher/auth-config', [\App\Domains\Minecraft\Controllers\Api\LauncherAccountController::class, 'config'])->middleware('throttle:120,1');
Route::post('/launcher/accounts/microsoft-link', [\App\Domains\Minecraft\Controllers\Api\LauncherAccountController::class, 'linkMicrosoft'])->middleware(['auth:sanctum', 'not.banned', 'throttle:10,1']);
Route::post('/launcher/accounts/nickname', [\App\Domains\Minecraft\Controllers\Api\LauncherAccountController::class, 'linkNickname'])->middleware(['auth:sanctum', 'not.banned', 'throttle:10,1']);
