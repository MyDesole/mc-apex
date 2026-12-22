<?php
namespace Database\Seeders;
use App\Domains\Shop\Models\ShopItem;
use App\Domains\Shop\Models\UserInventory;
use App\Domains\Users\Models\User;
use App\Domains\Wallet\Models\CoinTransaction;
use Illuminate\Database\Seeder;
use Illuminate\Support\Facades\DB;
use RuntimeException;

class LunarShadowCollectionSeeder extends Seeder
{
    public function run(): void
    {
        $parts = [
            ['frame','Рамка «Лунный венец»','avatar_frame','Серебристые ленты, прозрачные бабочки и тонкий звёздный блик.'],
            ['cover','Обложка «Серебряная ночь»','profile_layout','Лунная обложка профиля с дымчатыми листьями и серебряными бабочками.'],
            ['title','Титул «лунная тень»','profile_title','Эксклюзивный титул под ником.'],
            ['starfall','Эффект «Звездопад»','profile_effect','Редкие серебристые метеоры плавно пересекают профиль.'],
            ['name','Ник «Серебряный шёпот»','name_effect','Медленный серебристо-лиловый перелив ника.'],
            ['bubble','Сообщения «Лунный шёлк»','chat_bubble','Серебряная кромка, ночные бабочки и полупрозрачные ленты.'],
            ['card','Карточка «Ночные крылья»','card_theme','Холодный перламутр, созвездия и тонкие серебряные линии.'],
            ['trail','След «Звёздная нить»','cursor_trail','Тонкие серебряные искры и редкие четырёхлучевые звёзды за курсором.'],
            ['scene','Фон скина «Лунная роща»','skin_backdrop','Ночная роща, серебряные бабочки и спокойный центр для 3D-скина.'],
            ['entrance','Появление «Звёздные бабочки»','profile_entrance','Двенадцать крупных серебристо-лиловых бабочек с детальными звёздными крыльями плавно разлетаются по дугам.'],
        ];

        DB::transaction(function () use ($parts) {
            // Purchases use the same bundle lock, so upgrades cannot miss a concurrent buyer.
            $existing = ShopItem::where('slug', 'bundle-lunar-shadow')->lockForUpdate()->first();
            $oldSlugs = $existing?->metadata['items'] ?? [];
            $authorId = $existing?->metadata['royalty']['user_id'] ?? null;
            $authors = $authorId ? User::whereKey($authorId)->get() : User::whereRaw('LOWER(username) = ?', ['lovekolol'])->get();
            if ($authors->count() !== 1) throw new RuntimeException('Не найден единственный автор набора. Обновление отменено.');
            $author = $authors->first();
            foreach ($parts as $index => [$slug,$name,$type,$description]) {
                ShopItem::firstOrCreate(['slug' => 'lunar-shadow-'.$slug], [
                    'name'=>$name,'description'=>$description,'type'=>$type,'effect_value'=>'lunar_shadow','price'=>8125,'rarity'=>'epic',
                    'is_active'=>false,'is_repeatable'=>false,'is_consumable'=>false,'sort_order'=>$index,
                    'metadata'=>['collection'=>'lunar_shadow','bundle_only'=>true,'icon'=>'sparkles','color'=>'#c3b7e5'],
                ]);
            }
            ShopItem::where('slug','lunar-shadow-entrance')->update([
                'name'=>'Появление «Звёздные бабочки»',
                'description'=>'Двенадцать крупных серебристо-лиловых бабочек с детальными звёздными крыльями плавно разлетаются по дугам.',
            ]);
            $slugs = array_map(fn($part) => 'lunar-shadow-'.$part[0], $parts);
            $description = 'Десять эксклюзивных предметов: серебряные бабочки, звездопад, звёздная нить, лунная роща для скина и появление профиля. По отдельности не продаются. 15% с покупки получает lovekolol.';
            $bundle = ShopItem::firstOrCreate(['slug'=>'bundle-lunar-shadow'],[
                'name'=>'Набор «Лунная тень»','description'=>$description,
                'type'=>ShopItem::TYPE_BUNDLE,'effect_value'=>'lunar_shadow','price'=>65000,'rarity'=>'legendary','is_active'=>true,'is_repeatable'=>false,'is_consumable'=>false,'sort_order'=>0,
                'metadata'=>['theme'=>'lunar_shadow','mood'=>'Только в наборе','icon'=>'sparkles','color'=>'#c3b7e5','fixed_price'=>true,
                    'items'=>$slugs,'royalty'=>['user_id'=>$author->id,'username'=>'lovekolol','basis_points'=>1500]],
            ]);
            $addedSlugs = array_values(array_diff($slugs, $oldSlugs));
            if ($existing && $addedSlugs) {
                $oldIds = ShopItem::whereIn('slug', $oldSlugs)->pluck('id');
                $owners = UserInventory::whereIn('shop_item_id', $oldIds)->groupBy('user_id')
                    ->havingRaw('COUNT(DISTINCT shop_item_id) = ?', [$oldIds->count()])->pluck('user_id');
                $buyers = CoinTransaction::where('source', CoinTransaction::SOURCE_PURCHASE)->where('amount','<',0)
                    ->where('reference_type', $bundle->getMorphClass())->where('reference_id', $bundle->id)->pluck('user_id');
                $recipients = User::whereIn('id', $owners->merge($buyers)->unique())->pluck('id');
                $added = ShopItem::whereIn('slug', $addedSlugs)->get();
                foreach ($recipients as $userId) {
                    foreach ($added as $part) {
                        UserInventory::firstOrCreate(['user_id'=>$userId,'shop_item_id'=>$part->id],['quantity'=>1,'acquired_at'=>now()]);
                    }
                }
            }
            $metadata = $bundle->metadata;
            $metadata['items'] = $slugs;
            $bundle->update(['description'=>$description, 'metadata'=>$metadata]);
        }, 3);
    }
}
