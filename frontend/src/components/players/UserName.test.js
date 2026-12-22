import {mount} from '@vue/test-utils'
import {it,expect} from 'vitest'
import UserName from './UserName.vue'
it('hides raw frozen clan tags and updates after thaw', async()=>{
 const wrapper=mount(UserName,{props:{user:{username:'Player',clan_tag:null,clan_member:{clan:{tag:'ICE',frozen_at:'2026-11-26'}}}}})
 expect(wrapper.find('.username__tag').exists()).toBe(false)
 await wrapper.setProps({user:{username:'Player',clan_tag:'ICE',clan_member:{clan:{tag:'ICE',frozen_at:null}}}})
 expect(wrapper.get('.username__tag').text()).toBe('[ICE]')
 await wrapper.setProps({user:{username:'Player',clan_tag:null,clan_member:{clan:{tag:'ICE',frozen_at:'2026-11-26'}}}})
 expect(wrapper.find('.username__tag').exists()).toBe(false)
})
