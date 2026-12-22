<?php

namespace App\Domains\Tiers\Requests\TierTest;

use App\Http\Requests\BaseFormRequest;

class CreateTierTestRequest extends BaseFormRequest
{
    protected function prepareForValidation(): void
    {
        parent::prepareForValidation();
        if (is_array($this->input('servers'))) {
            $presets=['apexpvp'=>'ApexPvP','minemen club'=>'Minemen Club','agerapvp'=>'AgeraPvP','mineblaze'=>'MineBlaze'];
            $this->merge(['servers'=>array_map(function ($server) use ($presets) {
                if (!is_string($server)) return $server;
                $server=trim($server);
                return $presets[mb_strtolower($server)] ?? $server;
            },$this->input('servers'))]);
        }
    }

    public function rules(): array
    {
        return [
            'mode' => ['required', 'in:pvp,bedwars'],
            'expected_tier' => ['nullable', 'in:S+,S,A,B,C,D,E'],
            'contact_type' => ['required', 'in:discord,telegram'],
            'contact_value' => ['required', 'string', 'max:128'],
            'preferred_time' => ['required', 'string', 'max:128'],
            'notes' => ['nullable', 'string', 'max:1000'],
            'servers' => ['sometimes', 'array', 'min:1', 'max:3'],
            'servers.*' => ['required', 'string', 'max:80', 'distinct:ignore_case'],
        ];
    }

    public function attributes(): array
    {
        return [
            'contact_value' => 'контакт',
            'preferred_time' => 'удобное время',
            'servers' => 'серверы',
            'servers.*' => 'название сервера',
        ];
    }
}
