<?php
namespace Database\Seeders;
use App\Domains\Shop\Models\ShopItem;
use App\Domains\Users\Models\User;
use Illuminate\Database\Seeder;
use Illuminate\Support\Facades\DB;
use RuntimeException;

class LunarShadowCollectionSeeder extends Seeder
{
    public function run(): void
    {
        $authors = User::whereRaw('LOWER(username) = ?', ['lovekolol'])->get();
        if ($authors->count() !== 1) throw new RuntimeException('Не найден единственный автор lovekolol. Набор не создан.');
        $author = $authors->first();
        $parts = [
            ['frame','Рамка «Лунный венец»','avatar_frame','Серебристые ленты, прозрачные бабочки и тонкий звёздный блик.'],
            ['cover','Обложка «Серебряная ночь»','profile_layout','Лунная обложка профиля с дымчатыми листьями и серебряными бабочками.'],
            ['title','Титул «лунная тень»','profile_title','Эксклюзивный титул под ником.'],
            ['starfall','Эффект «Звездопад»','profile_effect','Редкие серебристые метеоры плавно пересекают профиль.'],
            ['name','Ник «Серебряный шёпот»','name_effect','Медленный серебристо-лиловый перелив ника.'],
            ['bubble','Сообщения «Лунный шёлк»','chat_bubble','Серебряная кромка, ночные бабочки и полупрозрачные ленты.'],
            ['card','Карточка «Ночные крылья»','card_theme','Холодный перламутр, созвездия и тонкие серебряные линии.'],
            ['trail','След «Звёздная нить»','cursor_trail','Тонкие серебряные искры и редкие четырёхлучевые звёзды за курсором.'],
        ];
        DB::transaction(function () use ($parts, $author) {
            foreach ($parts as $index => [$slug,$name,$type,$description]) {
                ShopItem::firstOrCreate(['slug' => 'lunar-shadow-'.$slug], [
                    'name'=>$name,'description'=>$description,'type'=>$type,'effect_value'=>'lunar_shadow','price'=>8125,'rarity'=>'epic',
                    'is_active'=>false,'is_repeatable'=>false,'is_consumable'=>false,'sort_order'=>$index,
                    'metadata'=>['collection'=>'lunar_shadow','bundle_only'=>true,'icon'=>'sparkles','color'=>'#c3b7e5'],
                ]);
            }
            ShopItem::firstOrCreate(['slug'=>'bundle-lunar-shadow'],[
                'name'=>'Набор «Лунная тень»','description'=>'Восемь эксклюзивных предметов: серебряные бабочки, звездопад и звёздная нить за курсором. По отдельности не продаются. 15% с покупки получает lovekolol.',
                'type'=>ShopItem::TYPE_BUNDLE,'effect_value'=>'lunar_shadow','price'=>65000,'rarity'=>'legendary','is_active'=>true,'is_repeatable'=>false,'is_consumable'=>false,'sort_order'=>-20,
                'metadata'=>['theme'=>'lunar_shadow','mood'=>'Только в наборе','icon'=>'sparkles','color'=>'#c3b7e5','fixed_price'=>true,
                    'items'=>array_map(fn($part)=>'lunar-shadow-'.$part[0],$parts),
                    'royalty'=>['user_id'=>$author->id,'username'=>'lovekolol','basis_points'=>1500]],
            ]);
        });
    }
}
