<?php

return [
    'discord' => [
        'bot_key' => env('DISCORD_BOT_KEY'),
        'punishments_enabled' => env('DISCORD_PUNISHMENTS_ENABLED', false),
    ],

    'launcher' => [
        'public_downloads' => env('LAUNCHER_PUBLIC_DOWNLOADS', false),
    ],

    /*
    |----------------------------------------------------------------------
    | Майнкрафт-сервер
    |----------------------------------------------------------------------
    |
    | Общий секрет: плагин присылает его в заголовке X-Minecraft-Server-Key.
    | Без него эндпоинты привязки и входа недоступны.
    */
    'minecraft' => [
        'server_key' => env('MINECRAFT_SERVER_KEY'),

        // Куда сайт стучится за статусом сервера (Server List Ping)
        'host' => env('MINECRAFT_SERVER_HOST'),
        'port' => (int) env('MINECRAFT_SERVER_PORT', 25565),

        // Адрес, который игроки вводят в Minecraft; по умолчанию — host
        'address' => env('MINECRAFT_SERVER_ADDRESS'),
    ],

    /*
    |--------------------------------------------------------------------------
    | Third Party Services
    |--------------------------------------------------------------------------
    |
    | This file is for storing the credentials for third party services such
    | as Resend, Postmark, AWS, and more. This file provides the de facto
    | location for this type of information, allowing packages to have
    | a conventional file to locate the various service credentials.
    |
    */

    /*
     * Игровой сервер (apevpvp.pro): доступ по ключу с прода.
     * Пути и адрес — здесь, а не в env() внутри сервиса: после
     * config:cache env() вне конфигов возвращает null.
     */
    'game_server' => [
        'host' => env('GAME_SERVER_HOST', '168.113.181.145'),
        'user' => env('GAME_SERVER_USER', 'root'),
        'key' => env('GAME_SERVER_KEY', storage_path('app/server/id_ed25519')),
        'known_hosts' => env('GAME_SERVER_KNOWN_HOSTS', '/etc/apex/minecraft_known_hosts'),
        'dir' => env('GAME_SERVER_DIR', '/opt/minecraft/server'),
    ],

    'postmark' => [
        'key' => env('POSTMARK_API_KEY'),
    ],

    'resend' => [
        'key' => env('RESEND_API_KEY'),
    ],

    'ses' => [
        'key' => env('AWS_ACCESS_KEY_ID'),
        'secret' => env('AWS_SECRET_ACCESS_KEY'),
        'region' => env('AWS_DEFAULT_REGION', 'us-east-1'),
    ],

    'slack' => [
        'notifications' => [
            'bot_user_oauth_token' => env('SLACK_BOT_USER_OAUTH_TOKEN'),
            'channel' => env('SLACK_BOT_USER_DEFAULT_CHANNEL'),
        ],
    ],

    'microsoft' => [
        'client_id' => env('MICROSOFT_CLIENT_ID'),
    ],

];
