<?php

namespace App\Domains\Shop\Models;

use Illuminate\Database\Eloquent\Model;

class DonationOrder extends Model
{
    protected $guarded = ['id'];

    protected $hidden = ['payment_secret', 'legal_snapshot', 'email'];

    protected function casts(): array
    {
        return ['is_test' => 'boolean', 'legal_snapshot' => 'array', 'payment_secret' => 'encrypted', 'accepted_at' => 'datetime', 'paid_at' => 'datetime', 'fulfilled_at' => 'datetime'];
    }
}
