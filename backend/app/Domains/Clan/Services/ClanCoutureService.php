<?php
namespace App\Domains\Clan\Services;

use App\Domains\Clan\Models\Clan;
use App\Domains\Users\Models\User;
use App\Domains\Wallet\Services\CoinService;
use Illuminate\Support\Facades\DB;
use Illuminate\Validation\ValidationException;

final class ClanCoutureService
{
    public const ITEMS = [
        'observatory' => ['banner','Лунная обсерватория',90000,'Звёздное небо и серебряные инструменты над горной долиной.'],
        'citadel' => ['banner','Ледяная цитадель',110000,'Заснеженная крепость в холодном свете.'],
        'veilwood' => ['banner','Сумеречная роща',85000,'Туман, серебристые ветви и древние каменные арки.'],
        'orbit' => ['crest_effect','Орбита',45000,'Две тонкие орбиты движутся вокруг герба.'],
        'prism' => ['crest_effect','Призма',55000,'Мягкое сияние граней в цветах клана.'],
        'eclipse' => ['crest_effect','Затмение',65000,'Световой обод с плавным проходом блика.'],
        'etched' => ['finish','Гравировка',35000,'Тонкая геометрическая сетка на поверхности карточки.'],
        'silk' => ['finish','Шёлк',50000,'Медленный перелив света на тёмной поверхности.'],
        'starlight' => ['finish','Звёздная пыль',60000,'Редкие мерцающие звёзды над карточкой клана.'],
    ];

    public static function catalog(Clan $clan): array
    {
        $owned = $clan->cosmetics_owned ?? [];
        $equipped = $clan->cosmetics_equipped ?? [];
        $items = [];
        foreach(self::ITEMS as $key => [$slot,$title,$price,$description]) {
            $items[] = compact('key','slot','title','price','description') + [
                'owned' => in_array($key,$owned,true),
                'equipped' => ($equipped[$slot] ?? null) === $key,
                'image' => $slot === 'banner' ? "/images/clans/couture/$key.webp" : null,
            ];
        }
        return $items;
    }

    public static function equipped(Clan $clan): array
    {
        $out=[];
        foreach(($clan->cosmetics_equipped ?? []) as $slot=>$key) {
            if(isset(self::ITEMS[$key]) && self::ITEMS[$key][0] === $slot && in_array($key,$clan->cosmetics_owned ?? [],true))$out[$slot]=$key;
        }
        return $out;
    }

    private function leader(Clan $clan, User $user): void
    {
        abort_unless($clan->leader_id === $user->id && $clan->members()->where('user_id',$user->id)->where('role','leader')->exists(),403,'Оформление покупает и меняет только лидер клана.');
    }

    public function buy(Clan $clan, User $user, string $key): Clan
    {
        if(!isset(self::ITEMS[$key]))throw ValidationException::withMessages(['item'=>['Такого оформления нет.']]);
        return DB::transaction(function()use($clan,$user,$key){
            $locked=Clan::query()->lockForUpdate()->findOrFail($clan->id);
            $this->leader($locked,$user);
            $owned=$locked->cosmetics_owned ?? [];
            if(in_array($key,$owned,true))return $locked;
            [$slot,$title,$price]=self::ITEMS[$key];
            CoinService::credit($user,-$price,'clan_cosmetic',"Оформление клана [{$locked->tag}]: $title",'clan_cosmetic:'.$locked->id.':'.$key,
                ['actor_id'=>$user->id,'meta'=>['clan_id'=>$locked->id,'item'=>$key,'slot'=>$slot]]);
            $owned[]=$key;
            $locked->forceFill(['cosmetics_owned'=>$owned])->save();
            return $locked;
        });
    }

    public function equip(Clan $clan, User $user, array $data): Clan
    {
        return DB::transaction(function()use($clan,$user,$data){
            $locked=Clan::query()->lockForUpdate()->findOrFail($clan->id);
            $this->leader($locked,$user);
            $equipped=$locked->cosmetics_equipped ?? [];
            foreach($data as $slot=>$key) {
                if(!in_array($slot,['banner','crest_effect','finish'],true))throw ValidationException::withMessages(['equipment'=>['Неизвестный раздел оформления.']]);
                if($key===null){unset($equipped[$slot]);continue;}
                if(!is_string($key)||!isset(self::ITEMS[$key])||self::ITEMS[$key][0]!==$slot||!in_array($key,$locked->cosmetics_owned??[],true))throw ValidationException::withMessages(['equipment'=>['Сначала приобретите это оформление для клана.']]);
                $equipped[$slot]=$key;
            }
            $locked->forceFill(['cosmetics_equipped'=>$equipped])->save();
            return $locked;
        });
    }
}
