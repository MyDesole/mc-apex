import { mount, flushPromises } from '@vue/test-utils'
import { expect, it, vi } from 'vitest'
import RankingPlayerVisual from './RankingPlayerVisual.vue'
import { loadSkin } from '@/utils/minecraftSkin.js'
vi.mock('@/utils/minecraftSkin.js',()=>({loadSkin:vi.fn().mockResolvedValue(null),renderSkinFront:vi.fn()}))
vi.mock('@/utils/rankingSkin.js',()=>({rankingSkin:vi.fn()}))
it('uses equipped artwork decoration for the avatar when no skin is available',async()=>{
 const wrapper=mount(RankingPlayerVisual,{props:{player:{id:99,username:'Player',avatar_url:'/avatar.webp',avatar_frame:'noctis',skin_version:123}}})
 await flushPromises()
 expect(wrapper.find('.ranking-visual__frame--artwork').exists()).toBe(true)
 expect(wrapper.get('.decor__artwork').attributes('src')).toBe('/images/cosmetics/noctis/frame.webp')
 expect(wrapper.get('.ranking-visual__avatar').attributes('src')).toBe('/avatar.webp')
 expect(loadSkin).toHaveBeenCalledWith(99,123);wrapper.unmount()
})
it('keeps the equipped decoration after a broken avatar falls back to an initial',async()=>{
 const wrapper=mount(RankingPlayerVisual,{props:{player:{id:1,username:'Player',avatar_url:'/missing.webp',avatar_frame:'gold'}}})
 await wrapper.get('.ranking-visual__avatar').trigger('error')
 expect(wrapper.get('.ranking-visual__letter').text()).toBe('P')
 expect(wrapper.get('.ranking-visual__frame--custom').attributes('style')).toContain('background:')
 wrapper.unmount()
})
