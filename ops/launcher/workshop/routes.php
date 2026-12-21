Route::middleware(['auth:sanctum', 'not.banned'])->prefix('launcher/workshop')->controller(\App\Domains\Minecraft\Controllers\Api\WorkshopController::class)->group(function () {
    Route::get('/', 'index')->middleware('throttle:60,1');
    Route::get('/{project}', 'show')->whereUuid('project');
    Route::put('/{project}', 'save')->whereUuid('project')->middleware('throttle:30,1');
    Route::post('/{project}/submit', 'submit')->whereUuid('project')->middleware('throttle:5,1');
});
Route::post('/mod/workshop-models', [\App\Domains\Minecraft\Controllers\Api\WorkshopController::class, 'models'])->middleware('throttle:120,1');
Route::middleware(['auth:sanctum', 'not.banned', 'role:admin'])->prefix('admin/workshop')->controller(\App\Domains\Minecraft\Controllers\Api\WorkshopController::class)->group(function () {
    Route::get('/', 'queue');
    Route::put('/{submission}', 'review')->whereUuid('submission')->middleware('throttle:30,1');
});
