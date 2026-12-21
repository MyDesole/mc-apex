<?php

namespace App\Domains\Minecraft\Services;

use Illuminate\Support\Facades\Validator;
use Illuminate\Validation\Rule;

class WorkshopDocument
{
    public static function validate(array $document): array
    {
        abort_if(strlen(json_encode($document, JSON_THROW_ON_ERROR)) > 480000, 422, 'Проект больше 480 КБ');
        $vector = ['required', 'array', 'size:3'];
        $rules = [
            'version' => ['required', 'integer', Rule::in([1, 2, 3])],
            'category' => ['required', Rule::in(['wings', 'hat', 'cape', 'aura'])],
            'parts' => ['present', 'array', 'max:256'],
            'parts.*' => ['array:id,name,anchor,position,size,rotation,color,opacity,animation,surface,shape,pivot,group'],
            'parts.*.id' => ['required', 'string', 'regex:/^[a-zA-Z0-9_-]{1,48}$/', 'distinct'],
            'parts.*.group' => ['sometimes', 'string', 'min:1', 'max:48'],
            'parts.*.name' => ['required', 'string', 'max:48'],
            'parts.*.anchor' => ['required', Rule::in(['head', 'body'])],
            'parts.*.position' => $vector,
            'parts.*.position.*' => ['required', 'numeric', 'between:-64,64'],
            'parts.*.size' => $vector,
            'parts.*.size.*' => ['required', 'numeric', 'between:0.1,48'],
            'parts.*.rotation' => $vector,
            'parts.*.rotation.*' => ['required', 'numeric', 'between:-360,360'],
            'parts.*.color' => ['required', 'regex:/^#[a-fA-F0-9]{6}$/'],
            'parts.*.opacity' => ['required', 'numeric', 'between:0.05,1'],
            'parts.*.animation' => ['required', 'array:axis,amplitude,period,phase,keys'],
            'parts.*.animation.keys' => ['sometimes', 'array', 'list', 'min:1', 'max:64'],
            'parts.*.animation.keys.*' => ['array:t,ease,position,rotation,size'],
            'parts.*.animation.keys.*.t' => ['required', 'numeric', 'between:0,0.999999'],
            'parts.*.animation.keys.*.ease' => ['required', Rule::in(['linear', 'smooth', 'hold'])],
            'parts.*.animation.keys.*.position' => ['required', 'array', 'list', 'size:3'],
            'parts.*.animation.keys.*.position.*' => ['required', 'numeric', 'between:-64,64'],
            'parts.*.animation.keys.*.rotation' => ['required', 'array', 'list', 'size:3'],
            'parts.*.animation.keys.*.rotation.*' => ['required', 'numeric', 'between:-360,360'],
            'parts.*.animation.keys.*.size' => ['required', 'array', 'list', 'size:3'],
            'parts.*.animation.keys.*.size.*' => ['required', 'numeric', 'between:0.1,48'],
            'parts.*.animation.axis' => ['required', 'integer', 'between:0,2'],
            'parts.*.animation.amplitude' => ['required', 'numeric', 'between:0,180'],
            'parts.*.animation.period' => ['required', 'numeric', 'between:0.25,60'],
            'parts.*.animation.phase' => ['required', 'numeric', 'between:-360,360'],
            'parts.*.pivot' => ['sometimes', 'array', 'size:3'],
            'parts.*.pivot.*' => ['numeric', 'between:-64,64'],
            'parts.*.shape' => ['sometimes', 'array:type,points'],
            'parts.*.shape.type' => ['required_with:parts.*.shape', Rule::in(['polygon'])],
            'parts.*.shape.points' => ['required_with:parts.*.shape', 'array', 'min:3', 'max:32'],
            'parts.*.shape.points.*' => ['required', 'array', 'size:2'],
            'parts.*.shape.points.*.*' => ['required', 'numeric', 'between:-0.5,0.5'],
            'parts.*.surface' => ['sometimes', 'array:texture,mode,offset,repeat,speed'],
            'parts.*.surface.texture' => ['required_with:parts.*.surface', 'string', 'max:48'],
            'parts.*.surface.mode' => ['required_with:parts.*.surface', Rule::in(['face', 'box'])],
            'parts.*.surface.offset' => ['required_with:parts.*.surface', 'array', 'size:2'],
            'parts.*.surface.offset.*' => ['numeric', 'between:-8,8'],
            'parts.*.surface.repeat' => ['required_with:parts.*.surface', 'array', 'size:2'],
            'parts.*.surface.repeat.*' => ['numeric', 'between:0.1,8'],
            'parts.*.surface.speed' => ['required_with:parts.*.surface', 'numeric', 'between:0.1,4'],
            'textures' => ['sometimes', 'array', 'max:4'],
            'textures.*' => ['array:id,name,width,height,frames'],
            'textures.*.id' => ['required', 'string', 'regex:/^[a-zA-Z0-9_-]{1,48}$/', 'distinct'],
            'textures.*.name' => ['required', 'string', 'max:64'],
            'textures.*.width' => ['required', 'integer', 'between:1,128'],
            'textures.*.height' => ['required', 'integer', 'between:1,128'],
            'textures.*.frames' => ['required', 'array', 'min:1', 'max:16'],
            'textures.*.frames.*' => ['array:duration,pixels'],
            'textures.*.frames.*.duration' => ['required', 'integer', 'between:20,60000'],
            'textures.*.frames.*.pixels' => ['required', 'string', 'max:87384', 'regex:/^[A-Za-z0-9+\/]*={0,2}$/'],
            'emitters' => ['present', 'array', 'max:8'],
            'emitters.*' => ['array:id,kind,color,count,radius,speed,position'],
            'emitters.*.id' => ['required', 'string', 'regex:/^[a-zA-Z0-9_-]{1,48}$/', 'distinct'],
            'emitters.*.kind' => ['required', Rule::in(['orbit', 'rise', 'snow', 'spark'])],
            'emitters.*.color' => ['required', 'regex:/^#[a-fA-F0-9]{6}$/'],
            'emitters.*.count' => ['required', 'integer', 'between:1,8'],
            'emitters.*.radius' => ['required', 'numeric', 'between:0,32'],
            'emitters.*.speed' => ['required', 'numeric', 'between:0.1,5'],
            'emitters.*.position' => $vector,
            'emitters.*.position.*' => ['required', 'numeric', 'between:-64,64'],
        ];
        $validated = Validator::make($document, $rules)->validate();

        $bytes = 0;
        $ids = [];
        foreach ($validated['textures'] ?? [] as $texture) {
            $ids[] = $texture['id'];
            $duration = 0;
            foreach ($texture['frames'] as $frame) {
                $pixels = base64_decode($frame['pixels'], true);
                abort_unless($pixels !== false && strlen($pixels) === $texture['width'] * $texture['height'] * 4, 422, 'Повреждённая текстура');
                $bytes += strlen($pixels);
                $duration += $frame['duration'];
            }
            abort_if($duration > 60000, 422, 'Анимация длиннее минуты');
        }
        abort_if($bytes > 262144, 422, 'Слишком много текстур');
        foreach ($validated['parts'] as $part) {
            $last = -1;
            foreach ($part['animation']['keys'] ?? [] as $key) {
                abort_if($key['t'] <= $last, 422, 'Кадры должны идти по порядку');
                $last = $key['t'];
            }
            abort_if(isset($part['shape']) && ! self::polygon($part['shape']['points']), 422, 'Контур пересекает себя или слишком мал');
            if (isset($part['shape']) || isset($part['pivot'])) {
                $validated['version'] = 3;
            }
            abort_if(isset($part['surface']) && ! in_array($part['surface']['texture'], $ids, true), 422, 'Текстура не найдена');
        }

        if (! empty($validated['textures']) && $validated['version'] < 2) {
            $validated['version'] = 2;
        }

        return array_intersect_key($validated, array_flip(['version', 'category', 'parts', 'emitters', 'textures']));
    }

    private static function polygon(array $p): bool
    {
        $cross = fn ($a, $b, $c) => ($b[0] - $a[0]) * ($c[1] - $a[1]) - ($b[1] - $a[1]) * ($c[0] - $a[0]);
        $on = fn ($a, $b, $c) => abs($cross($a, $b, $c)) < 1e-8 && $c[0] >= min($a[0], $b[0]) - 1e-8 && $c[0] <= max($a[0], $b[0]) + 1e-8 && $c[1] >= min($a[1], $b[1]) - 1e-8 && $c[1] <= max($a[1], $b[1]) + 1e-8;
        $area = 0;
        $count = count($p);
        for ($i = 0; $i < $count; $i++) {
            $a = $p[$i];
            $b = $p[($i + 1) % $count];
            $area += $a[0] * $b[1] - $b[0] * $a[1];
            if (hypot($a[0] - $b[0], $a[1] - $b[1]) < .0001) {
                return false;
            }
            for ($j = $i + 1; $j < $count; $j++) {
                if ($j === $i + 1 || $i === 0 && $j === $count - 1) {
                    continue;
                }
                $c = $p[$j];
                $d = $p[($j + 1) % $count];
                if ($cross($a, $b, $c) * $cross($a, $b, $d) < 0 && $cross($c, $d, $a) * $cross($c, $d, $b) < 0 || $on($a, $b, $c) || $on($a, $b, $d) || $on($c, $d, $a) || $on($c, $d, $b)) {
                    return false;
                }
            }
        }

        return abs($area) > .0002;
    }
}
