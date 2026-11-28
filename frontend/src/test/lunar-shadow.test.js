import {describe,it,expect,vi} from 'vitest'
import {mount} from '@vue/test-utils'
import {createPinia} from 'pinia'
import Frame from '@/components/players/AvatarFrameDecor.vue'
import Effect from '@/components/players/ProfileEffectLayer.vue'
import Title from '@/components/players/ProfileTitle.vue'
import Trail from '@/components/players/CursorTrail.vue'
import Preview from '@/components/shop/ShopItemPreview.vue'
import Bundle from '@/components/shop/BundleCard.vue'
describe('Lunar Shadow exclusive collection',()=>{
 it('renders original transparent frame artwork at its own scale',()=>{const w=mount(Frame,{props:{frame:'lunar_shadow'}});expect(w.classes()).toContain('decor--lunar-shadow');expect(w.get('img').attributes('src')).toBe('/images/cosmetics/lunar-shadow/frame.webp');w.unmount()})
 it('renders nine nonpixel shooting stars and the requested title',()=>{const effect=mount(Effect,{props:{effect:'lunar_shadow'}});expect(effect.findAll('.fx__particle')).toHaveLength(9);expect(effect.find('.pixel-sprite').exists()).toBe(false);const title=mount(Title,{props:{title:'lunar_shadow'}});expect(title.text()).toContain('лунная тень');effect.unmount();title.unmount()})
 it.each(['profile_layout','card_theme','name_effect','chat_bubble','cursor_trail'])('renders %s preview',type=>{const w=mount(Preview,{props:{item:{type,effect_value:'lunar_shadow',name:'Лунная тень'}},global:{plugins:[createPinia()]}});expect(w.text()+w.html()).not.toContain('undefined');expect(w.find('.preview').exists()).toBe(true);w.unmount()})
 it('uses original art on the bundle storefront cover',()=>{const w=mount(Bundle,{props:{bundle:{name:'Лунная тень',price:65000,metadata:{theme:'lunar_shadow'},bundle:{theme:'lunar_shadow',items:[],value:65000,price_for_you:65000}}},global:{plugins:[createPinia()]}});expect(w.get('.bundle__art-cover').attributes('src')).toBe('/images/cosmetics/lunar-shadow/banner.webp');w.unmount()})
 it('spawns cursor particles in the selected exclusive style',()=>{const host=document.createElement('div');document.body.append(host);const w=mount(Trail,{props:{trail:'lunar_shadow'},attachTo:host});w.element.parentElement.dispatchEvent(new MouseEvent('pointermove',{clientX:120,clientY:60}));expect(host.querySelector('.trail--lunar_shadow')).not.toBeNull();w.unmount();host.remove()})
})
