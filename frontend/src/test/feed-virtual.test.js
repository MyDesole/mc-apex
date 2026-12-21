import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { defineComponent, ref } from 'vue'
import FeedVirtualList from '@/components/feed/FeedVirtualList.vue'

let wrapper, observer
const posts = Array.from({length:100},(_,i)=>({id:i+1}))
const Card = defineComponent({props:['post'],setup(){const draft=ref('');return{draft}},template:'<article class="test-card"><b>{{post.id}}</b><input v-model="draft"></article>'})
const options={props:{posts,hasMore:false,loading:false},global:{stubs:{FeedPostCard:Card}}}
beforeEach(()=>{
  vi.useFakeTimers();vi.stubGlobal('scrollY',0);vi.stubGlobal('innerHeight',800)
  vi.stubGlobal('requestAnimationFrame',fn=>setTimeout(fn,0));vi.stubGlobal('cancelAnimationFrame',clearTimeout)
  vi.stubGlobal('IntersectionObserver',class {constructor(fn){observer=fn}observe(){}disconnect(){}})
  vi.spyOn(HTMLElement.prototype,'getBoundingClientRect').mockImplementation(function(){return {top:this.classList.contains('feed-virtual-list')?-window.scrollY:100000,bottom:100000,height:400,width:800,left:0,right:800}})
})
afterEach(()=>{wrapper?.unmount();vi.useRealTimers();vi.restoreAllMocks();vi.unstubAllGlobals()})
describe('virtual feed',()=>{
  it('renders only nearby cards and restores a draft after returning to an offscreen card',async()=>{
    wrapper=mount(FeedVirtualList,options);await flushPromises();await vi.advanceTimersByTimeAsync(1)
    expect(wrapper.findAll('.test-card').length).toBeLessThan(12)
    await wrapper.find('input').setValue('Сохранённый ответ')
    vi.stubGlobal('scrollY',10000);window.dispatchEvent(new Event('scroll'));await vi.advanceTimersByTimeAsync(5)
    expect(wrapper.findAll('.test-card').length).toBeLessThan(12)
    expect(wrapper.findAll('.test-card b').map(b=>b.text())).not.toContain('1')
    vi.stubGlobal('scrollY',0);window.dispatchEvent(new Event('scroll'));await vi.advanceTimersByTimeAsync(5)
    expect(wrapper.find('input').element.value).toBe('Сохранённый ответ')
  })
  it('loads the next page when the sentinel approaches, without a button',async()=>{
    wrapper=mount(FeedVirtualList,{...options,props:{...options.props,hasMore:true}});await flushPromises()
    observer([{isIntersecting:true}]);await flushPromises()
    expect(wrapper.emitted('more')).toHaveLength(1)
    expect(wrapper.find('button').exists()).toBe(false)
    await wrapper.setProps({loading:true});observer([{isIntersecting:true}]);await flushPromises()
    expect(wrapper.emitted('more')).toHaveLength(1)
  })
})
