import { mount, flushPromises } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { beforeEach, expect, it, vi } from 'vitest'
import PlayersView from './PlayersView.vue'
import { playersApi } from '@/services/players/players.js'
vi.mock('@/services/players/players.js',()=>({playersApi:{ranking:vi.fn()}}))
vi.mock('@/components/players/RankingPlayerVisual.vue',()=>({default:{template:'<span />'}}))
vi.mock('@/components/clan/ClanRanking.vue',()=>({default:{template:'<div>Кланы</div>'}}))
const player=(id,name)=>({id,username:name,position:id,rating_score:50-id,tier:'A'})
beforeEach(()=>{vi.clearAllMocks()})
async function setup(){const router=createRouter({history:createMemoryHistory(),routes:[{path:'/:pathMatch(.*)*',component:{template:'<div />'}}]});await router.push('/players');return mount(PlayersView,{global:{plugins:[router]}})}
it('shows all players in the same rows and deduplicates cursor pages',async()=>{
 playersApi.ranking.mockResolvedValueOnce({data:[{...player(1,'One'),name_effect:'gold',rating_breakdown:{pvp:86,bedwars:95,bridge:0,tiers_points:61,match_wins:0,match_points:0,tournament_wins:0,tournament_points:0,wars:0,war_points:0,wars_won:0,war_win_points:0,total:61}},player(2,'Two')],has_more:true,next_cursor:{score:48,id:2,offset:2}}).mockResolvedValueOnce({data:[player(2,'Two'),player(3,'Three')],has_more:false,next_cursor:null})
 const wrapper=await setup();await flushPromises();await wrapper.get('.rating-more').trigger('click');await flushPromises()
 expect(wrapper.find('.name-fx--gold').exists()).toBe(true);expect(wrapper.get('.ranking-sources').text()).toContain('PvP 86%');expect(wrapper.get('.ranking-sources').text()).toContain('+61');expect(wrapper.findAll('.rating-row')).toHaveLength(3);expect(wrapper.get('[data-place="3"]').text()).toContain('Three')
 expect(playersApi.ranking.mock.calls[1][0].cursor.offset).toBe(2);wrapper.unmount()
})
it('ignores an older response when the ranking mode changes',async()=>{
 let resolveOld;playersApi.ranking.mockImplementationOnce(()=>new Promise(resolve=>{resolveOld=resolve})).mockResolvedValueOnce({data:[player(5,'BedwarsPlayer')],has_more:false})
 const wrapper=await setup();await flushPromises();await wrapper.findAll('.rating-modes button')[2].trigger('click');await flushPromises()
 resolveOld({data:[player(1,'OldPlayer')]});await flushPromises()
 expect(wrapper.text()).toContain('BedwarsPlayer');expect(wrapper.text()).not.toContain('OldPlayer');wrapper.unmount()
})
